package com.ivandsky.puzzlebox.data.linkedin

import com.ivandsky.puzzlebox.model.GameId
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The board read a post makes once the day's result is on LinkedIn, which serves a connections board only to a
 * player who has played the day. It goes through the day sync's link checks and stores and counts in its budget, but
 * as the follow-up of the player's own post it never waits for a slot, and it never asks the day's cache window:
 * whatever board the phone read before the post was read without the player's result.
 */
internal interface LinkedInBoardAfterPost {

    /** Reads the board of [game]'s [day] as [profileId] now, once, and says how that ended. */
    suspend fun read(game: GameId, day: LocalDate, profileId: String): Result

    /** Says whether the post of [game]'s [day] is waiting for its board: what a screen of the day shows as loading. */
    fun setBoardPending(game: GameId, day: LocalDate, profileId: String, pending: Boolean)

    enum class Result {
        /** The board was stored and holds the player's own row. */
        Published,

        /** The board was stored but LinkedIn does not list the player on it yet. */
        NotYet,

        /** Nothing was stored: offline, paused, unlinked, or the day has no board to address. */
        NotRead,
    }
}

/** The waits before each further read of a board that does not list the player: gaps, not times since the post. */
internal val BOARD_RETRY_BACKOFF_MS = listOf(3_000L, 6_000L, 12_000L)

/**
 * Reads the board after a post that ended with the result on LinkedIn ([LinkedInPostState.Posted] or
 * [LinkedInPostState.AlreadyOnLinkedIn]) and nothing else. LinkedIn may serve the board without the player for a
 * moment after the post, so a board that does not list them is read again after each of [BOARD_RETRY_BACKOFF_MS]
 * and then no more, stopping at the first that does. The board is pending from the post until the last read ends,
 * however it ends. It runs in this scope, the app's: the result page may be left before the answer, and the board must
 * still be stored.
 */
internal fun CoroutineScope.readBoardAfterPost(
    reader: LinkedInBoardAfterPost,
    outcome: LinkedInPostState,
    game: GameId,
    day: LocalDate,
    profileId: String,
    timing: LinkedInBoardTiming = LinkedInBoardTiming(),
) {
    if (outcome != LinkedInPostState.Posted && outcome != LinkedInPostState.AlreadyOnLinkedIn) return
    reader.setBoardPending(game, day, profileId, true)
    // Atomic: the flag is raised, so the body must start to lower it, even in a scope that is already cancelled.
    launch(start = CoroutineStart.ATOMIC) {
        try {
            var attempt = 0
            while (true) {
                val waited = BOARD_RETRY_BACKOFF_MS.getOrElse(attempt - 1) { 0L }
                delay(waited)
                val since = timing.start()
                val result = reader.read(game, day, profileId)
                timing.boardAfterPost(game, attempt, waited, result, since)
                if (result != LinkedInBoardAfterPost.Result.NotYet || attempt == BOARD_RETRY_BACKOFF_MS.size) break
                attempt++
            }
        } finally {
            reader.setBoardPending(game, day, profileId, false)
        }
    }
}
