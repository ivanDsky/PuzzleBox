package com.ivandsky.puzzlebox.data.linkedin

import android.util.Log
import com.ivandsky.puzzlebox.model.GameId

/**
 * Logcat timing of the day reads under [TAG], a line per LinkedIn request: who asked (the player, or a screen in the
 * background), the time the app held the request before sending it, mostly the wait for a call slot, and the time
 * LinkedIn took to answer. It names the game, the step and milliseconds only, never the profile or the result, so it
 * is safe in any build.
 */
internal class LinkedInBoardTiming(private val nanoTime: () -> Long = System::nanoTime) {

    /** The moment a read starts, before its wait for a slot; handed back to [call]. */
    fun start(): Long = nanoTime()

    /** Runs the LinkedIn request named [step] of a read that started at [since]. */
    suspend fun <T> call(game: GameId, step: String, userStarted: Boolean, since: Long, request: suspend () -> T): T {
        val asked = nanoTime()
        val answer = request()
        val answered = nanoTime()
        val by = if (userStarted) "user" else "background"
        Log.d(TAG, "$game $step $by app=${ms(since, asked)}ms linkedin=${ms(asked, answered)}ms")
        return answer
    }

    /**
     * The line of one board read after a post: which [attempt] it was (0 is the read the post made), the [delayMs] the
     * retry waited before it, how it ended ([LinkedInBoardAfterPost.Result.Published] is logged as fresh) and the time
     * it took from [since].
     */
    fun boardAfterPost(game: GameId, attempt: Int, delayMs: Long, result: LinkedInBoardAfterPost.Result, since: Long) {
        val ended = if (result == LinkedInBoardAfterPost.Result.Published) "fresh" else result.name
        Log.d(TAG, "$game board after post attempt=$attempt delay=${delayMs}ms result=$ended took=${ms(since, nanoTime())}ms")
    }

    private fun ms(from: Long, to: Long): Long = (to - from) / 1_000_000

    companion object {
        const val TAG = "LinkedInBoardTiming"
    }
}
