package xyz.matthettich.resample.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/**
 * Writes exported WAVs into the folder the user picked with the Storage Access Framework
 * (PLAN.md §2, Export). The app remembers the tree URI and keeps the permission.
 */
object Exporter {

    /** Display name of a picked tree, for the UI; null if it can't be read. */
    fun folderName(context: Context, tree: Uri): String? = try {
        context.contentResolver.query(
            tree,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (_: Exception) {
        null
    }

    /**
     * Fills a temporary file with [fill], then copies it into a new document called
     * [fileName]. Going through a temp file keeps a failed export from leaving a
     * half-written WAV in the user's sample folder (our writer needs a real File).
     */
    fun write(context: Context, tree: Uri, fileName: String, fill: (File) -> Unit): Result<String> = runCatching {
        val dir = File(context.cacheDir, "export").apply { mkdirs() }
        val tmp = File(dir, "export.wav")
        fill(tmp)
        try {
            val resolver = context.contentResolver
            val parentId = DocumentsContract.getTreeDocumentId(tree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, parentId)
            val doc = DocumentsContract.createDocument(resolver, parent, "audio/wav", fileName)
                ?: throw IllegalStateException("Couldn't create $fileName in the folder")
            val output = resolver.openOutputStream(doc)
                ?: throw IllegalStateException("Couldn't write $fileName")
            output.use { out -> tmp.inputStream().use { it.copyTo(out) } }
        } finally {
            tmp.delete()
        }
        fileName
    }
}
