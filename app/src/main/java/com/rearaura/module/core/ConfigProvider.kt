package com.rearaura.module.core

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri

/**
 * 只读配置通道：Hook 在触发时查询一次，避免轮询。
 * 内容只有灯效参数，没有敏感数据。
 */
class ConfigProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val ctx: Context = context ?: return null
        val payload = ConfigCodec.encode(Prefs.readConfig(ctx)).toString()
        return MatrixCursor(arrayOf(COLUMN)).apply { addRow(arrayOf(payload)) }
    }

    override fun getType(uri: Uri): String = "application/json"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val AUTHORITY = "com.rearaura.module.config"
        const val COLUMN = "config"
        val URI: Uri = Uri.parse("content://$AUTHORITY/current")
    }
}
