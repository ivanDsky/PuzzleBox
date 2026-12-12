package com.ivandsky.puzzlebox.domain

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.ivandsky.puzzlebox.data.identity.Identity
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardEntry
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardRef
import com.ivandsky.puzzlebox.data.linkedin.LinkState
import com.ivandsky.puzzlebox.data.linkedin.LinkedInDayData
import com.ivandsky.puzzlebox.data.linkedin.LinkedInGhost
import com.ivandsky.puzzlebox.data.linkedin.LinkedInOwnState
import com.ivandsky.puzzlebox.domain.linkedin.ObserveLinkedInDay
import com.ivandsky.puzzlebox.domain.ranks.ObserveFriendDay
import com.ivandsky.puzzlebox.domain.ranks.ObserveFriendUids
import com.ivandsky.puzzlebox.model.GameId
import com.ivandsky.puzzlebox.testing.calendar.FakeGameCalendar
import com.ivandsky.puzzlebox.testing.game.TestGames
import com.ivandsky.puzzlebox.testing.linkedin.FakeLinkedInDays
import com.ivandsky.puzzlebox.testing.repository.FakeCompletionRepository
import com.ivandsky.puzzlebox.testing.repository.FakeIdentityService
import com.ivandsky.puzzlebox.testing.repository.FakeLeaderboardRepository
import com.ivandsky.puzzlebox.testing.repository.FakeMatchRepository
import com.ivandsky.puzzlebox.testing.repository.FakeUserPreferencesRepository
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** After the player's post the result rank follows the board re-read, and shows Loading while that read is pending. */
class ObserveResultRankBoardPendingTest {

    private val tango = GameId("tango")
    private val day = LocalDate.of(2026, 11, 7)
    private val board = LeaderboardRef("tango", day)
    private val me = Identity("me", "Me", null)
    private val registry = TestGames.registry(listOf(tango))
    private val days = FakeLinkedInDays()

    private fun entry(uid: String, seconds: Int) = LeaderboardEntry(uid, uid, "tango/2026-11-07/12", seconds * 1_000L, 0, 1_700_000_000_000)

    private val fourPlayers = FakeLeaderboardRepository(
        mapOf(board to listOf(entry("a", 30), entry("b", 40), entry("me", 50), entry("c", 60))),
    )

    private fun rank(identity: Identity? = me) = ObserveResultRank(
        ObserveLeaderboard(FakeIdentityService(initial = identity), fourPlayers, registry, FakeGameCalendar(day)),
        registry,
        friendDay = null,
    )(tango, day, connections = ObserveLinkedInDay(days, registry)(tango, day))

    private fun ghost(i: Int, seconds: Int) = LinkedInGhost("member-$i", "Member $i", seconds * 1_000L, hintFree = true, flawless = false)

    private fun day(pending: Boolean, vararg ghosts: LinkedInGhost) = day(days, pending, *ghosts)

    private fun day(into: FakeLinkedInDays, pending: Boolean, vararg ghosts: LinkedInGhost) = into.emit(
        tango,
        day,
        LinkedInDayData(
            link = LinkState.Connected("me"),
            delta = 0,
            boardInWindow = true,
            inFlight = false,
            lastSync = null,
            own = LinkedInOwnState.Unknown,
            ghosts = ghosts.toList(),
            boardFetchedAtMs = 1L,
            owner = null,
            boardPending = pending,
        ),
    )

    /** The first item from now on that satisfies [done]. */
    private suspend fun ReceiveTurbine<ResultRank>.nextMatching(done: (ResultRank) -> Boolean): ResultRank {
        var item = awaitItem()
        while (!done(item)) item = awaitItem()
        return item
    }

    @Test
    fun `a fresh board landing after a stale one updates the connections place`() = runTest {
        day(pending = true)
        rank().test {
            day(pending = false)
            assertEquals(ResultRank.Ranked(3, 4, 75), nextMatching { it is ResultRank.Ranked })
            day(pending = false, ghost(1, 20), ghost(2, 45))
            assertEquals(ResultRank.WithConnections(position = 5, count = 6), (nextMatching { (it as? ResultRank.Ranked)?.withConnections != null } as ResultRank.Ranked).withConnections)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `while the board read is pending the rank is Loading, not the old rank, and the fresh board clears it`() = runTest {
        day(pending = false, ghost(1, 20))
        rank().test {
            nextMatching { (it as? ResultRank.Ranked)?.withConnections == ResultRank.WithConnections(4, 5) }
            day(pending = true, ghost(1, 20))
            assertEquals(ResultRank.Loading, nextMatching { it !is ResultRank.Ranked })
            day(pending = false, ghost(1, 20), ghost(2, 45))
            val fresh = nextMatching { it is ResultRank.Ranked } as ResultRank.Ranked
            assertEquals(ResultRank.WithConnections(position = 5, count = 6), fresh.withConnections)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the pending flag clearing without a new board brings the rank back`() = runTest {
        day(pending = true)
        rank().test {
            assertEquals(ResultRank.Loading, nextMatching { it !is ResultRank.Hidden })
            day(pending = false)
            assertEquals(ResultRank.Ranked(3, 4, 75), nextMatching { it !is ResultRank.Loading })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `signed out stays signed out while a board read is pending`() = runTest {
        day(pending = true)
        rank(identity = null).test {
            assertEquals(ResultRank.SignedOut, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    // Friends scope: the connections the standing is ranked on come from the setting's own collection of the day, a
    // second one beside the view handed to the rank. Each has its own fake here, so a test emits them one at a time.
    private val settingDays = FakeLinkedInDays()

    private fun friendsRank(): kotlinx.coroutines.flow.Flow<ResultRank> {
        val identity = FakeIdentityService(initial = me)
        val matches = FakeMatchRepository().apply { signedInUid = me.uid }
        val setting = ObserveFriendDay(
            FakeUserPreferencesRepository(ranksFriendsDefault = true),
            ObserveFriendUids(matches, identity),
            ObserveLinkedInDay(settingDays, registry),
            FakeCompletionRepository(emptyList()),
        )
        return ObserveResultRank(
            ObserveLeaderboard(identity, fourPlayers, registry, FakeGameCalendar(day)),
            registry,
            friendDay = setting,
        )(tango, day, connections = ObserveLinkedInDay(days, registry)(tango, day))
    }

    private fun both(pending: Boolean, vararg ghosts: LinkedInGhost) {
        day(days, pending, *ghosts)
        day(settingDays, pending, *ghosts)
    }

    @Test
    fun `in Friends the rank is Loading while the board read is pending and takes the fresh standing when it lands`() = runTest {
        both(pending = false)
        friendsRank().test {
            assertEquals(ResultRank.Ranked(1, 1, 100, amongFriends = true), nextMatching { it is ResultRank.Ranked })
            both(pending = true)
            assertEquals(ResultRank.Loading, nextMatching { it !is ResultRank.Ranked })
            both(pending = false, ghost(1, 20))
            assertEquals(ResultRank.Ranked(2, 2, 100, amongFriends = true), nextMatching { it is ResultRank.Ranked })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `in Friends a pending flag that clears before the setting's own read has the fresh board never shows the old place`() = runTest {
        both(pending = true)
        friendsRank().test {
            assertEquals(ResultRank.Loading, nextMatching { it !is ResultRank.Hidden })
            // The view handed to the rank is fresh and settled; the setting's collection still holds the pending, old board.
            day(days, pending = false, ghost(1, 20))
            expectNoEvents()
            day(settingDays, pending = false, ghost(1, 20))
            assertEquals(ResultRank.Ranked(2, 2, 100, amongFriends = true), nextMatching { it !is ResultRank.Loading })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `in Friends a pending flag seen first on the caller's view loads the row before the setting's own read has it`() = runTest {
        both(pending = false)
        friendsRank().test {
            assertEquals(ResultRank.Ranked(1, 1, 100, amongFriends = true), nextMatching { it is ResultRank.Ranked })
            // Only the view handed to the rank has the pending flag; the setting's collection still holds the old, settled board.
            day(days, pending = true)
            assertEquals(ResultRank.Loading, awaitItem())
            both(pending = false, ghost(1, 20))
            val fresh = ResultRank.Ranked(2, 2, 100, amongFriends = true)
            assertEquals(fresh, nextMatching { it == fresh })
            cancelAndIgnoreRemainingEvents()
        }
    }
}
