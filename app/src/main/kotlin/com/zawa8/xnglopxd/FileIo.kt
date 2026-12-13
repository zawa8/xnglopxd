package com.zawa8.xnglopxd

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.IOException

/** Reads / writes text documents through the Storage Access Framework. */
object FileIo {

    fun readText(context: Context, uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("cannot open file")
        return bytes.toString(Charsets.UTF_8)
    }

    fun writeText(context: Context, uri: Uri, text: String) {
        // "wt" = write + truncate, otherwise a shorter file keeps stale bytes at the end.
        val out = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("cannot open file for writing")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    fun displayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val name = c.getString(0)
                        if (!name.isNullOrBlank()) return name
                    }
                }
        } catch (e: Exception) {
            // fall through
        }
        return uri.lastPathSegment ?: "untitled"
    }
}
