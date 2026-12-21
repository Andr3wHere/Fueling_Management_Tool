package cz.ddt.fuelingmanagementtool.feature.camera

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OcrTextRecognizerReleaseTest {

    @Test
    fun `awaitWithDeferredRelease defers release until async task finishes after coroutine cancellation`() = runTest {
        var releaseCount = 0
        var started = false
        var savedOnSuccess: ((String) -> Unit)? = null
        var savedOnComplete: (() -> Unit)? = null
        var caughtCancellation = false

        val job = launch {
            try {
                awaitWithDeferredRelease(
                    onResourceReleased = { releaseCount++ }
                ) { onSuccess, _, onComplete ->
                    started = true
                    savedOnSuccess = onSuccess
                    savedOnComplete = onComplete
                }
            } catch (_: CancellationException) {
                caughtCancellation = true
            }
        }

        advanceUntilIdle()
        assertTrue(started)
        assertEquals(0, releaseCount)

        job.cancel()
        advanceUntilIdle()
        assertTrue(caughtCancellation)
        assertEquals(0, releaseCount)

        savedOnSuccess?.invoke("45.27 L")
        savedOnComplete?.invoke()
        assertEquals(1, releaseCount)
    }

    @Test
    fun `awaitWithDeferredRelease releases once on normal completion`() = runTest {
        var releaseCount = 0
        val result = awaitWithDeferredRelease(
            onResourceReleased = { releaseCount++ }
        ) { onSuccess, _, onComplete ->
            onSuccess("45.27 L")
            onComplete()
        }

        assertEquals("45.27 L", result)
        assertEquals(1, releaseCount)
    }

    @Test
    fun `awaitWithDeferredRelease releases once on async failure after cancellation`() = runTest {
        var releaseCount = 0
        var savedOnFailure: ((Throwable) -> Unit)? = null
        var savedOnComplete: (() -> Unit)? = null

        val job = launch {
            awaitWithDeferredRelease(
                onResourceReleased = { releaseCount++ }
            ) { _, onFailure, onComplete ->
                savedOnFailure = onFailure
                savedOnComplete = onComplete
            }
        }

        advanceUntilIdle()
        job.cancel()
        advanceUntilIdle()
        assertEquals(0, releaseCount)

        savedOnFailure?.invoke(RuntimeException("boom"))
        savedOnComplete?.invoke()
        assertEquals(1, releaseCount)
    }

    @Test
    fun `awaitWithDeferredRelease releases immediately when start throws synchronously`() = runTest {
        var releaseCount = 0
        var thrown: Throwable? = null

        try {
            awaitWithDeferredRelease(
                onResourceReleased = { releaseCount++ }
            ) { _, _, _ ->
                throw IllegalStateException("sync failure")
            }
        } catch (e: Throwable) {
            thrown = e
        }

        assertTrue(thrown is IllegalStateException)
        assertEquals("sync failure", thrown?.message)
        assertEquals(1, releaseCount)
    }

    @Test
    fun `awaitWithDeferredRelease releases without starting when coroutine is already cancelled`() = runTest {
        var releaseCount = 0
        var started = false
        var caughtCancellation = false

        val job = launch {
            cancel()
            try {
                awaitWithDeferredRelease(
                    onResourceReleased = { releaseCount++ }
                ) { _, _, _ ->
                    started = true
                }
            } catch (_: CancellationException) {
                caughtCancellation = true
            }
        }
        job.join()
        advanceUntilIdle()

        assertTrue(caughtCancellation)
        assertFalse(started)
        assertEquals(1, releaseCount)
    }
}
