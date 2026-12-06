package app.efai.backend

import app.efai.protocol.ReportReason
import app.efai.protocol.ReportRequest
import java.util.UUID

/** One stored report. [subject] is the hashed install id from the session token, never the raw id. */
data class StoredReport(
    val id: String,
    val atMs: Long,
    val subject: String,
    val reason: ReportReason,
    val note: String,
    val answer: String?,
    val modelRole: String?,
    val language: String?,
)

/**
 * Bounded in-memory inbox for AI-answer reports (Ktor reference server).
 * The deployed Vercel proxy keeps reports in its KV store and/or forwards them to an operator webhook.
 * Report contents are never written to the log; only id, reason and sizes are.
 */
class ReportInbox(private val capacity: Int = 500, private val clock: () -> Long = System::currentTimeMillis) {
    private val items = ArrayDeque<StoredReport>()

    @Synchronized
    fun add(subject: String, r: ReportRequest): StoredReport {
        val s = StoredReport(
            id = UUID.randomUUID().toString().take(12),
            atMs = clock(),
            subject = subject,
            reason = r.reason,
            note = r.note.trim(),
            answer = r.answer?.trim()?.takeIf { it.isNotEmpty() },
            modelRole = r.modelRole,
            language = r.language,
        )
        items.addLast(s)
        while (items.size > capacity) items.removeFirst()
        return s
    }

    @Synchronized
    fun snapshot(): List<StoredReport> = items.toList()
}
