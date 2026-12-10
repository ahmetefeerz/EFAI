package app.efai.core.data.repo

import app.efai.core.data.crypto.ContentCipher
import app.efai.core.data.db.EfAiDatabase
import app.efai.core.data.db.PlanetLookEntity
import app.efai.domain.chat.PlanetLooks
import app.efai.domain.model.ConversationPlanet
import app.efai.domain.model.PlanetAppearance
import app.efai.domain.model.PlanetSizeMode
import app.efai.domain.model.PlanetStats
import app.efai.domain.model.PlanetStyle
import app.efai.domain.model.PlanetSurface
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Conversation planets: each conversation with its content volume (counted in SQL, never decrypted
 * for sizing) and the user's planet look. Looks are device-only, encrypted where they hold text
 * (the name), and deleted together with their conversation.
 */
class PlanetRepository(private val db: EfAiDatabase, private val cipher: ContentCipher) {

    /** Every non-archived conversation as a planet. Emits only when something visible changed. */
    fun observePlanets(): Flow<List<ConversationPlanet>> = combine(
        db.conversations().observeAll(),
        db.planetLooks().observeAll(),
        db.planetLooks().observeStats(),
    ) { convs, looks, stats ->
        val lookBy = looks.associateBy { it.conversationId }
        val statsBy = stats.associateBy { it.conversationId }
        convs.filter { !it.archived }.map { e ->
            val c = e.toDomain(cipher)
            val s = statsBy[c.id]
            ConversationPlanet(
                conversationId = c.id,
                title = c.title,
                createdAt = c.createdAt,
                updatedAt = c.updatedAt,
                pinned = c.pinned,
                orbitSeed = c.orbitSeed,
                appearance = lookBy[c.id]?.toDomain() ?: PlanetAppearance(),
                stats = if (s == null) PlanetStats() else PlanetStats(s.messageCount, cipher.plainLengthEstimate(s.storedChars, s.messageCount)),
                contentHue = PlanetLooks.of(c).hue,
            )
        }
    }.distinctUntilChanged()

    /** One conversation's planet (archived ones included, for the editor); null once it is deleted. */
    fun observePlanet(conversationId: String): Flow<ConversationPlanet?> = combine(
        db.conversations().observe(conversationId),
        db.planetLooks().observe(conversationId),
        db.planetLooks().observeStats().map { rows -> rows.firstOrNull { it.conversationId == conversationId } },
    ) { e, look, s ->
        e?.toDomain(cipher)?.let { c ->
            ConversationPlanet(
                conversationId = c.id, title = c.title, createdAt = c.createdAt, updatedAt = c.updatedAt, pinned = c.pinned,
                orbitSeed = c.orbitSeed, appearance = look?.toDomain() ?: PlanetAppearance(),
                stats = if (s == null) PlanetStats() else PlanetStats(s.messageCount, cipher.plainLengthEstimate(s.storedChars, s.messageCount)),
                contentHue = PlanetLooks.of(c).hue,
            )
        }
    }.distinctUntilChanged()

    fun observeAppearance(conversationId: String): Flow<PlanetAppearance> =
        db.planetLooks().observe(conversationId).map { it?.toDomain() ?: PlanetAppearance() }.distinctUntilChanged()

    suspend fun appearance(conversationId: String): PlanetAppearance =
        db.planetLooks().get(conversationId)?.toDomain() ?: PlanetAppearance()

    /** Saves [appearance] (clamped) for [conversationId]; ignored if the conversation no longer exists. */
    suspend fun setAppearance(conversationId: String, appearance: PlanetAppearance) {
        if (db.conversations().get(conversationId) == null) return
        db.planetLooks().upsert(appearance.sanitized().toEntity(conversationId))
    }

    /** Back to the fully automatic look. */
    suspend fun reset(conversationId: String) = db.planetLooks().delete(conversationId)

    private fun PlanetLookEntity.toDomain() = PlanetAppearance(
        sizeMode = enumOr(sizeMode, PlanetSizeMode.AUTO),
        manualSize = manualSize,
        hue = hue,
        surface = surface?.let { s -> PlanetSurface.entries.firstOrNull { it.name == s } },
        atmosphere = atmosphere,
        glow = glow,
        rings = rings,
        style = enumOr(style, PlanetStyle.NATURAL),
        name = name?.let { cipher.decrypt(it) },
    ).sanitized()

    private fun PlanetAppearance.toEntity(id: String) = PlanetLookEntity(
        conversationId = id,
        sizeMode = sizeMode.name,
        manualSize = manualSize,
        hue = hue,
        surface = surface?.name,
        atmosphere = atmosphere,
        glow = glow,
        rings = rings,
        style = style.name,
        name = name?.let { cipher.encrypt(it) },
    )

    private inline fun <reified E : Enum<E>> enumOr(v: String, d: E): E = enumValues<E>().firstOrNull { it.name == v } ?: d
}
