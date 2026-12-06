package app.efai.core.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import app.efai.protocol.DocumentAttachment
import app.efai.protocol.Limits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Result of reading a user-picked document. */
sealed interface DocumentReadResult {
    data class Ok(val doc: DocumentAttachment, val truncated: Boolean) : DocumentReadResult
    data object Unsupported : DocumentReadResult
    data object Empty : DocumentReadResult
    data object Failed : DocumentReadResult
}

/**
 * Turns a user-picked file into plain text for a Fast-mode question. Supported: plain text formats
 * (txt, md, csv, json, ...) and Word .docx (text extracted from the document XML; no macros, no
 * images). Nothing is executed and the file is read only once, on the user's request.
 */
object DocumentReader {
    const val MAX_BYTES = 4L * 1024 * 1024
    val MIME_TYPES = arrayOf(
        "text/plain", "text/markdown", "text/csv", "text/x-markdown", "application/json",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    )

    suspend fun read(resolver: ContentResolver, uri: Uri): DocumentReadResult = withContext(Dispatchers.IO) {
        try {
            val name = displayName(resolver, uri) ?: "document"
            val mime = resolver.getType(uri).orEmpty()
            val isDocx = mime.contains("wordprocessingml") || name.endsWith(".docx", ignoreCase = true)
            val isText = mime.startsWith("text/") || mime == "application/json" ||
                TEXT_EXTENSIONS.any { name.endsWith(it, ignoreCase = true) }
            if (!isDocx && !isText) return@withContext DocumentReadResult.Unsupported
            val raw = resolver.openInputStream(uri)?.use { input ->
                if (isDocx) docxText(input) else boundedText(input)
            } ?: return@withContext DocumentReadResult.Failed
            fromText(name, raw)
        } catch (e: SecurityException) {
            DocumentReadResult.Failed
        } catch (e: java.io.IOException) {
            DocumentReadResult.Failed
        }
    }

    /** Pure part, unit-tested: normalises and caps the text. */
    fun fromText(name: String, raw: String): DocumentReadResult {
        val text = raw.replace("\r\n", "\n").replace('\u0000', ' ').trim()
        if (text.isEmpty()) return DocumentReadResult.Empty
        val truncated = text.length > Limits.MAX_ATTACHMENT_CHARS
        val body = if (truncated) text.take(Limits.MAX_ATTACHMENT_CHARS) else text
        return DocumentReadResult.Ok(DocumentAttachment(name.take(Limits.MAX_ATTACHMENT_NAME_CHARS), body), truncated)
    }

    private val TEXT_EXTENSIONS = listOf(".txt", ".md", ".markdown", ".csv", ".json", ".log", ".tsv")

    private fun boundedText(input: InputStream): String = String(readBounded(input), Charsets.UTF_8)

    /** InputStream.readNBytes needs API 33; minSdk is 26. */
    private fun readBounded(input: InputStream, max: Long = MAX_BYTES): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (total < max) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), max - total).toInt())
            if (n < 0) break
            out.write(buf, 0, n); total += n
        }
        return out.toByteArray()
    }

    /** Extracts paragraph text from word/document.xml inside a .docx (zip) without any XML library. */
    fun docxText(input: InputStream): String {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == "word/document.xml") {
                    val xml = String(readBounded(zip), Charsets.UTF_8)
                    return xmlToText(xml)
                }
            }
        }
        return ""
    }

    fun xmlToText(xml: String): String {
        val sb = StringBuilder()
        val withBreaks = xml.replace("</w:p>", "\n").replace("<w:tab/>", "\t").replace("<w:br/>", "\n")
        val text = Regex("<w:t(?:\\s[^>]*)?>(.*?)</w:t>|(\n|\t)", RegexOption.DOT_MATCHES_ALL)
        for (m in text.findAll(withBreaks)) {
            sb.append(m.groupValues[1].ifEmpty { m.groupValues[2] })
        }
        return sb.toString()
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
            .replace(Regex("\n{3,}"), "\n\n")
    }

    private fun displayName(resolver: ContentResolver, uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
}
