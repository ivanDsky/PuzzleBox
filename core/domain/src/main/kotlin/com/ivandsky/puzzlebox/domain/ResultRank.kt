package com.ivandsky.puzzlebox.domain

/** The Results rank row: where the player stands on today's board, or why there is no row. */
sealed interface ResultRank {
    /** Board not loaded, unavailable, or the player's own entry is not posted yet: no row. */
    data object Hidden : ResultRank

    /** The player's post made LinkedIn serve a fresh board that is still being read: the row shows loading, not the old place. */
    data object Loading : ResultRank

    /** Signed out: the row offers sign in. */
    data object SignedOut : ResultRank

    /**
     * 1-based [position] among [count] entries; [topPercent] is `max(1, ceil(position / count * 100))`.
     * [withConnections] is the player's place once the LinkedIn connections who played the day join the board; null
     * when none of them has a time, so the row is exactly the PuzzleBox rank alone. [amongFriends] is true when
     * [position] and [count] are the player's place among their friends and connections (Friends scope), false
     * when they are the whole board's.
     */
    data class Ranked(
        val position: Int,
        val count: Int,
        val topPercent: Int,
        val withConnections: WithConnections? = null,
        val amongFriends: Boolean = false,
    ) : ResultRank

    /**
     * The 1-based [position] among [count] players and connections with a time. Equal scores share a place, so the
     * place is one more than the entries strictly ahead, as the board draws it.
     */
    data class WithConnections(val position: Int, val count: Int)
}
