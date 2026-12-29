package dev.tailora

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONTokener
import java.io.File
import java.security.MessageDigest

/** Each computer's last picture, kept only in the app's own directory; system backup will not carry it away. */
class Thumbnails(context: Context) {
    private val folder = File(context.noBackupFilesDir, "thumbnails")

    private fun file(origin: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(origin.toByteArray())
        return File(folder, hash.joinToString("") { "%02x".format(it) } + ".jpg")
    }

    /** Takes the JSON string returned by inject.js's thumbnail(); false when there is no picture yet. */
    fun save(origin: String, json: String?): Boolean {
        val url = runCatching { JSONTokener(json ?: "").nextValue() as? String }.getOrNull() ?: return false
        if (!url.startsWith(PREFIX) || url.length > 1_000_000) return false
        val bytes = runCatching { Base64.decode(url.substring(PREFIX.length), Base64.DEFAULT) }.getOrNull() ?: return false
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth !in 1..1000 || size.outHeight !in 1..2000) return false
        return runCatching {
            folder.mkdirs()
            file(origin).writeBytes(bytes)
        }.isSuccess
    }

    fun load(origin: String): Bitmap? = file(origin).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** Used to tell whether the picture changed; 0 when there is none. */
    fun savedAt(origin: String): Long = file(origin).lastModified()

    fun delete(origin: String) {
        file(origin).delete()
    }

    fun deleteAll() {
        folder.deleteRecursively()
    }

    private companion object {
        const val PREFIX = "data:image/jpeg;base64,"
    }
}
