package io.github.kdanzoff.tally.provider.posthog

import com.google.gson.JsonObject
import com.posthog.server.PostHogInterface
import io.github.kdanzoff.tally.core.FeatureContext
import io.github.kdanzoff.tally.core.FeatureKey
import io.github.kdanzoff.tally.core.FeatureToggleConfiguration
import io.github.kdanzoff.tally.openfeature.OpenFeatureRuntime
import io.github.kdanzoff.tally.openfeature.contract.ContractFlags.Companion.KEY_COLOR
import io.github.kdanzoff.tally.provider.posthog.MockPostHogServer
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.posthog.PostHogFeatureProviderFactory
import io.github.kdanzoff.tally.provider.posthog.PostHogManagedFeatureProvider
import io.mockk.mockk
import io.mockk.verify
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PostHogManagedFeatureProviderTest {
    private val color = FeatureKey(KEY_COLOR)

    @Test
    fun `close closes the posthog client exactly once even when called repeatedly`() {
        val client = mockk<PostHogInterface>(relaxed = true)
        val managed = PostHogManagedFeatureProvider(client, null)
        managed.close()
        managed.close()
        verify(exactly = 1) { client.close() }
    }

    @Test
    fun `provider shutdown by OpenFeature does not close the client, runtime close does`() {
        val client = mockk<PostHogInterface>(relaxed = true)
        val managed = PostHogManagedFeatureProvider(client, null)
        managed.featureProvider.shutdown()
        verify(exactly = 0) { client.close() }
        val runtime = OpenFeatureRuntime(FeatureToggleConfiguration("posthog-lifecycle"), managed)
        runtime.initialize()
        runtime.close()
        runtime.close()
        verify(exactly = 1) { client.close() }
    }

    @Test
    fun `targeting key becomes the distinct id and groups and group properties reach the server as group data, not person properties`() {
        MockPostHogServer().use { server ->
            val runtime = runtime(server)
            val distinct = "user-" + UUID.randomUUID()
            val context =
                FeatureContext(
                    distinct,
                    mapOf(
                        "groups" to mapOf("company" to "acme"),
                        "groupProperties" to mapOf("company" to mapOf("tier" to "gold")),
                        "plan" to "pro",
                    ),
                )
            assertEquals("blue", runtime.featureToggle.getString(color, "d", context))
            val request = requestFor(server, distinct)
            assertEquals("acme", request.getAsJsonObject("groups").get("company").asString)
            assertEquals(
                "gold",
                request
                    .getAsJsonObject("group_properties")
                    .getAsJsonObject("company")
                    .get("tier")
                    .asString,
            )
            val person = request.getAsJsonObject("person_properties")
            assertEquals("pro", person.get("plan").asString)
            assertFalse(person.has("groups"), person.toString())
            assertFalse(person.has("groupProperties"), person.toString())
            assertFalse(person.has("group_properties"), person.toString())
            assertFalse(person.has("targetingKey"), person.toString())
            runtime.close()
        }
    }

    @Test
    fun `default distinct id is used when the context has no targeting key`() {
        MockPostHogServer().use { server ->
            val runtime = runtime(server, defaultDistinctId = "anonymous-" + UUID.randomUUID())
            assertEquals("blue", runtime.featureToggle.getString(color, "d", FeatureContext(null, mapOf("plan" to "free"))))
            assertTrue(
                server.flagRequests
                    .single()
                    .get("distinct_id")
                    .asString
                    .startsWith("anonymous-"),
            )
            runtime.close()
        }
    }

    @Test
    fun `without a default distinct id a missing targeting key yields the caller default and sends no request`() {
        MockPostHogServer().use { server ->
            val runtime = runtime(server)
            assertEquals("d", runtime.featureToggle.getString(color, "d", FeatureContext(null, mapOf("plan" to "free"))))
            assertTrue(server.flagRequests.isEmpty())
            runtime.close()
        }
    }

    private fun requestFor(
        server: MockPostHogServer,
        distinct: String,
    ): JsonObject =
        assertNotNull(server.flagRequests.firstOrNull { it.get("distinct_id").asString == distinct }, "no request for $distinct")

    private fun runtime(
        server: MockPostHogServer,
        defaultDistinctId: String? = null,
    ): OpenFeatureRuntime {
        val managed =
            PostHogFeatureProviderFactory().create(
                PostHogFeatureProviderConfiguration
                    .builder("phc_x")
                    .host(server.host)
                    .defaultDistinctId(defaultDistinctId)
                    .build(),
            ) as PostHogManagedFeatureProvider
        return OpenFeatureRuntime(FeatureToggleConfiguration("posthog-lifecycle"), managed).also { it.initialize() }
    }
}
