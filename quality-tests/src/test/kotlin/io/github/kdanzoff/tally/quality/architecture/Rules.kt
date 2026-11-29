package io.github.kdanzoff.tally.quality.architecture

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.JavaCall
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.domain.JavaField
import com.tngtech.archunit.core.domain.JavaMember
import com.tngtech.archunit.core.domain.JavaModifier
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.OpenFeatureAPI

/**
 * The reusable rule implementations (spec section 16, docs/design/e7-quality.md Q1). Each takes the classes it applies to as a
 * parameter, so the real checks and the negative fixtures run exactly the same code.
 */
internal object Rules {
    /** Vendor SDKs and HTTP/JSON client libraries of the providers. */
    val VENDOR = arrayOf("com.posthog..", "io.growthbook..", "growthbook..", "okhttp3..", "okio..", "com.google.gson..")
    val SPRING = arrayOf("org.springframework..")

    /** Logging IMPLEMENTATIONS and other facades: never used by library main code. Only the SLF4J API (`org.slf4j..`) is allowed. */
    val LOGGING = arrayOf("ch.qos..", "org.apache.logging..", "java.util.logging..", "org.apache.commons.logging..", "org.slf4j.simple..")
    val OPENFEATURE = arrayOf("dev.openfeature..")

    private val GLOBAL_OPENFEATURE_CALLS = setOf("shutdown", "setEvaluationContext", "addHooks", "clearHooks")
    private val PROVIDER_BINDINGS = setOf("setProvider", "setProviderAndWait")

    private val MUTABLE_STATIC_TYPES =
        listOf(
            "java.util.concurrent.ConcurrentMap",
            "java.util.concurrent.BlockingQueue",
            "java.util.concurrent.atomic.",
            "java.lang.StringBuilder",
            "java.lang.StringBuffer",
            "java.text.DateFormat",
        )

    fun mustNotDependOn(
        packages: String,
        vararg forbidden: String,
    ): ArchRule =
        noClasses()
            .that()
            .resideInAPackage(packages)
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(*forbidden)

    /** No classes may be in a package cycle between the slices matched by [pattern]. */
    fun freeOfCycles(pattern: String): ArchRule = slices().matching(pattern).should().beFreeOfCycles()

    /** No method of the selected classes touches the global, shared OpenFeature state: global shutdown, global context, global hooks. */
    fun noGlobalOpenFeatureCalls(): ArchRule =
        noClasses()
            .should()
            .callMethodWhere(
                object : DescribedPredicate<JavaCall<*>>("call global OpenFeatureAPI state (${GLOBAL_OPENFEATURE_CALLS.joinToString()})") {
                    override fun test(call: JavaCall<*>): Boolean =
                        call.targetOwner.isEquivalentTo(OpenFeatureAPI::class.java) && call.name in GLOBAL_OPENFEATURE_CALLS
                },
            )

    /** `setProvider(provider)` / `setProviderAndWait(provider)` without a domain replace the default provider. */
    fun noDefaultProviderBinding(): ArchRule =
        noClasses()
            .should()
            .callMethodWhere(
                object : DescribedPredicate<JavaCall<*>>("bind the default OpenFeature provider (no domain argument)") {
                    override fun test(call: JavaCall<*>): Boolean =
                        call.targetOwner.isEquivalentTo(OpenFeatureAPI::class.java) &&
                            call.name in PROVIDER_BINDINGS &&
                            call.target.rawParameterTypes
                                .firstOrNull()
                                ?.isAssignableTo(FeatureProvider::class.java) == true
                },
            )

    /** Non-final static fields. Kotlin `object`/`companion` state compiles to static fields too, so `var`s there are caught. */
    fun noMutableStaticFields(): ArchRule =
        fields()
            .that()
            .areStatic()
            .should()
            .beFinal()
            .because("static mutable state is forbidden")

    /**
     * Static fields (even final ones) holding a mutable container or atomic: atomics, builders, concurrent collections and any
     * concrete (non-interface) collection or map class. A field merely declared as the read-only interface `Map`/`List`/`Set`
     * cannot be told apart from an immutable one by bytecode, so those are reviewed by hand (documented limit).
     */
    fun noStaticMutableContainers(): ArchRule =
        fields()
            .that()
            .areStatic()
            .should(
                object : ArchCondition<JavaField>("not hold a mutable shared container") {
                    override fun check(
                        field: JavaField,
                        events: ConditionEvents,
                    ) {
                        val type = field.rawType
                        val concreteCollection =
                            !type.isInterface &&
                                (type.isAssignableTo(Collection::class.java) || type.isAssignableTo(Map::class.java))
                        val mutable = concreteCollection || MUTABLE_STATIC_TYPES.any { type.isAssignableTo(it) || type.name.startsWith(it) }
                        events.add(SimpleConditionEvent(field, !mutable, "${field.fullName} is a static ${type.name}"))
                    }
                },
            )

    /**
     * Public (and protected) API of the public classes in [root] may only mention JDK, Kotlin and [root] types: parameters,
     * return types, fields, supertypes, including generic type arguments. Returns one message per leak.
     */
    fun publicApiLeaks(
        classes: JavaClasses,
        root: String,
    ): List<String> {
        val allowed = listOf("java.", "javax.", "kotlin.", "$root.")

        fun JavaClass.isAllowed(): Boolean = allowed.any { name.startsWith(it) } || isPrimitive

        val leaks = ArrayList<String>()
        for (type in classes.filter { it.name.startsWith("$root.") && it.isPublicApi() }) {
            val involved = LinkedHashMap<String, Set<JavaClass>>()
            type.superclass.ifPresent { involved["superclass"] = it.allInvolvedRawTypes.toSet() }
            type.interfaces.forEachIndexed { i, t -> involved["interface $i"] = t.allInvolvedRawTypes.toSet() }
            type.fields.filter { it.isPublicApi() }.forEach { involved["field ${it.name}"] = it.type.allInvolvedRawTypes.toSet() }
            (type.methods + type.constructors).filter { it.isPublicApi() }.forEach { m ->
                involved["${m.fullName} return"] = m.returnType.allInvolvedRawTypes.toSet()
                m.parameterTypes.forEachIndexed { i, p -> involved["${m.fullName} param $i"] = p.allInvolvedRawTypes.toSet() }
            }
            for ((where, types) in involved) {
                types.filterNot { it.isAllowed() }.forEach { leaks += "${type.name}: $where exposes ${it.name}" }
            }
        }
        return leaks
    }

    private fun JavaClass.isPublicApi(): Boolean = modifiers.contains(JavaModifier.PUBLIC)

    private fun JavaMember.isPublicApi(): Boolean = modifiers.contains(JavaModifier.PUBLIC) || modifiers.contains(JavaModifier.PROTECTED)

    private val MAIN_CONFIGURATION = Regex("""^\s*(api|implementation|runtimeOnly|compileOnly|compileOnlyApi)\s*\(""")
    private val LOGGING_IMPLEMENTATION =
        Regex("logback|log4j|slf4j-simple|slf4j\\.simple|slf4j-jdk14|slf4j-reload4j|jul-to-slf4j|commons-logging")

    /** Dependency declarations of the production (non-test) configurations in [buildScript] that name a logging implementation. */
    fun loggingImplementationLines(buildScript: String): List<String> =
        buildScript
            .lines()
            .filter { MAIN_CONFIGURATION.containsMatchIn(it) && LOGGING_IMPLEMENTATION.containsMatchIn(it) }
            .map { it.trim() }

    /** `module: declaration` for every logging implementation declared in a published module's production dependencies. */
    fun publishedLoggingImplementations(rootDir: java.io.File): List<String> =
        PUBLISHED_MODULES.flatMap { module ->
            val script = java.io.File(rootDir, "$module/build.gradle.kts").readText()
            loggingImplementationLines(script).map { "$module: $it" }
        }

    private val PUBLISHED_MODULES =
        listOf(
            "core",
            "openfeature",
            "provider-growthbook",
            "provider-posthog",
            "spring",
            "spring-boot-3-autoconfigure",
            "spring-boot-3-starter",
            "spring-boot-4-autoconfigure",
            "spring-boot-4-starter",
        )
}
