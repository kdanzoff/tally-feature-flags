package io.github.kdanzoff.tally.openfeature

import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs one evaluation on a worker thread and waits at most [timeout] for it (issue #74, ADR 0009).
 *
 * The pool is a bulkhead: at most [MAX_THREADS] evaluations run at once. A hung provider can therefore pin at most that many
 * (daemon) threads; further evaluations are rejected immediately instead of queueing, so the caller is never blocked longer
 * than [timeout]. A timed-out task is interrupted, but a provider that ignores interrupts keeps its thread until it returns.
 */
internal class BoundedEvaluator(
    private val timeout: Duration,
    runtimeName: String,
) : AutoCloseable {
    private val counter = AtomicInteger()
    private val executor =
        ThreadPoolExecutor(0, MAX_THREADS, IDLE_SECONDS, TimeUnit.SECONDS, SynchronousQueue()) { task ->
            Thread(task, "tally-eval-$runtimeName-${counter.incrementAndGet()}").apply { isDaemon = true }
        }

    /**
     * @throws TimeoutException if the evaluation did not finish in time.
     * @throws RejectedExecutionException if [MAX_THREADS] evaluations are already running or the evaluator is closed.
     * @throws InterruptedException if the calling thread was interrupted (the evaluation is cancelled).
     * @throws Throwable whatever the evaluation itself threw.
     */
    @Suppress("ThrowsCount")
    fun <T> run(call: () -> T): T {
        val future = executor.submit(Callable { call() })
        try {
            return future.get(timeout.toNanos(), TimeUnit.NANOSECONDS)
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } catch (e: TimeoutException) {
            future.cancel(true)
            throw e
        } catch (e: InterruptedException) {
            future.cancel(true)
            throw e
        }
    }

    override fun close() {
        executor.shutdownNow()
    }

    private companion object {
        const val MAX_THREADS = 64
        const val IDLE_SECONDS = 30L
    }
}
