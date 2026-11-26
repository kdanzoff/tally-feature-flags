package io.github.kdanzoff.tally.openfeature.mapper

import dev.openfeature.sdk.ImmutableStructure
import dev.openfeature.sdk.Value
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.value.FeatureValue
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapperTest {
    @Test
    fun `context maps scalar types and targeting key`() {
        val at = Instant.parse("2026-01-01T00:00:00Z")
        val ctx =
            ContextMapper.toOpenFeature(
                FeatureContext(
                    "user-1",
                    mapOf("s" to "x", "b" to true, "i" to 7, "l" to 8L, "f" to 1.5f, "d" to 2.5, "t" to at),
                ),
            )
        assertEquals("user-1", ctx.targetingKey)
        assertEquals("x", ctx.getValue("s").asString())
        assertEquals(true, ctx.getValue("b").asBoolean())
        assertEquals(7, ctx.getValue("i").asInteger())
        assertEquals(8, ctx.getValue("l").asInteger())
        assertEquals(1.5, ctx.getValue("f").asDouble())
        assertEquals(2.5, ctx.getValue("d").asDouble())
        assertEquals(at, ctx.getValue("t").asInstant())
    }

    @Test
    fun `long beyond int range becomes double`() {
        val big = Int.MAX_VALUE.toLong() + 1
        val ctx = ContextMapper.toOpenFeature(FeatureContext(null, mapOf("big" to big, "small" to Int.MIN_VALUE.toLong())))
        assertNull(ctx.targetingKey)
        assertEquals(big.toDouble(), ctx.getValue("big").asDouble())
        assertEquals(Int.MIN_VALUE, ctx.getValue("small").asInteger())
    }

    @Test
    fun `context maps nested lists and maps recursively`() {
        val ctx =
            ContextMapper.toOpenFeature(
                FeatureContext(null, mapOf("org" to mapOf("tags" to listOf("a", mapOf("n" to 1)), "tier" to "pro"))),
            )
        val org = ctx.getValue("org").asStructure()
        assertEquals("pro", org.getValue("tier").asString())
        val tags = org.getValue("tags").asList()
        assertEquals("a", tags[0].asString())
        assertEquals(1, tags[1].asStructure().getValue("n").asInteger())
    }

    @Test
    fun `empty context maps to empty`() {
        val ctx = ContextMapper.toOpenFeature(FeatureContext.EMPTY)
        assertTrue(ctx.isEmpty)
        assertNull(ctx.targetingKey)
    }

    @Test
    fun `value round trip including nested`() {
        val original =
            FeatureValue.ObjectValue(
                mapOf(
                    "s" to FeatureValue.StringValue("x"),
                    "b" to FeatureValue.BooleanValue(false),
                    "n" to FeatureValue.NumberValue(3.0),
                    "z" to FeatureValue.NullValue,
                    "a" to
                        FeatureValue.ArrayValue(
                            listOf(
                                FeatureValue.NumberValue(1.5),
                                FeatureValue.ObjectValue(mapOf("k" to FeatureValue.StringValue("v"))),
                            ),
                        ),
                ),
            )
        assertEquals(original, ValueMapper.toFeatureValue(ValueMapper.toOpenFeature(original)))
    }

    @Test
    fun `integer values become doubles`() {
        assertEquals(FeatureValue.NumberValue(5.0), ValueMapper.toFeatureValue(Value(5)))
        assertEquals(FeatureValue.NumberValue(5.0), ValueMapper.toFeatureValue(Value(5L)))
    }

    @Test
    fun `instant becomes iso string and null stays null`() {
        val at = Instant.parse("2026-01-01T00:00:00Z")
        assertEquals(FeatureValue.StringValue("2026-01-01T00:00:00Z"), ValueMapper.toFeatureValue(Value(at)))
        assertEquals(FeatureValue.NullValue, ValueMapper.toFeatureValue(Value()))
    }

    @Test
    fun `structure with nested values converts`() {
        val v = Value(ImmutableStructure(mapOf("a" to Value(listOf(Value(true), Value("x"))))))
        val expected =
            FeatureValue.ObjectValue(
                mapOf("a" to FeatureValue.ArrayValue(listOf(FeatureValue.BooleanValue(true), FeatureValue.StringValue("x")))),
            )
        assertEquals(expected, ValueMapper.toFeatureValue(v))
    }
}
