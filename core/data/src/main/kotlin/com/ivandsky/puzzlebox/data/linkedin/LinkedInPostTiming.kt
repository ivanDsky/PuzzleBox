package com.ivandsky.puzzlebox.data.linkedin

import android.util.Log
import com.ivandsky.puzzlebox.model.GameId

/**
 * Logcat timing of one post under [TAG], a line per LinkedIn request and one when it settles: the time the app spent
 * before the request and the time LinkedIn took to answer it. It names the game, the step and milliseconds only,
 * never the profile, the session or the result, so it is safe in any build.
 */
internal class LinkedInPostTiming(private val game: GameId, private val nanoTime: () -> Long = System::nanoTime) {
    private val start = nanoTime()
    private var mark = start

    /** Runs a whole post and logs how it settled. */
    suspend fun post(run: suspend (LinkedInPostTiming) -> LinkedInPostState): LinkedInPostState {
        val outcome = run(this)
        val end = nanoTime()
        Log.d(TAG, "$game settled $outcome app=${ms(mark, end)}ms total=${ms(start, end)}ms")
        return outcome
    }

    /** Runs the LinkedIn request named [step]. */
    suspend fun <T> call(step: String, request: suspend () -> T): T {
        val asked = nanoTime()
        val answer = request()
        val answered = nanoTime()
        Log.d(TAG, "$game $step app=${ms(mark, asked)}ms linkedin=${ms(asked, answered)}ms")
        mark = answered
        return answer
    }

    private fun ms(from: Long, to: Long): Long = (to - from) / 1_000_000

    companion object {
        const val TAG = "LinkedInPostTiming"
    }
}
