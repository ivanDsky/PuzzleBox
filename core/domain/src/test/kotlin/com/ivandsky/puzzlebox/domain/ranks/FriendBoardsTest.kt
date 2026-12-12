package com.ivandsky.puzzlebox.domain.ranks

import com.ivandsky.puzzlebox.data.identity.Identity
import com.ivandsky.puzzlebox.data.leaderboard.BoardPage
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardEntry
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardRef
import com.ivandsky.puzzlebox.data.linkedin.LinkedInGhost
import com.ivandsky.puzzlebox.domain.linkedin.LinkedInBoardView
import com.ivandsky.puzzlebox.domain.linkedin.LinkedInDayStatus
import com.ivandsky.puzzlebox.domain.linkedin.LinkedInDayView
import com.ivandsky.puzzlebox.game.CompletionRecord
import com.ivandsky.puzzlebox.game.RankOrder
import com.ivandsky.puzzlebox.game.RecordStats
import com.ivandsky.puzzlebox.model.GameId
import com.ivandsky.puzzlebox.model.PuzzleKey
import com.ivandsky.puzzlebox.testing.game.TestGames
import com.ivandsky.puzzlebox.testing.repository.FakeCompletionRepository
import com.ivandsky.puzzlebox.testing.repository.FakeIdentityService
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** F18: Friends scope ranks the viewer and their friends among themselves, on every board and in Overall. */
class FriendBoardsTest {

    private val day = LocalDate.of(2026, 11, 13)
    private val order = RankOrder.TimeThenHints
    private val zip = LeaderboardRef("zip", day)
    private val tango = LeaderboardRef("tango", day)
    private val friends = setOf("ann", "bea", "cy")

    private fun entry(uid: String, board: LeaderboardRef, time: Long) =
        LeaderboardEntry(uid, uid.replaceFirstChar(Char::uppercase), "${board.gameId}/${board.day}/1", time, 0, 1L)

    private fun loaded(board: LeaderboardRef, vararg entries: LeaderboardEntry, count: Int = entries.size, final: Boolean = false) =
        BoardLoad.Loaded(board, order, BoardPage(entries.toList(), count), final)

    private fun ranked(boards: RankWindowBoards): List<RankedBoard> = (boards as RankWindowBoards.Boards).boards
        .filterIsInstance<BoardLoad.Loaded>()
        .map { rankBoard(it.board, it.page.entries, it.order, it.page.count) }

    private fun RankedBoard.places() = rows.map { Triple(it.entry.uid, it.rank, it.points) }

    private suspend fun overallOf(boards: RankWindowBoards): List<OverallStandings.Row> {
        val observe = ObserveOverall(FakeIdentityService(initial = Identity("ann", "Ann", null)), FakeCompletionRepository())
        return (observe(flowOf(boards)).drop(1).first() as OverallState.Complete).standings.rows
    }

    // Zip: strangers first and third. Tango: a stranger between the two friends who played.
    private val window = RankWindowBoards.Boards(
        listOf(
            loaded(zip, entry("sam", zip, 10), entry("bea", zip, 20), entry("tom", zip, 30), entry("ann", zip, 40), entry("cy", zip, 50)),
            loaded(tango, entry("ann", tango, 15), entry("sam", tango, 20), entry("cy", tango, 25)),
        ),
    )

    @Test
    fun `a friends board renumbers 1 to n, ties sharing a place, with N the friends who played`() {
        val board = RankWindowBoards.Boards(
            listOf(
                loaded(zip, entry("sam", zip, 10), entry("bea", zip, 20), entry("tom", zip, 30), entry("cy", zip, 20), entry("ann", zip, 40), count = 340),
            ),
        )

        val among = ranked(board.amongFriends(friends)).single()

        assertEquals(3, among.n)
        assertEquals(false, among.truncated)
        assertEquals(listOf("bea" to 1, "cy" to 1, "ann" to 3), among.rows.map { it.entry.uid to it.rank })
        assertEquals(listOf(100.0, 100.0, 100.0 / 3), among.rows.map { it.points })
    }

    @Test
    fun `Overall in Friends sums friend points over friend N, two games and three friends`() = runTest {
        val rows = overallOf(window.amongFriends(friends))

        // Zip among friends: Bea 1, Ann 2, Cy 3 of 3 → 100, 66.67, 33.33. Tango: Ann 1, Cy 2 of 2 → 100, 50.
        assertEquals(listOf("ann", "bea", "cy"), rows.map { it.uid })
        assertEquals(listOf(1, 2, 3), rows.map { it.place })
        assertEquals(listOf(2, 1, 2), rows.map { it.games })
        assertEquals(200.0 / 3 + 100.0, rows[0].total, TOLERANCE)
        assertEquals(100.0, rows[1].total, TOLERANCE)
        assertEquals(100.0 / 3 + 50.0, rows[2].total, TOLERANCE)
    }

    @Test
    fun `Global is the boards as read, places and points over everyone`() = runTest {
        assertEquals(
            listOf(Triple("sam", 1, 100.0), Triple("bea", 2, 80.0), Triple("tom", 3, 60.0), Triple("ann", 4, 40.0), Triple("cy", 5, 20.0)),
            ranked(window).first().places(),
        )
        val rows = overallOf(window)

        // Zip of 5: Sam 100, Bea 80, Tom 60, Ann 40, Cy 20. Tango of 3: Ann 100, Sam 66.67, Cy 33.33.
        assertEquals(listOf("sam" to 1, "ann" to 2, "bea" to 3, "tom" to 4, "cy" to 5), rows.map { it.uid to it.place })
        assertEquals(140.0, rows[1].total, TOLERANCE)
    }

    @Test
    fun `a board that is not loaded, and signed out, stay as they are`() {
        val boards = RankWindowBoards.Boards(
            listOf(BoardLoad.Loading(zip, order), BoardLoad.Unavailable(tango, order), loaded(zip, entry("sam", zip, 10), final = true)),
        )

        val among = (boards.amongFriends(friends) as RankWindowBoards.Boards).boards

        assertEquals(boards.boards.take(2), among.take(2))
        assertEquals(loaded(zip, final = true), among[2])
        assertEquals(RankWindowBoards.SignedOut, RankWindowBoards.SignedOut.amongFriends(friends))
    }

    @Test
    fun `an entry point reports the viewer's place on the hub's Friends day board`() = runTest {
        // Strangers first and third; a connection between Bea and the viewer, and one whose time is hidden.
        val entries = listOf(entry("sam", zip, 10_000), entry("bea", zip, 20_000), entry("tom", zip, 30_000), entry("ann", zip, 40_000), entry("cy", zip, 50_000))
        val connections = LinkedInDayView(
            LinkedInDayStatus.Idle,
            LinkedInBoardView.Shown(
                listOf(
                    LinkedInGhost("ref-dee", "Dee", 25_000, hintFree = true, flawless = false),
                    LinkedInGhost("ref-eve", "Eve", null, hintFree = true, flawless = false),
                ),
            ),
        )

        val ann = Identity("ann", "Ann", null)
        val hub = ranked(RankWindowBoards.Boards(listOf(loaded(zip, *entries.toTypedArray()))).amongFriends(friends, mapOf(zip to connections), ann)).single()
        val reported = FriendDay(zip, friends - "ann", connections).standing(entries, ann, order)

        assertEquals(listOf("bea" to 1, connectionUid("ref-dee") to 2, "ann" to 3, "cy" to 4), hub.rows.map { it.entry.uid to it.rank })
        assertEquals(FriendDay.Standing(place = 3, count = 4), reported)
        assertEquals(FriendDay.Standing(hub.rows.single { it.entry.uid == "ann" }.rank, hub.n), reported)
    }

    private val me = Identity("ann", "Ann", null)

    /** A full page of 99 strangers and [last], the board's other 300 places beyond it. */
    private fun fullPage(last: LeaderboardEntry) =
        RankWindowBoards.Boards(listOf(loaded(zip, *((1..BoardPage.PAGE_SIZE - 1).map { entry("s$it", zip, it * 10L) } + last).toTypedArray(), count = 400)))

    private fun solved(board: LeaderboardRef, time: Long, official: Boolean = true) = CompletionRecord(
        TestGames.Ref(GameId(board.gameId), PuzzleKey.Daily(board.day, 1)), time, hints = 0, stats = RecordStats(1, "{}"),
        firstCompletedAt = Instant.parse("2026-11-13T08:00:00Z"), isRecord = official,
    )

    private fun RankWindowBoards.Boards.ownBeyondPage(vararg records: CompletionRecord) =
        beyondPageEntries(boards.filterIsInstance<BoardLoad.Loaded>(), me, records.toList())

    @Test
    fun `a viewer who placed past the full page is on the friends board from their own solve, ranked among the friends`() {
        val page = fullPage(last = entry("bea", zip, 20_000))
        val own = page.ownBeyondPage(solved(zip, 30_000))

        val among = ranked(page.amongFriends(friends, viewer = me, viewerEntries = own)).single()

        assertEquals(setOf(zip), own.keys)
        assertEquals(listOf("bea" to 1, "ann" to 2), among.rows.map { it.entry.uid to it.rank })
        assertEquals(2, among.n)
        assertEquals(listOf(100.0, 50.0), among.rows.map { it.points })
    }

    @Test
    fun `no viewer entry is made for a board under the cap, one they are on, or a solve that is not official`() {
        val short = RankWindowBoards.Boards(listOf(loaded(zip, entry("bea", zip, 20), count = 90), loaded(tango, entry("ann", tango, 10))))

        assertEquals(emptyMap<LeaderboardRef, LeaderboardEntry>(), short.ownBeyondPage(solved(zip, 30_000), solved(tango, 30_000)))
        assertEquals(emptyMap<LeaderboardRef, LeaderboardEntry>(), fullPage(last = entry("ann", zip, 20_000)).ownBeyondPage(solved(zip, 30_000)))
        assertEquals(emptyMap<LeaderboardRef, LeaderboardEntry>(), fullPage(last = entry("bea", zip, 20_000)).ownBeyondPage(solved(zip, 30_000, official = false)))
    }

    @Test
    fun `an entry point reports the place the hub's Friends day board gives a viewer who placed past the full page`() = runTest {
        val page = fullPage(last = entry("bea", zip, 20_000))
        val own = page.ownBeyondPage(solved(zip, 30_000))
        val entries = (page.boards.single() as BoardLoad.Loaded).page.entries

        val hub = ranked(page.amongFriends(friends, viewer = me, viewerEntries = own)).single()
        val reported = FriendDay(zip, friends - "ann", null, listOf(solved(zip, 30_000))).standing(entries, me, order)
        val withoutSolve = FriendDay(zip, friends - "ann", null).standing(entries, me, order)

        assertEquals(FriendDay.Standing(hub.rows.single { it.entry.uid == "ann" }.rank, hub.n), reported)
        assertEquals(FriendDay.Standing(place = 2, count = 2), reported)
        // No solve of their own on the phone: the board has nothing of the viewer, as before.
        assertNull(withoutSolve)
    }

    private companion object {
        const val TOLERANCE = 1e-9
    }
}
