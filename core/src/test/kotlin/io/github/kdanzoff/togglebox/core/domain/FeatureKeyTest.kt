package io.github.kdanzoff.togglebox.core.domain

import io.github.kdanzoff.togglebox.core.domain.exception.InvalidFeatureKeyException
import io.github.kdanzoff.togglebox.core.domain.model.FeatureKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FeatureKeyTest {
    @Test
    fun `accepts common key shapes`() {
        listOf("a", "new-checkout", "team.feature:v2", "A_b/c", "ключ", "x".repeat(256)).forEach {
            assertEquals(it, FeatureKey(it).value)
        }
    }

    @Test
    fun `rejects invalid keys`() {
        listOf("", "   ", " a", "a ", "a\nb", "a\u0000b", "\ta", "x".repeat(257)).forEach {
            assertFailsWith<InvalidFeatureKeyException>("key <$it>") { FeatureKey(it) }
        }
    }

    @Test
    fun `toString returns the value and equality is by value`() {
        assertEquals("my.flag", FeatureKey("my.flag").toString())
        assertEquals(FeatureKey("k"), FeatureKey("k"))
    }
}
