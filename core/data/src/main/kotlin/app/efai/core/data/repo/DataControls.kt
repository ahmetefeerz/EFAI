package app.efai.core.data.repo

import app.efai.core.data.crypto.ContentCipher
import app.efai.core.data.db.EfAiDatabase
import app.efai.core.data.settings.SettingsRepository
import app.efai.domain.chat.ConversationExport
import androidx.room.withTransaction

/** User-facing data controls: export everything, delete everything, reset settings. */
class DataControls(
    private val db: EfAiDatabase,
    private val cipher: ContentCipher,
    private val settings: SettingsRepository,
    private val characters: CharacterRepository? = null,
) {
    /** Markdown export of every conversation plus living objects and memory notes (decrypted, user-initiated). */
    suspend fun exportAll(): String = buildString {
        val conversations = db.conversations().all().map { it.toDomain(cipher) }.sortedBy { it.createdAt }
        for (c in conversations) {
            val messages = db.messages().list(c.id).map { it.toDomain(cipher) }
            append(ConversationExport.markdown(c, messages)).append("\n\n")
        }
        val objects = db.objects().all().map { it.toDomain(cipher) }
        if (objects.isNotEmpty()) {
            append("# Canlı nesneler\n\n")
            objects.forEach { append("## ").append(it.title).append(" (").append(it.kind.name).append(")\n\n```json\n").append(it.payloadJson).append("\n```\n\n") }
        }
        val notes = db.memory().all().map { it.toDomain(cipher) }
        if (notes.isNotEmpty()) {
            append("# Dünya hafızası\n\n")
            notes.forEach { append("- ").append(it.text).append('\n') }
        }
    }

    /** Deletes all conversations, objects, memory and saved 3D characters; keeps settings. */
    suspend fun deleteAllContent() {
        db.withTransaction {
            db.messages().deleteAll()
            db.objects().deleteAll()
            db.memory().deleteAll()
            db.planetLooks().deleteAll()
            db.conversations().deleteAll()
        }
        characters?.wipe()
    }

    suspend fun resetSettings() = settings.reset()

    /** Everything: content, settings, anonymous id and game records. */
    suspend fun wipeEverything() {
        deleteAllContent()
        settings.wipe()
    }
}
