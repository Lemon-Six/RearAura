package com.rearaura.module

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rearaura.module.core.Logx
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 模块 App 与 LSPosed 框架服务的连接状态。
 * 只用于首页状态展示和申请作用域，实际渲染链路由 Hook 侧独立完成。
 */
object XposedState {

    /** 必须同时勾选的作用域：副屏中心负责画灯，系统界面负责熄屏时的通知源。 */
    val REQUIRED_SCOPES = listOf(
        "com.xiaomi.subscreencenter",
        "com.android.systemui",
    )

    private val initialized = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())

    var service by mutableStateOf<XposedService?>(null)
        private set

    var scope by mutableStateOf<List<String>>(emptyList())
        private set

    fun init() {
        if (!initialized.compareAndSet(false, true)) return
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                Logx.i("xposed service bound")
                main.post {
                    this@XposedState.service = service
                    refreshScope()
                }
            }

            override fun onServiceDied(service: XposedService) {
                Logx.i("xposed service died")
                main.post {
                    this@XposedState.service = null
                    scope = emptyList()
                }
            }
        })
    }

    fun refreshScope() {
        val svc = service ?: return
        Thread {
            val current = runCatching { svc.scope }.getOrDefault(emptyList())
            main.post { scope = current }
        }.start()
    }

    /**
     * 重启已勾选作用域的进程，让刚变更的作用域/新安装的 APK 立即生效。
     * 先检测 root：没有授权时直接提示用户去获取，而不是等到命令超时。
     */
    fun restartScope(onResult: (String) -> Unit) {
        Thread {
            val rootCheck = runCatching { runSu("id", 5) }.getOrNull()
            val rooted = rootCheck?.first == true && rootCheck.second.contains("uid=0")
            if (!rooted) {
                main.post { onResult("请获取 Root 权限后再试") }
                return@Thread
            }

            // systemui 是 persistent 进程，force-stop 不会重启它；用 am crash 让它被系统重新拉起。
            val command = "am force-stop com.xiaomi.subscreencenter; am crash com.android.systemui"
            val failure = runCatching {
                val (ok, output) = runSu(command, 12)
                if (ok) null else output.trim().ifEmpty { "su 执行失败" }
            }.getOrElse { it.message ?: it.javaClass.simpleName }
            main.post {
                refreshScope()
                onResult(
                    if (failure == null) "已重启副屏中心与系统界面"
                    else "重启失败：$failure",
                )
            }
        }.start()
    }

    /** 执行一条 su 命令，返回是否成功与输出；超时返回失败。 */
    private fun runSu(command: String, timeoutSeconds: Long): Pair<Boolean, String> {
        val process = ProcessBuilder("su", "-c", command)
            .redirectErrorStream(true)
            .start()
        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroy()
            return false to "su 执行超时"
        }
        val output = runCatching {
            process.inputStream.bufferedReader().use { it.readText() }
        }.getOrDefault("")
        return (process.exitValue() == 0) to output
    }

    fun requestScope(packages: List<String>, onResult: (String) -> Unit) {
        val svc = service ?: run {
            onResult("LSPosed 服务未连接，请先在管理器中启用模块")
            return
        }
        Thread {
            runCatching {
                svc.requestScope(packages, object : XposedService.OnScopeEventListener {
                    override fun onScopeRequestApproved(approved: List<String>) {
                        main.post {
                            refreshScope()
                            onResult("作用域已通过：${approved.joinToString()}")
                        }
                    }

                    override fun onScopeRequestFailed(message: String) {
                        main.post { onResult("作用域申请失败：$message") }
                    }
                })
                main.post { onResult("已发送申请，请在通知中确认") }
            }.onFailure {
                main.post { onResult("申请失败：${it.message ?: it.javaClass.simpleName}") }
            }
        }.start()
    }
}
