package io.github.kdanzoff.togglebox.core.application.service

import io.github.kdanzoff.togglebox.core.application.api.RuntimeState
import io.github.kdanzoff.togglebox.core.domain.exception.FeatureToggleStateException
import java.util.concurrent.atomic.AtomicReference

/**
 * Thread-safe lifecycle state machine for [io.github.kdanzoff.togglebox.core.application.api.FeatureToggleRuntime]
 * implementations. Transitions are atomic (compare-and-set); illegal ones throw [FeatureToggleStateException].
 *
 * ```
 * CREATED -> INITIALIZING -> READY -> CLOSING -> CLOSED
 *               \-> CLOSED (initialization failed)
 * CREATED/INITIALIZING/READY -> CLOSING (close)
 * ```
 */
public class RuntimeLifecycle {
    private val current = AtomicReference(RuntimeState.CREATED)

    /** Current state. */
    public val state: RuntimeState get() = current.get()

    /**
     * Starts initialization. Returns `true` if this call moved CREATED to INITIALIZING (caller must initialize),
     * `false` if already READY (no-op).
     *
     * @throws FeatureToggleStateException if INITIALIZING, CLOSING or CLOSED.
     */
    public fun beginInitialize(): Boolean {
        while (true) {
            when (val s = current.get()) {
                RuntimeState.CREATED -> if (current.compareAndSet(s, RuntimeState.INITIALIZING)) return true
                RuntimeState.READY -> return false
                else -> throw FeatureToggleStateException("Cannot initialize a runtime in state $s")
            }
        }
    }

    /** INITIALIZING to READY. */
    public fun markReady() {
        transition(RuntimeState.INITIALIZING, RuntimeState.READY)
    }

    /** INITIALIZING to CLOSED, after the runtime released its resources following a failed initialization. */
    public fun markInitializationFailed() {
        transition(RuntimeState.INITIALIZING, RuntimeState.CLOSED)
    }

    /**
     * Starts closing. Returns `true` for exactly one caller (who must release resources and then call [markClosed]);
     * `false` if already CLOSING or CLOSED (idempotent close).
     */
    public fun beginClose(): Boolean {
        while (true) {
            val s = current.get()
            if (s == RuntimeState.CLOSING || s == RuntimeState.CLOSED) return false
            if (current.compareAndSet(s, RuntimeState.CLOSING)) return true
        }
    }

    /** CLOSING to CLOSED. */
    public fun markClosed() {
        transition(RuntimeState.CLOSING, RuntimeState.CLOSED)
    }

    /** @throws FeatureToggleStateException unless READY. */
    public fun requireReady() {
        val s = current.get()
        if (s != RuntimeState.READY) throw FeatureToggleStateException("Runtime is not ready (state $s)")
    }

    private fun transition(
        from: RuntimeState,
        to: RuntimeState,
    ) {
        if (!current.compareAndSet(from, to)) {
            throw FeatureToggleStateException("Illegal transition to $to from ${current.get()} (expected $from)")
        }
    }
}
