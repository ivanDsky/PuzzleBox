package com.ivandsky.puzzlebox.domain

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.ivandsky.puzzlebox.data.calendar.GameCalendar
import com.ivandsky.puzzlebox.data.identity.Identity
import com.ivandsky.puzzlebox.data.identity.IdentityService
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardEntry
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardRef
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardRepository
import com.ivandsky.puzzlebox.data.linkedin.LinkState
import com.ivandsky.puzzlebox.data.linkedin.LinkedInDayData
import com.ivandsky.puzzlebox.data.linkedin.LinkedInGhost
import com.ivandsky.puzzlebox.data.linkedin.LinkedInOwnState
import com.ivandsky.puzzlebox.data.match.LegRef
import com.ivandsky.puzzlebox.data.match.MatchDraft
import com.ivandsky.puzzlebox.data.match.MatchLeg
import com.ivandsky.puzzlebox.data.match.Player
import com.ivandsky.puzzlebox.domain.di.domainModule
import com.ivandsky.puzzlebox.domain.linkedin.ObserveLinkedInDay
import com.ivandsky.puzzlebox.domain.ranks.ObserveFriendDay
import com.ivandsky.puzzlebox.domain.ranks.ObserveFriendUids
import com.ivandsky.puzzlebox.game.CompletionRecord
import com.ivandsky.puzzlebox.game.GameRegistry
import com.ivandsky.puzzlebox.game.RecordStats
import com.ivandsky.puzzlebox.model.GameId
import com.ivandsky.puzzlebox.model.PuzzleKey
import com.ivandsky.puzzlebox.model.ShareCode
import com.ivandsky.puzzlebox.testing.calendar.FakeGameCalendar
import com.ivandsky.puzzlebox.testing.game.TestGames
import com.ivandsky.puzzlebox.testing.linkedin.FakeLinkedInDays
import com.ivandsky.puzzlebox.testing.repository.FakeCompletionRepository
import com.ivandsky.puzzlebox.testing.repository.FakeIdentityService
import com.ivandsky.puzzlebox.testing.repository.FakeLeaderboardRepository
import com.ivandsky.puzzlebox.testing.repository.FakeMatchRepository
import com.ivandsky.puzzlebox.testing.repository.FakeUserPreferencesRepository
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/**
 * F20: the rank shown outside the hub follows the player's Friends/Global setting. The app decides the flags, so here
 * its answer is given: no reader at all is a rank without the setting, and LinkedIn off a reader with no connections source.
 */
class ObserveResultRankFriendsTest {

    private val tango = GameId("tango")
    private val day = LocalDate.of(2026, 11, 7)
    private val me = Identity("me", "Me", null)
    private val registry = TestGames.registry(listOf(tango))
    private val identity = FakeIdentityService(initial = me)
    private val matches = FakeMatchRepository().apply { signedInUid = me.uid }
    private val days = FakeLinkedInDays()
    private val preferences = FakeUserPreferencesRepository(ranksFriendsDefault = true)

    private fun entry(uid: String, seconds: Int) = LeaderboardEntry(uid, uid, "tango/2026-11-07/12", seconds * 1_000L, 0, 1_700_000_000_000)

    // Me third of four on the whole board; only b is a friend.
    private val repo = FakeLeaderboardRepository(
        mapOf(LeaderboardRef("tango", day) to listOf(entry("a", 30), entry("b", 40), entry("me", 50), entry("c", 60))),
    )

    private fun setting(vararg records: CompletionRecord) =
        ObserveFriendDay(preferences, ObserveFriendUids(matches, identity), ObserveLinkedInDay(days, registry), FakeCompletionRepository(records.toList()))

    /** The rank as [domainModule] builds it, given the app's answer [friendDay]. */
    private fun rank(friendDay: ObserveFriendDay?, board: LeaderboardRepository = repo) = koinApplication {
        modules(
            domainModule,
            module {
                single<IdentityService> { identity }
                single<LeaderboardRepository> { board }
                single<GameRegistry> { registry }
                single<GameCalendar> { FakeGameCalendar(day) }
                single { ObserveFriendDay.Binding(friendDay) }
            },
        )
    }.koin.get<ObserveResultRank>()(tango, day)

    private suspend fun befriend(uid: String) {
        val code = checkNotNull(ShareCode.parse("AAAAA2"))
        matches.create(MatchDraft(code, 24, Player(me.uid, "Me", null), null, listOf(MatchLeg(LegRef.Daily(tango, day, 12), null)), true, null))
        matches.signedInUid = uid
        matches.claim(code, Player(uid, uid, null))
        matches.signedInUid = me.uid
    }

    /** A connected day whose connections board was read: one connection at [seconds] and one with a hidden time. */
    private fun connection(seconds: Int) = days.emit(
        tango,
        day,
        LinkedInDayData(
            link = LinkState.Connected("me"),
            delta = 0,
            boardInWindow = true,
            inFlight = false,
            lastSync = null,
            own = LinkedInOwnState.Unknown,
            ghosts = listOf(
                LinkedInGhost("member-1", "Member 1", seconds * 1_000L, hintFree = true, flawless = false),
                LinkedInGhost("member-2", "Member 2", null, hintFree = true, flawless = false),
            ),
            boardFetchedAtMs = 1L,
            owner = null,
        ),
    )

    private suspend fun ReceiveTurbine<ResultRank>.lastRanked(): ResultRank.Ranked {
        var item = awaitItem()
        while (item !is ResultRank.Ranked) item = awaitItem()
        return item
    }

    @Test
    fun `Friends ranks the player among friends and the connections with a time`() = runTest {
        befriend("b")
        connection(seconds = 20)
        rank(setting()).test {
            // The connection, then b, then me: a and c are no friends and the hidden time takes no place.
            assertEquals(ResultRank.Ranked(position = 3, count = 3, topPercent = 100, amongFriends = true), lastRanked())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `Friends shares the place of a connection in the player's whole second`() = runTest {
        befriend("b")
        connection(seconds = 83)
        val board = FakeLeaderboardRepository(
            mapOf(LeaderboardRef("tango", day) to listOf(entry("b", 40), LeaderboardEntry("me", "me", "tango/2026-11-07/12", 83_450L, 0, 1_700_000_000_000))),
        )
        rank(setting(), board).test {
            assertEquals(ResultRank.Ranked(position = 2, count = 3, topPercent = 67, amongFriends = true), lastRanked())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `Global ranks on the whole board and a switch to Friends re-ranks`() = runTest {
        befriend("b")
        preferences.setRanksFriendsDefault(false)
        rank(setting()).test {
            assertEquals(ResultRank.Ranked(position = 3, count = 4, topPercent = 75), lastRanked())
            preferences.setRanksFriendsDefault(true)
            assertEquals(ResultRank.Ranked(position = 2, count = 2, topPercent = 100, amongFriends = true), lastRanked())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `with no reader the rank stays the whole board's whatever the setting`() = runTest {
        befriend("b")
        rank(friendDay = null).test {
            assertEquals(ResultRank.Loading, awaitItem())
            assertEquals(ResultRank.Ranked(position = 3, count = 4, topPercent = 75), awaitItem())
            expectNoEvents()
        }
    }

    @Test
    fun `Friends ranks a player past the board's page by their own solve, among their friends`() = runTest {
        // 99 strangers and the friend b fill the page of a board with more places; the player's solve is past it.
        val page = (1..99).map { entry("s$it", it) } + entry("b", 100)
        befriend("b")
        val solve = CompletionRecord(
            TestGames.Ref(tango, PuzzleKey.Daily(day, 12)), 120_000, hints = 0, stats = RecordStats(1, "{}"),
            firstCompletedAt = Instant.parse("2026-11-07T08:00:00Z"), isRecord = true,
        )
        rank(setting(solve), FakeLeaderboardRepository(mapOf(LeaderboardRef("tango", day) to page))).test {
            assertEquals(ResultRank.Ranked(position = 2, count = 2, topPercent = 100, amongFriends = true), lastRanked())
            cancelAndIgnoreRemainingEvents()
        }
    }
}
