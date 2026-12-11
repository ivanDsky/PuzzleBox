package com.ivandsky.puzzlebox.history.ranks

import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardEntry
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardRef
import com.ivandsky.puzzlebox.data.linkedin.LinkState
import com.ivandsky.puzzlebox.data.linkedin.LinkedInDayData
import com.ivandsky.puzzlebox.data.linkedin.LinkedInGhost
import com.ivandsky.puzzlebox.data.linkedin.LinkedInOwnState
import com.ivandsky.puzzlebox.history.HistoryTestSupport.ZIP
import com.ivandsky.puzzlebox.history.domain.ranks.RankScope
import com.ivandsky.puzzlebox.resultui.board.DailyBoardLine
import com.ivandsky.puzzlebox.resultui.board.DailyBoardState
import com.ivandsky.puzzlebox.testing.repository.FakeLeaderboardRepository
import com.ivandsky.puzzlebox.testing.rule.MainDispatcherRule
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** A Ranks hub that is already open when the board a post made lands in the phone's saved days. */
class RanksViewModelBoardAfterPostTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.of(2026, 11, 13)

    private fun entry(uid: String, name: String, timeMs: Long) = LeaderboardEntry(uid, name, "zip/$today/1", timeMs, 0, 1_700_000_000_000)

    private fun day(ghosts: List<LinkedInGhost>, readAtMs: Long?, pending: Boolean = false) = LinkedInDayData(
        link = LinkState.Connected("member-1"), delta = 0, boardInWindow = true, inFlight = false, lastSync = null,
        own = LinkedInOwnState.Unknown, ghosts = ghosts, boardFetchedAtMs = readAtMs, owner = null, boardPending = pending,
    )

    private suspend fun hub() = RanksTestHub(
        FakeLeaderboardRepository(mapOf(LeaderboardRef("zip", today) to listOf(entry("maya", "Maya", 62_000), entry("u1", "Ann", 75_000)))),
    ).apply { befriend("maya") }

    private fun lines(state: RanksUiState) = (state.board.state as? DailyBoardState.Ranked)?.lines.orEmpty().map {
        if (it is DailyBoardLine.Real) it.row.name to it.place else (it as DailyBoardLine.Ghost).let { g -> g.row.name to g.place }
    }

    private suspend fun RanksViewModel.friendsDay(): RanksUiState {
        select { it.pickBoard(RanksBoard.Game(ZIP)).setScope(RankScope.Friends) }
        return uiState.first { it.scope == RankScope.Friends && it.board.state is DailyBoardState.Ranked && it.board.title.contains("Zip") }
    }

    @Test
    fun `a board that lands while Friends is open shows its connections`() = runTest {
        val h = hub()
        h.linkedInDays.emit(ZIP, today, day(emptyList(), readAtMs = null))
        val viewModel = h.viewModel(linkedIn = true)
        assertEquals(emptyList<Pair<String, Int?>>(), lines(viewModel.friendsDay()))

        h.linkedInDays.emit(ZIP, today, day(listOf(LinkedInGhost("ref-Cal", "Cal", 70_000, hintFree = true, flawless = false)), readAtMs = 1L))

        val shown = viewModel.uiState.first { lines(it).any { (name, _) -> name == "Cal" } }
        assertEquals(listOf("Maya" to 1, "Cal" to 2, "Ann" to 3), lines(shown))
    }

    @Test
    fun `a time that LinkedIn reveals while Friends is open places its connection`() = runTest {
        val h = hub()
        h.linkedInDays.emit(ZIP, today, day(listOf(LinkedInGhost("ref-Cal", "Cal", null, hintFree = false, flawless = false)), readAtMs = 1L))
        val viewModel = h.viewModel(linkedIn = true)
        viewModel.friendsDay()

        h.linkedInDays.emit(ZIP, today, day(listOf(LinkedInGhost("ref-Cal", "Cal", 70_000, hintFree = true, flawless = false)), readAtMs = 2L))

        val shown = viewModel.uiState.first { lines(it).any { (name, place) -> name == "Cal" && place == 2 } }
        assertEquals(listOf("Maya" to 1, "Cal" to 2, "Ann" to 3), lines(shown))
    }

    @Test
    fun `Friends shows loading from the post until the board arrives`() = runTest {
        val h = hub()
        h.linkedInDays.emit(ZIP, today, day(emptyList(), readAtMs = 1L, pending = true))
        val viewModel = h.viewModel(linkedIn = true)
        viewModel.friendsDay()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.refreshing.collect { } }
        runCurrent()
        assertEquals(true, viewModel.refreshing.value)

        h.linkedInDays.emit(ZIP, today, day(listOf(LinkedInGhost("ref-Cal", "Cal", 70_000, hintFree = true, flawless = false)), readAtMs = 2L))
        runCurrent()

        assertEquals(false, viewModel.refreshing.value)
    }

    @Test
    fun `loading clears when the reads for the board run out`() = runTest {
        val h = hub()
        h.linkedInDays.emit(ZIP, today, day(emptyList(), readAtMs = 1L, pending = true))
        val viewModel = h.viewModel(linkedIn = true)
        viewModel.friendsDay()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.refreshing.collect { } }
        runCurrent()
        assertEquals(true, viewModel.refreshing.value)

        h.linkedInDays.emit(ZIP, today, day(emptyList(), readAtMs = 1L, pending = false))
        runCurrent()

        assertEquals(false, viewModel.refreshing.value)
    }

    @Test
    fun `a pending board shows no loading outside the Friends day board of its game`() = runTest {
        val h = hub()
        h.linkedInDays.emit(ZIP, today, day(emptyList(), readAtMs = 1L, pending = true))
        val viewModel = h.viewModel(linkedIn = true)
        viewModel.select { it.pickBoard(RanksBoard.Overall).setScope(RankScope.Friends) }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.refreshing.collect { } }
        runCurrent()

        assertEquals(false, viewModel.refreshing.value)
        viewModel.select { it.pickBoard(RanksBoard.Game(ZIP)).setScope(RankScope.Global) }
        runCurrent()
        assertEquals(false, viewModel.refreshing.value)
    }
}
