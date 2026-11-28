package io.github.kdanzoff.tally.provider.growthbook

import io.github.kdanzoff.tally.core.FeatureToggleInitializationException
import io.github.kdanzoff.tally.openfeature.spi.OpenFeatureManagedProvider
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderConfiguration
import io.github.kdanzoff.tally.provider.growthbook.GrowthBookFeatureProviderFactory
import java.io.File
import java.net.URLClassLoader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GrowthBookFeatureProviderFactoryTest {
    private val config = GrowthBookFeatureProviderConfiguration("sdk-test", "http://127.0.0.1:1")

    @Test
    fun `creates an uninitialized growthbook managed provider`() {
        val managed = GrowthBookFeatureProviderFactory().create(config)
        try {
            assertEquals("growthbook", managed.providerId)
            assertTrue(managed is OpenFeatureManagedProvider)
        } finally {
            managed.close()
        }
    }

    @Test
    fun `the sdk presence guard throws an actionable exception for a missing class`() {
        val e =
            assertFailsWith<FeatureToggleInitializationException> {
                GrowthBookFeatureProviderFactory("does.not.Exist").create(config)
            }
        val message = e.message.orEmpty()
        assertTrue("https://jitpack.io" in message, message)
        assertTrue("com.github.growthbook.growthbook-sdk-java:lib:0.13.0" in message, message)
        assertTrue("classpath" in message, message)
        assertTrue("sdk-test" !in message)
    }

    @Test
    fun `the guard passes for a present class`() {
        GrowthBookFeatureProviderFactory("java.lang.String").create(config).close()
    }

    @Test
    fun `without the sdk on the classpath the factory fails cleanly instead of with a linkage error`() {
        // Same classes as this test run, minus the GrowthBook SDK jar (and Gson), loaded by an isolated class loader.
        val urls =
            System
                .getProperty("java.class.path")
                .split(File.pathSeparator)
                .filterNot { it.contains("/lib-0.13.0") || it.contains("gson") }
                .map { File(it).toURI().toURL() }
        URLClassLoader(urls.toTypedArray(), ClassLoader.getPlatformClassLoader()).use { loader ->
            val factoryClass = loader.loadClass(GrowthBookFeatureProviderFactory::class.java.name)
            val configClass = loader.loadClass(GrowthBookFeatureProviderConfiguration::class.java.name)
            val configuration = configClass.getConstructor(String::class.java).newInstance("sdk-test")
            val factory = factoryClass.getConstructor().newInstance()
            val create = factoryClass.getMethod("create", configClass)
            val e = assertFailsWith<java.lang.reflect.InvocationTargetException> { create.invoke(factory, configuration) }
            assertEquals(FeatureToggleInitializationException::class.java.name, e.targetException.javaClass.name)
            assertTrue("https://jitpack.io" in e.targetException.message.orEmpty())
        }
    }
}
