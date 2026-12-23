package com.egelon.digitalpet.shared.dev

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import com.egelon.digitalpet.shared.appGraph

class DevInstaller : ContentProvider() {
    override fun onCreate(): Boolean {
        val context = requireNotNull(context)
        context.appGraph.clock = WarpClock(context)
        return true
    }

    override fun query(uri: Uri, columns: Array<String>?, where: String?, values: Array<String>?, order: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, where: String?, values: Array<String>?): Int = 0

    override fun update(uri: Uri, content: ContentValues?, where: String?, values: Array<String>?): Int = 0
}
