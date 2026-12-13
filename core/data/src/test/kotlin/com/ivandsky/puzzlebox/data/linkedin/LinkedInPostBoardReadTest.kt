package com.ivandsky.puzzlebox.data.linkedin

import com.ivandsky.puzzlebox.game.linkedin.LinkedInBoard
import com.ivandsky.puzzlebox.game.linkedin.LinkedInOwnResult
import com.ivandsky.puzzlebox.game.linkedin.LinkedInRead
import com.ivandsky.puzzlebox.game.linkedin.LinkedInSendResult
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LinkedIn serves a day's connections board only to a player who has played the day, so a post that ends with
 * the result on LinkedIn reads the board then, and a post that put nothing there reads none.
 */
@Ignore("quarantine #2132 until 2026-12-14")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkedInPostBoardReadTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val rigs = mutableListOf<LinkedInPostRig>()

    @After
    fun tearDown() {
        rigs.forEach { it.close() }
    }

    private fun TestScope.rig(callLimit: Int = 100): LinkedInPostRig =
        LinkedInPostRig(this, folder.newFolder(), callLimit = callLimit).also { rigs += it }

    /**
     * Runs the scheduler until the post's board reads have reached [reads] and stored a board. Room answers on its own
     * thread, which the test scheduler does not see, so a fixed number of rounds is a race on a loaded machine; this
     * waits for the thing itself. The clock stays put unless [stepMs] is set: the retries' delays live in the app scope,
     * which the test treats as background, and advanceUntilIdle does not wait for background work, so a retry is fired
     * by moving the clock, never by idling. Returns the virtual milliseconds the wait moved the clock by.
     */
    private suspend fun TestScope.awaitBoard(
        rig: LinkedInPostRig,
        reads: Int = 1,
        ghosts: Int = 1,
        stepMs: Long = 0,
        leadMs: Long = 0,
        waitNanos: Long = AWAIT_NANOS,
    ): Long {
        val started = testScheduler.currentTime
        if (leadMs > 0) advanceTimeBy(leadMs)
        val deadline = System.nanoTime() + waitNanos
        while ((rig.boardReads < reads || rig.storedGhosts().size < ghosts) && System.nanoTime() < deadline) {
            if (stepMs > 0) {
                advanceTimeBy(stepMs)
                Thread.sleep(1)
            }
            runCurrent()
        }
        return testScheduler.currentTime - started
    }

    /**
     * Gives the read that just ended the real time to store its board and arm its next delay while the clock stands
     * still. A delay is armed once Room has answered the read's store; a clock that moves meanwhile counts Room's
     * latency into the gap, which on a loaded machine is a read "late" by the machine, not by the app.
     */
    private suspend fun TestScope.quiesce(rig: LinkedInPostRig) {
        repeat(QUIESCE_ROUNDS) {
            runCurrent()
            rig.storedGhosts()
            Thread.sleep(5)
        }
        runCurrent()
    }

    /** Lets the clock run far past every retry, Room's thread included, to show that no read is left to come. */
    private suspend fun TestScope.settleLate(rig: LinkedInPostRig) {
        repeat(3) {
            rig.storedGhosts()
            advanceTimeBy(10 * BOARD_RETRY_BACKOFF_MS.sum())
            runCurrent()
        }
    }

    /** Waits, in real time and without moving the clock, until Room's answers have told [pending] to be [expected]. */
    private fun TestScope.awaitPending(pending: StateFlow<Boolean>, expected: Boolean) {
        val deadline = System.nanoTime() + AWAIT_NANOS
        while (pending.value != expected && System.nanoTime() < deadline) {
            runCurrent()
            Thread.sleep(1)
        }
        assertEquals("the board is pending", expected, pending.value)
    }

    private val withoutMe = LinkedInRead.Ok(LinkedInBoard(LinkedInPostRig.BOARD.rows.filter { it.memberRef != "me" }))

    @Test
    fun `a post that ends Posted reads the day's board once and stores it`() = runTest {
        val rig = rig()
        rig.postable()
        rig.boardable()

        val result = rig.submit()
        awaitBoard(rig, ghosts = 2)

        assertEquals(LinkedInPostState.Posted, result)
        assertEquals(1, rig.boardReads)
        assertEquals(listOf("board:me:6:712:0"), rig.source.calls.filter { it.startsWith("board:") })
        assertEquals(listOf("friend", "me"), rig.storedGhosts().sorted())
        settleLate(rig)
        assertEquals(1, rig.boardReads)
    }

    @Test
    fun `a post that finds the result already on LinkedIn reads the board once`() = runTest {
        val rig = rig()
        rig.postable()
        rig.boardable()
        rig.poster.sendReply = LinkedInSendResult.AlreadyPlayed

        val result = rig.submit()
        awaitBoard(rig, ghosts = 2)
        settleLate(rig)

        assertEquals(LinkedInPostState.AlreadyOnLinkedIn, result)
        assertEquals(1, rig.boardReads)
        assertEquals(listOf("friend", "me"), rig.storedGhosts().sorted())
    }

    @Test
    fun `a check that finds the day already solved reads the board once`() = runTest {
        val rig = rig()
        rig.postable()
        rig.boardable()
        rig.source.respondOwn("me", 6, 712, LinkedInRead.Ok(LinkedInOwnResult.Solved(timeSeconds = 70, hintFree = true)))

        val result = rig.submit()
        awaitBoard(rig)
        settleLate(rig)

        assertEquals(LinkedInPostState.AlreadyOnLinkedIn, result)
        assertEquals(1, rig.boardReads)
    }

    @Test
    fun `a board still cached from before the post is read again, whatever its cache window says`() = runTest {
        val rig = rig()
        rig.postable()
        rig.boardable()
        rig.logBoardRead(fetchedAtMs = LinkedInPostRig.NOW)

        rig.submit()
        awaitBoard(rig)
        settleLate(rig)

        assertEquals(1, rig.boardReads)
    }

    @Test
    fun `a post that ends in any other state reads no board`() = runTest {
        val sends = listOf(
            LinkedInSendResult.Offline,
            LinkedInSendResult.Unknown,
            LinkedInSendResult.SignedOut,
            LinkedInSendResult.Rejected(LinkedInRead.Rejected.Kind.RateLimited),
        )

        val reads = sends.map { reply ->
            val rig = rig()
            rig.postable()
            rig.boardable()
            rig.poster.sendReply = reply
            rig.submit()
            settleLate(rig)
            rig.boardReads
        }
        val refused = rig().apply {
            postable()
            boardable()
            link.setPosting(null)
        }
        refused.submit()
        settleLate(refused)

        assertEquals(List(sends.size) { 0 }, reads)
        assertEquals(0, refused.boardReads)
    }

    @Test
    fun `the board read takes a call slot of the same budget`() = runTest {
        val rig = rig(callLimit = 4)
        rig.postable()
        rig.boardable()

        rig.submit()
        awaitBoard(rig)

        assertEquals(false, rig.budget.tryAcquire())
    }

    @Test
    fun `a board that does not hold the player yet is read again within seconds, and once it does no more`() = runTest {
        val rig = rig()
        rig.postable()
        rig.boardable(withoutMe)
        val pending = rig.watchPending()

        rig.submit()
        awaitBoard(rig)
        assertEquals(1, rig.boardReads)
        awaitPending(pending, true)

        rig.source.respondBoard("me", 6, 712, 0, LinkedInRead.Ok(LinkedInPostRig.BOARD))
        val waitedMs = awaitBoard(rig, reads = 2, stepMs = 100)
        awaitBoard(rig, reads = 2, ghosts = 2)
        settleLate(rig)

        assertTrue("waited ${waitedMs}ms for the second read", waitedMs < 5_000)
        assertEquals(2, rig.boardReads)
        assertEquals(listOf("friend", "me"), rig.storedGhosts().sorted())
        awaitPending(pending, false)
    }

    @Test
    fun `a board that still does not hold the player is read three more times, 3 then 6 then 12 seconds apart, and then no more`() = runTest {
        val rig = rig()
        rig.postable()
        rig.boardable(withoutMe)
        val pending = rig.watchPending()

        rig.submit()
        awaitBoard(rig)
        val gaps = BOARD_RETRY_BACKOFF_MS.mapIndexed { index, wait ->
            quiesce(rig)
            awaitBoard(rig, reads = index + 2, stepMs = 1, leadMs = wait - 1)
        }
        settleLate(rig)

        assertEquals(4, rig.boardReads)
        BOARD_RETRY_BACKOFF_MS.zip(gaps).forEach { (wait, gap) -> assertTrue("read after $gap ms, due after $wait", gap in wait - CLOCK_SLACK_MS..wait + 100) }
        awaitPending(pending, false)
    }

    @Test
    fun `the board is pending from the post until the reads end`() = runTest {
        val rig = rig()
        rig.postable()
        rig.boardable(withoutMe)
        val pending = rig.watchPending()

        rig.submit()
        awaitBoard(rig)
        awaitPending(pending, true)
        awaitBoard(rig, reads = 4, stepMs = 500)
        settleLate(rig)

        awaitPending(pending, false)
    }

    @Test
    fun `a board read that could not reach LinkedIn leaves nothing pending`() = runTest {
        val rig = rig()
        rig.postable()
        rig.boardable(LinkedInRead.Offline)
        val pending = rig.watchPending()

        rig.submit()
        awaitBoard(rig, ghosts = 0)
        settleLate(rig)

        awaitPending(pending, false)
    }

    @Test
    fun `a board read that could not reach LinkedIn is not retried`() = runTest {
        val rig = rig()
        rig.postable()
        rig.boardable(LinkedInRead.Offline)

        rig.submit()
        awaitBoard(rig, ghosts = 0)
        settleLate(rig)

        assertEquals(1, rig.boardReads)
    }

    private companion object {
        const val AWAIT_NANOS = 20_000_000_000L
        const val QUIESCE_ROUNDS = 10
        const val CLOCK_SLACK_MS = 2L
    }
}
