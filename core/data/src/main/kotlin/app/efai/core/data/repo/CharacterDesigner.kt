package app.efai.core.data.repo

import app.efai.core.data.net.BackendClient
import app.efai.core.data.net.ChatErrorKind
import app.efai.core.data.net.ChatException
import app.efai.core.data.settings.SettingsRepository
import app.efai.domain.model.AvatarConfig
import app.efai.domain.model.AvatarSpecs
import app.efai.protocol.AvatarSpec
import app.efai.protocol.ChatMessageDto
import app.efai.protocol.ChatRequest
import app.efai.protocol.ChatRole
import app.efai.protocol.Limits
import app.efai.protocol.StructuredValidationException
import app.efai.protocol.StructuredValidator
import app.efai.protocol.TaskKind
import app.efai.protocol.Tier

/**
 * "Describe your character": the user talks to EfAi in plain language and gets a 3D character.
 * The model only fills a fixed schema ([AvatarSpec]); the result is validated and mapped onto the
 * procedural avatar options — nothing generated is executed or rendered as code.
 */
class CharacterDesigner(
    private val client: BackendClient,
    private val settings: SettingsRepository,
) {
    data class Turn(val prompt: String, val specJson: String)

    /**
     * [previous] are the earlier turns of this design session; [current] is the character on screen,
     * so "make it darker" adjusts it instead of starting over.
     */
    suspend fun design(prompt: String, current: AvatarConfig, previous: List<Turn>): AvatarSpec {
        val clean = prompt.trim().take(Limits.MAX_MESSAGE_CHARS)
        require(clean.isNotEmpty())
        val messages = ArrayList<ChatMessageDto>()
        if (previous.isEmpty() && current.visible) {
            messages += ChatMessageDto(ChatRole.USER, "My current character:")
            messages += ChatMessageDto(ChatRole.ASSISTANT, AvatarSpecs.toSpecJson(current))
        }
        previous.takeLast(6).forEach {
            messages += ChatMessageDto(ChatRole.USER, it.prompt)
            messages += ChatMessageDto(ChatRole.ASSISTANT, it.specJson)
        }
        messages += ChatMessageDto(ChatRole.USER, clean)
        val s = settings.current()
        val request = ChatRequest(
            messages = messages,
            tier = Tier.FAST,
            task = TaskKind.AVATAR,
            language = s.responseLanguage.tag ?: java.util.Locale.getDefault().language.takeIf { it in Limits.LANGUAGES },
            stream = false,
        )
        val response = client.complete(request)
        return try {
            StructuredValidator.avatar(response.text)
        } catch (e: StructuredValidationException) {
            throw ChatException(ChatErrorKind.INVALID_RESPONSE, cause = e)
        }
    }
}
