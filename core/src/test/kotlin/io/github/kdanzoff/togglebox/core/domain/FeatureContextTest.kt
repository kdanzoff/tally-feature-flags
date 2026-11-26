package io.github.kdanzoff.togglebox.core.domain

import io.github.kdanzoff.togglebox.core.domain.exception.InvalidFeatureContextException
import io.github.kdanzoff.togglebox.core.domain.model.FeatureContext
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FeatureContextTest {
    @Test
    fun `supports all value types and nesting`() {
        val now = Instant.now()
        val ctx =
            FeatureContext(
                "u1",
                mapOf(
                    "s" to "x",
                    "b" to true,
                    "i" to 1,
                    "l" to 2L,
                    "f" to 1.5f,
                    "d" to 2.5,
                    "t" to now,
                    "list" to listOf(1, "a", listOf(true), mapOf("k" to 1)),
                    "map" to mapOf("inner" to mapOf("deep" to listOf(1L))),
                ),
            )
        assertEquals("u1", ctx.targetingKey)
        assertEquals(now, ctx.attributes["t"])
        assertEquals(listOf(1, "a", listOf(true), mapOf("k" to 1)), ctx.attributes["list"])
    }

    @Test
    fun `is a deep copy and exposed collections are unmodifiable`() {
        val inner = mutableMapOf<String, Any>("a" to 1)
        val list = mutableListOf<Any>("x")
        val source = mutableMapOf<String, Any>("m" to inner, "l" to list)
        val ctx = FeatureContext(null, source)
        source["new"] = 1
        inner["b"] = 2
        list.add("y")
        assertEquals(setOf("m", "l"), ctx.attributes.keys)
        assertEquals(mapOf("a" to 1), ctx.attributes["m"])
        assertEquals(listOf("x"), ctx.attributes["l"])

        @Suppress("UNCHECKED_CAST")
        assertFailsWith<UnsupportedOperationException> { (ctx.attributes as MutableMap<String, Any>)["z"] = 1 }

        @Suppress("UNCHECKED_CAST")
        assertFailsWith<UnsupportedOperationException> { (ctx.attributes["m"] as MutableMap<String, Any>)["z"] = 1 }

        @Suppress("UNCHECKED_CAST")
        assertFailsWith<UnsupportedOperationException> { (ctx.attributes["l"] as MutableList<Any>).add(1) }
    }

    @Test
    fun `rejects unsupported types naming the path but never the value`() {
        val secret = "super-secret-value"
        val e =
            assertFailsWith<InvalidFeatureContextException> {
                FeatureContext(null, mapOf("user" to mapOf("tags" to listOf("ok", StringBuilder(secret)))))
            }
        assertTrue("user.tags[1]" in e.message.orEmpty())
        assertFalse(secret in e.message.orEmpty())
        assertFailsWith<InvalidFeatureContextException> { FeatureContext(null, mapOf("a" to setOf(1))) }
        assertFailsWith<InvalidFeatureContextException> { FeatureContext(null, mapOf("a" to 1.toShort())) }
    }

    @Test
    fun `rejects null values via unchecked maps`() {
        @Suppress("UNCHECKED_CAST")
        val bad = mapOf("a" to null) as Map<String, Any>
        val e = assertFailsWith<InvalidFeatureContextException> { FeatureContext(null, bad) }
        assertTrue("'a'" in e.message.orEmpty())

        @Suppress("UNCHECKED_CAST")
        val nested = mapOf("a" to listOf(1, null)) as Map<String, Any>
        assertTrue("a[1]" in assertFailsWith<InvalidFeatureContextException> { FeatureContext(null, nested) }.message.orEmpty())
    }

    @Test
    fun `rejects blank targeting key and blank or non-string names`() {
        assertFailsWith<InvalidFeatureContextException> { FeatureContext("  ") }
        assertFailsWith<InvalidFeatureContextException> { FeatureContext(null, mapOf(" " to 1)) }
        assertFailsWith<InvalidFeatureContextException> { FeatureContext(null, mapOf("a" to mapOf(1 to 1))) }
        assertNull(FeatureContext(null).targetingKey)
    }

    @Test
    fun `merge lets overrides win on attributes and targeting key`() {
        val base = FeatureContext("base", mapOf("a" to 1, "b" to 2))
        val over = FeatureContext("over", mapOf("b" to 3, "c" to 4))
        val merged = base.merge(over)
        assertEquals("over", merged.targetingKey)
        assertEquals(mapOf("a" to 1, "b" to 3, "c" to 4), merged.attributes)
        assertEquals(mapOf("a" to 1, "b" to 2), base.attributes)
    }

    @Test
    fun `merge keeps base targeting key when override has none and handles null and empty`() {
        val base = FeatureContext("base", mapOf("a" to 1))
        assertEquals("base", base.merge(FeatureContext(null, mapOf("x" to 1))).targetingKey)
        assertSame(base, base.merge(null))
        assertSame(base, base.merge(FeatureContext.EMPTY))
        val over = FeatureContext("o")
        assertSame(over, FeatureContext.EMPTY.merge(over))
    }

    @Test
    fun `toString does not leak attributes or targeting key`() {
        val s = FeatureContext("user-42", mapOf("email" to "a@b.c", "plan" to "gold")).toString()
        listOf("user-42", "email", "a@b.c", "plan", "gold").forEach { assertFalse(it in s, it) }
        assertTrue("2" in s)
    }

    @Test
    fun `equality and EMPTY`() {
        assertEquals(FeatureContext("u", mapOf("a" to listOf(1))), FeatureContext("u", mapOf("a" to listOf(1))))
        assertEquals(FeatureContext("u", mapOf("a" to 1)).hashCode(), FeatureContext("u", mapOf("a" to 1)).hashCode())
        assertTrue(FeatureContext.EMPTY.isEmpty())
        assertEquals(FeatureContext(), FeatureContext.EMPTY)
    }
}
