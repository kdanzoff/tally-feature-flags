package io.github.kdanzoff.tally.core.application.spi

import io.github.kdanzoff.tally.core.application.FakeFeatureEvaluation
import io.github.kdanzoff.tally.core.domain.model.FeatureContext
import io.github.kdanzoff.tally.core.domain.model.FeatureKey
import io.github.kdanzoff.tally.core.domain.value.FeatureValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FeatureTypeTest {
    @Test
    fun `forClass maps every supported class to its singleton`() {
        assertSame(FeatureType.BooleanType, FeatureType.forClass(Boolean::class))
        assertSame(FeatureType.StringType, FeatureType.forClass(String::class))
        assertSame(FeatureType.IntType, FeatureType.forClass(Int::class))
        assertSame(FeatureType.LongType, FeatureType.forClass(Long::class))
        assertSame(FeatureType.DoubleType, FeatureType.forClass(Double::class))
        assertSame(FeatureType.ObjectType, FeatureType.forClass(FeatureValue::class))
    }

    @Test
    fun `forClass rejects unsupported classes naming the class`() {
        val ex = assertFailsWith<IllegalArgumentException> { FeatureType.forClass(Float::class) }
        assertTrue(ex.message!!.contains("kotlin.Float"))
        assertFailsWith<IllegalArgumentException> { FeatureType.forClass(FeatureValue.NullValue::class) }
    }

    @Test
    fun `reified extension builds the request for the inferred type`() {
        val fake = FakeFeatureEvaluation()
        val key = FeatureKey("k")
        val ctx = FeatureContext("u")
        assertEquals(true, fake.evaluate(key, true, ctx).value)
        assertEquals("s", fake.evaluate(key, "s", ctx).value)
        assertEquals(1, fake.evaluate(key, 1, ctx).value)
        assertEquals(2L, fake.evaluate(key, 2L, ctx).value)
        assertEquals(3.5, fake.evaluate(key, 3.5, ctx).value)
        assertEquals(FeatureValue.NullValue, fake.evaluate<FeatureValue>(key, FeatureValue.NullValue, ctx).value)
        assertEquals(listOf("boolean", "string", "int", "long", "double", "object"), fake.calls.map { it.method })
        assertEquals(ctx, fake.calls.first().context)
    }

    @Test
    fun `reified extension rejects an unsupported inferred type`() {
        assertFailsWith<IllegalArgumentException> {
            FakeFeatureEvaluation().evaluate(FeatureKey("k"), FeatureValue.NullValue, FeatureContext.EMPTY)
        }
    }
}
