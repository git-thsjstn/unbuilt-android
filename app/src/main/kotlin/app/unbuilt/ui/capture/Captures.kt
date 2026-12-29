package app.unbuilt.ui.capture

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Temporary photo files waiting to be analysed. They live in the cache and are pruned. */
object Captures {
    private const val KEEP_MS = 24L * 60 * 60 * 1000

    fun dir(context: Context): File = File(context.cacheDir, "captures").apply { mkdirs() }

    fun newFile(context: Context): File {
        prune(context)
        return File(dir(context), "cap-${System.currentTimeMillis()}.jpg")
    }

    /** Copies a picked or shared image into the cache so analysis owns its own file. */
    suspend fun copyFrom(context: Context, uri: Uri): File = withContext(Dispatchers.IO) {
        val out = newFile(context)
        val input = context.contentResolver.openInputStream(uri) ?: error("Can't open that image")
        input.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        require(out.length() > 0) { "That image is empty" }
        out
    }

    private fun prune(context: Context) {
        val cutoff = System.currentTimeMillis() - KEEP_MS
        dir(context).listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
    }
}
