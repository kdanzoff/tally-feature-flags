package io.github.kdanzoff.tally.openfeature.contract

/** A running (usually in-process mock) vendor backend serving one [ContractFlags] set. */
public interface ContractBackend : AutoCloseable {
    /**
     * Makes the backend unreachable or failing from now on (stop the server / answer 500), while runtimes created from it
     * stay alive. The default stops the backend; override to simulate failures without closing it.
     */
    public fun breakTransport() {
        close()
    }

    /** Stops the backend. Must be idempotent. */
    override fun close()
}
