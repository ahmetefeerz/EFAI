package app.efai.core.data.repo

import android.graphics.Bitmap
import app.efai.domain.character.CharacterMeshBuilder
import app.efai.domain.character.CharacterSpec
import app.efai.domain.character.GlbWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

/**
 * Saved 3D characters: small JSON specs (the mesh is rebuilt from them) plus a PNG thumbnail each,
 * in app-private storage (excluded from backups). Nothing is uploaded.
 */
class CharacterRepository(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val index = File(dir, "characters.json")
    private val lock = Mutex()
    private val state = MutableStateFlow<List<CharacterSpec>>(emptyList())
    private var loaded = false

    val characters: StateFlow<List<CharacterSpec>> get() = state

    suspend fun load(): List<CharacterSpec> = lock.withLock { ensureLoaded(); state.value }

    private suspend fun ensureLoaded() {
        if (loaded) return
        state.value = withContext(Dispatchers.IO) {
            runCatching { json.decodeFromString(ListSerializer(CharacterSpec.serializer()), index.readText()) }.getOrDefault(emptyList())
        }
        loaded = true
    }

    /** Inserts or replaces [spec] (newest first) and stores its [thumbnail] if given. */
    suspend fun save(spec: CharacterSpec, thumbnail: Bitmap?) = lock.withLock {
        ensureLoaded()
        val next = listOf(spec) + state.value.filter { it.id != spec.id }
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val tmp = File(dir, "characters.json.tmp")
            tmp.writeText(json.encodeToString(ListSerializer(CharacterSpec.serializer()), next))
            tmp.renameTo(index) || run { index.delete(); tmp.renameTo(index) }
            thumbnail?.let { b ->
                val scaled = Bitmap.createScaledBitmap(b, 256, (256f * b.height / b.width).toInt().coerceAtLeast(1), true)
                FileOutputStream(thumbnailFile(spec.id)).use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        state.value = next
    }

    suspend fun delete(id: String) = lock.withLock {
        ensureLoaded()
        val next = state.value.filter { it.id != id }
        withContext(Dispatchers.IO) {
            index.writeText(json.encodeToString(ListSerializer(CharacterSpec.serializer()), next))
            thumbnailFile(id).delete()
        }
        state.value = next
    }

    fun thumbnailFile(id: String) = File(dir, "${id.filter { it.isLetterOrDigit() || it == '-' }}.png")

    /** Writes the character as a binary glTF into [target]; returns the file size in bytes. */
    suspend fun exportGlb(spec: CharacterSpec, target: File): Long = withContext(Dispatchers.Default) {
        val bytes = GlbWriter.write(CharacterMeshBuilder.build(spec), spec.name)
        withContext(Dispatchers.IO) { target.parentFile?.mkdirs(); target.writeBytes(bytes) }
        bytes.size.toLong()
    }

    suspend fun wipe() = lock.withLock {
        withContext(Dispatchers.IO) { dir.deleteRecursively() }
        state.value = emptyList(); loaded = true
    }
}
