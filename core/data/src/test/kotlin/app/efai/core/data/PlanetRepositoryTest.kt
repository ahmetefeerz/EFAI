package app.efai.core.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.efai.core.data.crypto.ContentCipher
import app.efai.core.data.crypto.PlainCipherForTests
import app.efai.core.data.db.ConversationEntity
import app.efai.core.data.db.EfAiDatabase
import app.efai.core.data.db.MessageEntity
import app.efai.core.data.repo.PlanetRepository
import app.efai.domain.model.PlanetAppearance
import app.efai.domain.model.PlanetSizeMode
import app.efai.domain.model.PlanetSizing
import app.efai.domain.model.PlanetStyle
import app.efai.domain.model.PlanetSurface
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlanetRepositoryTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    /** Marks every stored value so a test can tell the stored form from the plaintext. */
    private class TaggingCipher : ContentCipher {
        override fun encrypt(plain: String) = "x:$plain"
        override fun decrypt(stored: String) = stored.removePrefix("x:")
    }

    private fun conv(id: String, seed: Long = 7L, archived: Boolean = false) =
        ConversationEntity(id, "Başlık $id", 1L, 2L, false, archived, false, "TALK", "FAST", seed, null, null, "")

    private fun msg(id: String, conv: String, content: String, status: String = "COMPLETE") =
        MessageEntity(id, conv, "USER", content, 3L, status, "CHAT", null, null, false, null)

    private fun memoryDb() = Room.inMemoryDatabaseBuilder(ctx, EfAiDatabase::class.java).allowMainThreadQueries().build()

    @Test fun appearanceIsSavedRestoredAndTheNameEncrypted() = runBlocking<Unit> {
        val db = memoryDb()
        val cipher = TaggingCipher()
        val repo = PlanetRepository(db, cipher)
        db.conversations().upsert(conv("a"))
        assertEquals(PlanetAppearance(), repo.appearance("a"))
        val look = PlanetAppearance(
            sizeMode = PlanetSizeMode.MANUAL, manualSize = 0.8f, hue = 0.6f, surface = PlanetSurface.OCEAN,
            atmosphere = 0.9f, glow = 0.1f, rings = true, style = PlanetStyle.DEEP, name = "Kırmızı dev",
        )
        repo.setAppearance("a", look)
        assertEquals(look, repo.appearance("a"))
        assertEquals("x:Kırmızı dev", db.planetLooks().get("a")!!.name)
        assertEquals(look, repo.observeAppearance("a").first())
        // A conversation that no longer exists gets no look.
        repo.setAppearance("gone", look)
        assertNull(db.planetLooks().get("gone"))
        repo.reset("a")
        assertEquals(PlanetAppearance(), repo.appearance("a"))
        db.close()
    }

    @Test fun statsCountOnlyFinishedMessagesAndDriveAutomaticSize() = runBlocking<Unit> {
        val db = memoryDb()
        val repo = PlanetRepository(db, PlainCipherForTests())
        db.conversations().upsert(conv("a"))
        db.conversations().upsert(conv("b"))
        db.conversations().upsert(conv("hidden", archived = true))
        db.messages().insert(msg("m1", "a", "kısa"))
        db.messages().insert(msg("m2", "a", "y".repeat(400), status = "STREAMING"))
        repeat(40) { db.messages().insert(msg("b$it", "b", "z".repeat(1_000))) }
        val planets = repo.observePlanets().first().associateBy { it.conversationId }
        assertEquals(setOf("a", "b"), planets.keys)
        assertEquals(1, planets.getValue("a").stats.messageCount)
        assertEquals(4L, planets.getValue("a").stats.charCount)
        assertEquals(40_000L, planets.getValue("b").stats.charCount)
        assertEquals(PlanetSizing.MIN_RADIUS, planets.getValue("a").radius)
        assertTrue(planets.getValue("b").radius > planets.getValue("a").radius * 2f)
        db.close()
    }

    @Test fun manualSizeSurvivesGrowthAndDeletingTheConversationRemovesTheLook() = runBlocking<Unit> {
        val db = memoryDb()
        val repo = PlanetRepository(db, PlainCipherForTests())
        db.conversations().upsert(conv("a"))
        repo.setAppearance("a", PlanetAppearance().withManualSize(0f))
        repeat(80) { db.messages().insert(msg("m$it", "a", "z".repeat(1_000))) }
        assertEquals(PlanetSizing.MIN_RADIUS, repo.observePlanets().first().single().radius)
        // Same as ChatRepository.delete does.
        db.planetLooks().delete("a"); db.messages().deleteFor("a"); db.conversations().delete("a")
        assertNull(db.planetLooks().get("a"))
        db.close()
    }

    @Test fun keystoreLengthEstimateMatchesTheStoredFormat() {
        // 'e1:' + base64(12 + n + 16 bytes): for n = 300, base64 of 328 bytes is 440 chars.
        val c = app.efai.core.data.crypto.KeystoreContentCipher()
        // Base64 padding (up to 2 chars) is not subtracted: the estimate is within 2 bytes per value.
        val per = c.plainLengthEstimate(443L * 2, 2) / 2
        assertTrue(per in 300L..302L, "per value $per")
        assertEquals(0L, c.plainLengthEstimate(0L, 0))
    }

    @Test fun version1DatabaseMigratesWithoutLosingConversations() = runBlocking<Unit> {
        val name = "migrate-${System.nanoTime()}.db"
        val file = ctx.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v1 ->
            V1_SCHEMA.forEach { v1.execSQL(it) }
            v1.execSQL("INSERT INTO conversations VALUES ('old', 'Eski', 1, 2, 0, 0, 1, 'TALK', 'FAST', 99, NULL, NULL, '')")
            v1.execSQL("INSERT INTO messages VALUES ('m', 'old', 'USER', 'merhaba', 3, 'COMPLETE', 'CHAT', NULL, NULL, 0, NULL)")
            v1.version = 1
        }
        val db = Room.databaseBuilder(ctx, EfAiDatabase::class.java, name)
            .addMigrations(*EfAiDatabase.MIGRATIONS).allowMainThreadQueries().build()
        val repo = PlanetRepository(db, PlainCipherForTests())
        val p = repo.observePlanets().first().single()
        assertEquals("old", p.conversationId)
        assertEquals(1, p.stats.messageCount)
        assertEquals(PlanetAppearance(), p.appearance)
        repo.setAppearance("old", PlanetAppearance(rings = true))
        assertTrue(repo.appearance("old").rings)
        db.close()
        File(file.path).delete()
    }

    private companion object {
        /** Exactly what Room created for version 1 (schemas/.../1.json). */
        val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `conversations` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `pinned` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `savedAsPlanet` INTEGER NOT NULL, `mode` TEXT NOT NULL, `tier` TEXT NOT NULL, `orbitSeed` INTEGER NOT NULL, `originConversationId` TEXT, `originExcerpt` TEXT, `draft` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `messages` (`id` TEXT NOT NULL, `conversationId` TEXT NOT NULL, `role` TEXT NOT NULL, `content` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `task` TEXT NOT NULL, `modelRole` TEXT, `errorCode` TEXT, `starred` INTEGER NOT NULL, `objectId` TEXT, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_messages_conversationId` ON `messages` (`conversationId`)",
            "CREATE TABLE IF NOT EXISTS `live_objects` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `payload` TEXT NOT NULL, `conversationId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `memory_notes` (`id` TEXT NOT NULL, `text` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '42fbb1b7e2f6e7724e016d6ecca1347f')",
        )
    }
}
