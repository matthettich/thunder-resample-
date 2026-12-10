package xyz.matthettich.resample.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import xyz.matthettich.resample.audio.WavExport
import java.io.File

/**
 * Writes exported WAVs into the folder the user picked with the Storage Access Framework
 * (PLAN.md §2, Export). The app remembers the tree URI and keeps the permission.
 */
object Exporter {

    /** Display name of a picked tree, for the UI; null if it can't be read. */
    fun folderName(context: Context, tree: Uri): String? = try {
        // The tree URI itself has no name; its document URI does.
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        context.contentResolver.query(
            doc,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (_: Exception) {
        null
    }

    /** Names already in the picked folder, so an export never lands on "name.wav (1)". */
    fun existingNames(context: Context, tree: Uri): Set<String> = try {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree, DocumentsContract.getTreeDocumentId(tree),
        )
        val out = HashSet<String>()
        context.contentResolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) c.getString(0)?.let { out.add(it) }
        }
        out
    } catch (_: Exception) {
        emptySet()
    }

    /**
     * Fills a temporary file with [fill], then copies it into a new document called
     * [fileName]. Going through a temp file keeps a failed export from leaving a
     * half-written WAV in the user's sample folder (our writer needs a real File); if the
     * copy itself fails, the created document is deleted again.
     */
    fun write(context: Context, tree: Uri, fileName: String, fill: (File) -> Unit): Result<String> = runCatching {
        val dir = File(context.cacheDir, "export").apply { mkdirs() }
        // Unique per call: exports can overlap and must not share (or delete) one temp file.
        val tmp = File.createTempFile("export", ".wav", dir)
        try {
            fill(tmp)
            val name = WavExport.uniqueName(fileName, existingNames(context, tree))
            val resolver = context.contentResolver
            val parentId = DocumentsContract.getTreeDocumentId(tree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, parentId)
            val doc = DocumentsContract.createDocument(resolver, parent, "audio/wav", name)
                ?: throw IllegalStateException("Couldn't create $name in the folder")
            try {
                val output = resolver.openOutputStream(doc)
                    ?: throw IllegalStateException("Couldn't write $name")
                output.use { out -> tmp.inputStream().use { it.copyTo(out) } }
            } catch (t: Throwable) {
                // Don't leave an empty or partial file in the user's folder.
                runCatching { DocumentsContract.deleteDocument(resolver, doc) }
                throw t
            }
            name
        } finally {
            tmp.delete()
        }
    }
}
