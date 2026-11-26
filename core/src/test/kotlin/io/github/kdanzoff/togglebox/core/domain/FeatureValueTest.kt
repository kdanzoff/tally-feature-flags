package io.github.kdanzoff.togglebox.core.domain

import io.github.kdanzoff.togglebox.core.domain.exception.UnsupportedFeatureValueException
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue.ArrayValue
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue.BooleanValue
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue.NullValue
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue.NumberValue
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue.ObjectValue
import io.github.kdanzoff.togglebox.core.domain.value.FeatureValue.StringValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class FeatureValueTest {
    @Test
    fun `converts scalars`() {
        assertEquals(NullValue, FeatureValue.of(null))
        assertEquals(StringValue("a"), FeatureValue.of("a"))
        assertEquals(BooleanValue(true), FeatureValue.of(true))
        assertEquals(NumberValue(1.0), FeatureValue.of(1))
        assertEquals(NumberValue(2.0), FeatureValue.of(2L))
        assertEquals(NumberValue(1.5), FeatureValue.of(1.5f))
        assertEquals(NumberValue(2.5), FeatureValue.of(2.5))
        assertSame(NullValue, FeatureValue.of(NullValue))
    }

    @Test
    fun `converts nested structures and round trips through toPlain`() {
        val plain =
            mapOf(
                "name" to "x",
                "n" to 1.0,
                "ok" to true,
                "none" to null,
                "items" to listOf(1.0, "a", mapOf("deep" to listOf(false))),
            )
        val value = FeatureValue.of(plain)
        assertEquals(plain, value.toPlain())
        assertEquals(value, FeatureValue.of(value.toPlain()))
    }

    @Test
    fun `iterables become arrays and integers become doubles in toPlain`() {
        assertEquals(ArrayValue(listOf(NumberValue(1.0), NullValue)), FeatureValue.of(setOf(1, null)))
        assertEquals(listOf(1.0), FeatureValue.of(listOf(1)).toPlain())
        assertNull(NullValue.toPlain())
    }

    @Test
    fun `defensively copies maps and lists`() {
        val m = mutableMapOf<String, FeatureValue>("a" to NullValue)
        val l = mutableListOf<FeatureValue>(NullValue)
        val o = ObjectValue(m)
        val a = ArrayValue(l)
        m["b"] = NullValue
        l.add(NullValue)
        assertEquals(1, o.value.size)
        assertEquals(1, a.value.size)

        @Suppress("UNCHECKED_CAST")
        assertFailsWith<UnsupportedOperationException> { (o.value as MutableMap<String, FeatureValue>)["z"] = NullValue }

        @Suppress("UNCHECKED_CAST")
        assertFailsWith<UnsupportedOperationException> { (a.value as MutableList<FeatureValue>).add(NullValue) }
        assertEquals(ObjectValue(mapOf("a" to NullValue)), o)
        assertEquals(ObjectValue(mapOf("a" to NullValue)).hashCode(), o.hashCode())
        assertEquals(ArrayValue(listOf(NullValue)), a)
    }

    @Test
    fun `rejects unsupported input`() {
        assertFailsWith<UnsupportedFeatureValueException> { FeatureValue.of(Any()) }
        assertFailsWith<UnsupportedFeatureValueException> { FeatureValue.of(mapOf(1 to "a")) }
        assertFailsWith<UnsupportedFeatureValueException> { FeatureValue.of(listOf(Any())) }
    }
}
