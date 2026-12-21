package com.ivandsky.puzzlebox.domain

import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardEntry
import com.ivandsky.puzzlebox.domain.linkedin.LinkedInBoardView
import com.ivandsky.puzzlebox.domain.linkedin.LinkedInDayView
import com.ivandsky.puzzlebox.domain.ranks.FriendDay
import com.ivandsky.puzzlebox.domain.ranks.ObserveFriendDay
import com.ivandsky.puzzlebox.game.BestScore
import com.ivandsky.puzzlebox.game.GameRegistry
import com.ivandsky.puzzlebox.game.RankOrder
import com.ivandsky.puzzlebox.game.linkedin.linkedInScore
import com.ivandsky.puzzlebox.game.linkedin.linkedInTimeWins
import com.ivandsky.puzzlebox.game.linkedin.rankCombined
import com.ivandsky.puzzlebox.game.linkedin.rankedCount
import com.ivandsky.puzzlebox.model.GameId
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Derives the [ResultRank] of the signed-in player on [game]'s board for [day] from
 * [ObserveLeaderboard]. Entries already come sorted by the board's order; the rank is 1 plus the entries strictly
 * ahead of the player, so equal scores share a place. The player is matched by identity uid. Posts nothing.
 *
 * With [connections] (a day's LinkedIn view, read from the phone only) the rank also carries the player's place among
 * the PuzzleBox entries and the connections with a time, ranked by the game's own order. While that view says the
 * board read after the player's post is pending ([LinkedInDayView.boardPending], on either the view handed in or
 * the Friends setting's own read of the day) the rank is [ResultRank.Loading]. A board still loading is
 * [ResultRank.Loading] too, so a screen can hold the place's spot until the board answers; an unavailable board, or one
 * without the player, is [ResultRank.Hidden].
 *
 * With [friendDay] the rank follows the player's Friends/Global setting (F20): in Friends the position and count are
 * the player's place among their friends and connections, as the hub's Friends board has it ([FriendDay.standing]).
 * Global ranks exactly as above; with no setting to follow (a graph built without
 * [friendDay]) the flow is the one above, untouched.
 */
class ObserveResultRank(
    private val leaderboard: ObserveLeaderboard,
    private val registry: GameRegistry,
    private val friendDay: ObserveFriendDay?,
) {

    operator fun invoke(game: GameId, day: LocalDate, connections: Flow<LinkedInDayView>? = null): Flow<ResultRank> {
        val order = registry.rankOrderOf(game)
        val boards = leaderboard(game, day)
        // Without connections the board alone drives the rank, so its loading state shows as it always did.
        val read: Flow<Pair<TodayLeaderboard, LinkedInDayView?>> = if (connections == null) boards.map { it to null } else combine(boards, connections, ::Pair)
        val scope = friendDay?.invoke(game, day)
        val ranks = if (scope == null) {
            read.map { (board, view) -> rankOn(board, view, friends = null, order) }
        } else {
            combine(read, scope) { (board, view), friends -> rankOn(board, view, friends, order) }
        }
        return ranks.distinctUntilChanged()
    }

    private suspend fun rankOn(board: TodayLeaderboard, view: LinkedInDayView?, friends: FriendDay?, order: RankOrder): ResultRank {
        val signedIn = board as? TodayLeaderboard.SignedIn ?: return ResultRank.SignedOut
        // The player's post is waiting on LinkedIn's fresh board: the old place would be stale, so the row loads. Friends
        // ranks on its own collection of the day beside the caller's view, and the two emit out of order, so either one
        // pending loads the row and a place shows only once both have settled.
        if (view != null && (view.boardPending || friends?.connections?.boardPending == true)) return ResultRank.Loading
        val entries = when (val board = signedIn.board) {
            TodayLeaderboard.Board.Loading -> return ResultRank.Loading
            TodayLeaderboard.Board.Unavailable -> return ResultRank.Hidden
            is TodayLeaderboard.Board.Loaded -> board.snapshot.entries
        }
        val uid = signedIn.identity.uid
        // In Friends the place already counts the connections, so there is no second place to carry.
        if (friends != null) return friends.standing(entries, signedIn.identity, order)?.let { ranked(it.place, it.count, null, amongFriends = true) } ?: ResultRank.Hidden
        val index = entries.indexOfFirst { it.uid == uid }
        if (index < 0) return ResultRank.Hidden
        val mine = entries[index].score()
        val place = 1 + entries.count { order.comparator.compare(it.score(), mine) < 0 }
        return ranked(place, entries.size, withConnections(entries, index, view, order.comparator))
    }

    private fun ranked(position: Int, count: Int, withConnections: ResultRank.WithConnections?, amongFriends: Boolean = false) = ResultRank.Ranked(
        position,
        count,
        topPercent = maxOf(1, (position * 100 + count - 1) / count),
        withConnections = withConnections,
        amongFriends = amongFriends,
    )

    // A connection with a hidden time has no score, so it takes no place and is not counted. A LinkedIn time wins:
    // the player's own import stands in for their PuzzleBox time, and a connection named like an entry is that
    // entry at the connection's time.
    private fun withConnections(
        entries: List<LeaderboardEntry>,
        own: Int,
        view: LinkedInDayView?,
        order: Comparator<BestScore>,
    ): ResultRank.WithConnections? {
        if (view == null) return null
        val ghosts = (view.board as? LinkedInBoardView.Shown)?.ghosts.orEmpty()
        val entryScores = entries.map { it.score() }
        val wins = linkedInTimeWins(
            rowNames = entries.map { it.displayName },
            rowScores = entryScores,
            selfRow = own,
            ghostNames = ghosts.map { it.name },
            ghostScores = ghosts.map { ghost -> ghost.timeMs?.let { linkedInScore(it, ghost.hintFree) } },
            own = view.ownScore,
        )
        val kept = ghosts.filterIndexed { index, _ -> wins.ghostKept[index] }
        val keptScores = kept.map { ghost -> ghost.timeMs?.let { linkedInScore(it, ghost.hintFree) } }
        // Nothing from LinkedIn touches the board: the row is exactly the PuzzleBox rank alone.
        if (keptScores.all { it == null } && wins.rowScores == entryScores) return null
        val slots = rankCombined(wins.rowScores, keptScores, order)
        val mine = slots.single { !it.ghost && it.index == own }
        return ResultRank.WithConnections(position = checkNotNull(mine.place), count = slots.rankedCount())
    }

    private fun LeaderboardEntry.score() = BestScore(timeMs, hints)
}
