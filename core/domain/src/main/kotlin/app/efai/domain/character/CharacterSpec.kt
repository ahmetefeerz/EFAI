package app.efai.domain.character

import app.efai.domain.scene.SplitMix64
import kotlinx.serialization.Serializable

/** Body archetype: a suited astronaut or a crewed-service robot. Both share the same rig. */
enum class CharacterType { ASTRONAUT, ROBOT }
enum class SuitStyle { CLASSIC, SLEEK, HEAVY }
/** Surface finish, mapped to PBR roughness/metallic. */
enum class SuitMaterial(val roughness: Float, val metallic: Float) {
    FABRIC(0.82f, 0.0f), CERAMIC(0.32f, 0.0f), METAL(0.28f, 0.92f), CARBON(0.48f, 0.25f)
}
enum class HelmetStyle { DOME, VISOR_BAND, ANGULAR }
enum class GloveStyle { STANDARD, ARMORED }
enum class BootStyle { STANDARD, MAGNETIC }
enum class BackpackStyle { OXYGEN_TWIN, JETPACK, SCIENCE, NONE }
enum class Accessory { ANTENNA, SHOULDER_LAMP, MISSION_PATCH, TOOL_BELT, CHEST_LIGHTS }
enum class LightPreset { STUDIO, DISK_GLOW, COLD_SPACE, SUNRISE }

/**
 * A complete, editable description of a 3D character. Everything the mesh builder needs is here,
 * so a character is reproducible from this small JSON (no image or mesh is stored).
 */
@Serializable
data class CharacterSpec(
    val id: String,
    val name: String,
    val type: CharacterType = CharacterType.ASTRONAUT,
    val suit: SuitStyle = SuitStyle.CLASSIC,
    val material: SuitMaterial = SuitMaterial.FABRIC,
    val primary: Long = 0xFFF3F1EC,
    val secondary: Long = 0xFFD9A877,
    val helmet: HelmetStyle = HelmetStyle.DOME,
    val visor: Long = 0xFFE7B45A,
    val gloves: GloveStyle = GloveStyle.STANDARD,
    val gloveColor: Long = 0xFFB9BFD3,
    val boots: BootStyle = BootStyle.STANDARD,
    val bootColor: Long = 0xFF59607E,
    val backpack: BackpackStyle = BackpackStyle.OXYGEN_TWIN,
    val accessories: Set<Accessory> = setOf(Accessory.MISSION_PATCH),
    val light: LightPreset = LightPreset.STUDIO,
    val createdAt: Long = 0,
)

/** Curated colour choices for the editor and the procedural generator. */
object CharacterPalette {
    val SUIT = listOf(0xFFF3F1EC, 0xFFE9E2D0, 0xFFD9A877, 0xFF6FB7BA, 0xFF9C8FE0, 0xFFD98F84, 0xFF3B4266, 0xFF2A2F3A)
    val ACCENT = listOf(0xFFD9A877, 0xFFE7D5B1, 0xFF8FC7C9, 0xFFA9A2D8, 0xFFD98F84, 0xFF59607E, 0xFFF2C28A, 0xFF1A1E2E)
    val VISOR = listOf(0xFFE7B45A, 0xFF8FC7C9, 0xFF9C8FE0, 0xFFC9D3E0, 0xFFD98F84, 0xFF1C2238)
    val GEAR = listOf(0xFFB9BFD3, 0xFF59607E, 0xFF2A2F3A, 0xFFD9A877, 0xFFF3F1EC, 0xFF6FB7BA)
}

/** Procedural generation: a seed always produces the same coherent character. */
object CharacterGenerator {
    fun random(seed: Long, id: String, name: String, createdAt: Long = 0): CharacterSpec {
        val r = SplitMix64(seed)
        fun <T> pick(list: List<T>) = list[r.nextInt(list.size)]
        val type = if (r.nextFloat() < 0.72f) CharacterType.ASTRONAUT else CharacterType.ROBOT
        val primary = pick(CharacterPalette.SUIT)
        // Accent: avoid the same tone as the suit.
        var secondary = pick(CharacterPalette.ACCENT)
        if (secondary == primary) secondary = CharacterPalette.ACCENT[(CharacterPalette.ACCENT.indexOf(secondary) + 3) % CharacterPalette.ACCENT.size]
        val acc = Accessory.entries.filter { r.nextFloat() < 0.4f }.toSet()
        return CharacterSpec(
            id = id, name = name, type = type,
            suit = pick(SuitStyle.entries),
            material = if (type == CharacterType.ROBOT) pick(listOf(SuitMaterial.METAL, SuitMaterial.CERAMIC, SuitMaterial.CARBON)) else pick(SuitMaterial.entries),
            primary = primary, secondary = secondary,
            helmet = pick(HelmetStyle.entries),
            visor = pick(CharacterPalette.VISOR),
            gloves = pick(GloveStyle.entries), gloveColor = pick(CharacterPalette.GEAR),
            boots = pick(BootStyle.entries), bootColor = pick(CharacterPalette.GEAR),
            backpack = pick(BackpackStyle.entries.filter { it != BackpackStyle.NONE || type == CharacterType.ROBOT }),
            accessories = acc,
            light = pick(LightPreset.entries),
            createdAt = createdAt,
        )
    }
}
