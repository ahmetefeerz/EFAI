package app.efai.backend

import app.efai.protocol.TaskKind
import app.efai.protocol.Tier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProvidersTest {
    private fun cfg(training: Boolean = false, paid: Boolean = false) = ServerConfig(
        groqApiKey = "g",
        serverSecret = ByteArray(32),
        modelsFast = listOf("gpt-x", "openrouter:meta/llama:free", "openrouter:meta/llama", "gemini:gemini-flash", "nvidia:n/m"),
        modelsFallback = listOf("cloudflare:@cf/x"),
        extraProviderKeys = mapOf("openrouter" to "o", "gemini" to "k"),
        allowTrainingProviders = training,
        allowPaidModels = paid,
    )

    @Test
    fun parsesRefs() {
        assertEquals(ModelRef("groq", "openai/gpt-oss-20b"), Providers.parse("openai/gpt-oss-20b"))
        assertEquals(ModelRef("openrouter", "a/b:free"), Providers.parse("openrouter:a/b:free"))
        assertEquals(ModelRef("groq", "foo:bar"), Providers.parse("foo:bar"))
    }

    @Test
    fun onlyFreeModelsOfActiveProvidersAreCandidates() {
        val router = ModelRouter(cfg())
        router.updateDiscovered(setOf("gpt-x")) // Groq discovery must not hide other providers
        assertEquals(listOf("gpt-x", "openrouter:meta/llama:free"), router.candidates(Tier.FAST, TaskKind.CHAT).map { it.model })
        assertFalse(router.roleAvailability().getValue("fallback"))
    }

    @Test
    fun trainingProvidersAndPaidVariantsNeedExplicitOptIn() {
        val models = ModelRouter(cfg(training = true, paid = true)).candidates(Tier.FAST, TaskKind.CHAT).map { it.model }
        assertTrue("gemini:gemini-flash" in models)
        assertTrue("openrouter:meta/llama" in models)
        assertFalse("nvidia:n/m" in models) // no key
    }

    @Test
    fun configuredWithoutGroqWhenAnotherProviderHasAKey() {
        val c = ServerConfig(serverSecret = ByteArray(32), modelsFast = listOf("openrouter:x:free"), extraProviderKeys = mapOf("openrouter" to "o"))
        assertTrue(c.configured)
        assertFalse(c.copy(extraProviderKeys = emptyMap()).configured)
    }
}
