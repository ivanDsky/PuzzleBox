package com.ivandsky.puzzlebox.play

import com.ivandsky.puzzlebox.common.dispatcher.DispatcherProvider
import com.ivandsky.puzzlebox.data.identity.Identity
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardEntry
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardRef
import com.ivandsky.puzzlebox.data.match.LegRef
import com.ivandsky.puzzlebox.data.match.MatchDraft
import com.ivandsky.puzzlebox.data.match.MatchLeg
import com.ivandsky.puzzlebox.data.match.Player
import com.ivandsky.puzzlebox.data.repository.DailyEntry
import com.ivandsky.puzzlebox.data.visibility.VisibilityTier
import com.ivandsky.puzzlebox.domain.ComputeStreak
import com.ivandsky.puzzlebox.domain.GetNextRollover
import com.ivandsky.puzzlebox.domain.GetPuzzleDay
import com.ivandsky.puzzlebox.domain.LoadSharedPuzzle
import com.ivandsky.puzzlebox.domain.ObserveGameHistory
import com.ivandsky.puzzlebox.domain.ObserveLeaderboard
import com.ivandsky.puzzlebox.domain.ObserveResultRank
import com.ivandsky.puzzlebox.domain.ObserveTodaySet
import com.ivandsky.puzzlebox.domain.SyncTodayPuzzles
import com.ivandsky.puzzlebox.domain.ranks.ObserveFriendUids
import com.ivandsky.puzzlebox.game.CompletionRecord
import com.ivandsky.puzzlebox.game.RecordStats
import com.ivandsky.puzzlebox.game.editor.Budget
import com.ivandsky.puzzlebox.gameui.GamePlayRegistry
import com.ivandsky.puzzlebox.model.GameId
import com.ivandsky.puzzlebox.model.PuzzleKey
import com.ivandsky.puzzlebox.model.ShareCode
import com.ivandsky.puzzlebox.play.api.GameKey
import com.ivandsky.puzzlebox.play.api.ResultKey
import com.ivandsky.puzzlebox.play.domain.FinishLeg
import com.ivandsky.puzzlebox.play.domain.ListCommunityPuzzles
import com.ivandsky.puzzlebox.play.domain.LoadPastDay
import com.ivandsky.puzzlebox.play.domain.ObserveFriendPuzzles
import com.ivandsky.puzzlebox.play.domain.ObserveResultInsights
import com.ivandsky.puzzlebox.play.domain.nextthing.ObserveResultNextThing
import com.ivandsky.puzzlebox.play.friend.signedOutBoard
import com.ivandsky.puzzlebox.resultui.ResultPicker
import com.ivandsky.puzzlebox.resultui.ResultPickerCell
import com.ivandsky.puzzlebox.resultui.ResultPickerStatus
import com.ivandsky.puzzlebox.resultui.ResultPrimaryAction
import com.ivandsky.puzzlebox.testing.calendar.FakeGameCalendar
import com.ivandsky.puzzlebox.testing.game.TestGames
import com.ivandsky.puzzlebox.testing.repository.FakeCompletionRepository
import com.ivandsky.puzzlebox.testing.repository.FakeDailyRepository
import com.ivandsky.puzzlebox.testing.repository.FakeHiddenPuzzles
import com.ivandsky.puzzlebox.testing.repository.FakeIdentityService
import com.ivandsky.puzzlebox.testing.repository.FakeLeaderboardRepository
import com.ivandsky.puzzlebox.testing.repository.FakeMatchRepository
import com.ivandsky.puzzlebox.testing.repository.FakeMatchResultOutbox
import com.ivandsky.puzzlebox.testing.repository.FakeReceivedPuzzleRepository
import com.ivandsky.puzzlebox.testing.repository.FakeSavedPlayRepository
import com.ivandsky.puzzlebox.testing.repository.FakeSelfMatchRepository
import com.ivandsky.puzzlebox.testing.repository.FakeSharedPuzzleRepository
import com.ivandsky.puzzlebox.testing.repository.FakeVisibilityRepository
import com.ivandsky.puzzlebox.testing.rule.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ResultViewModelPickerTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val alpha = TestGames.alpha
    private val beta = TestGames.beta
    private val gamma = GameId("gamma")
    private val day = LocalDate.parse("2026-10-31")
    private val key = ResultKey(alpha.value, day.toString(), FakeController.TIME_MS, 0)
    private val fakes = FakeGames(listOf(alpha, beta, gamma))
    private val daily = FakeDailyRepository().apply {
        listOf(alpha, beta, gamma).forEach { setToday(it, TestGames.puzzle(it)) }
        setHistory(alpha, listOf(DailyEntry(alpha, day, 7, "alpha/v1", 0L)))
    }
    private val completions = FakeCompletionRepository()
    private val leaderboard = FakeLeaderboardRepository()
    private val dispatcher = main.testDispatcher
    private val calendar = FakeGameCalendar(day)
    private val saved = FakeSavedPlayRepository()
    private val lane = WriteLane()
    private val clock = Clock.fixed(day.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    private val screen = CoroutineScope(dispatcher + Job())
    private val matches = FakeMatchRepository().apply { signedInUid = ME.uid }
    private val visibility = FakeVisibilityRepository()
    private val todaySet = ObserveTodaySet(fakes.games, saved, completions, calendar, daily, SyncTodayPuzzles(fakes.games, daily, calendar))

    @After
    fun leaveScreen() {
        screen.cancel()
    }

    private fun store(ui: GamePlayRegistry = fakes.registry) = PlaySessionStore(
        games = fakes.games,
        ui = ui,
        opening = SlotOpening(
            daily, LoadPastDay(daily, fakes.games), saved, calendar, fakes.games, lane, FakeReceivedPuzzleRepository(),
            FakeMatchRepository(),
            LoadSharedPuzzle(fakes.games, FakeSharedPuzzleRepository(), FakeReceivedPuzzleRepository(), { Budget.Unlimited }, { Instant.EPOCH }),
            testDispatchers(dispatcher),
        ),
        writers = { SlotWriter(it, saved, lane, CoroutineScope(dispatcher)) },
        completions = completions,
        finishLeg = FinishLeg(FakeMatchResultOutbox(), FakeSelfMatchRepository(), FakeIdentityService()) { Instant.EPOCH },
        calendar = calendar,
        dispatchers = object : DispatcherProvider {
            override val main = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        },
    )

    private fun nextThing(): ObserveResultNextThing {
        val identity = FakeIdentityService(initial = ME)
        return ObserveResultNextThing(
            registry = fakes.games,
            identity = identity,
            history = ObserveGameHistory(fakes.games, daily, completions),
            todaySet = todaySet,
            friendPuzzles = ObserveFriendPuzzles(FakeReceivedPuzzleRepository(), saved, completions, fakes.games, FakeHiddenPuzzles()),
            friendUids = ObserveFriendUids(matches, identity),
            leaderboard = leaderboard,
            visibility = visibility,
            computeStreak = ComputeStreak(GetPuzzleDay(fakes.games, clock)),
            puzzleDay = GetPuzzleDay(fakes.games, clock),
            nextRollover = GetNextRollover(fakes.games, clock),
            communityPuzzles = ListCommunityPuzzles(FakeSharedPuzzleRepository(), FakeHiddenPuzzles(), identity) { 0L },
            failures = { _, _, cause -> throw cause },
        )
    }

    private fun vm(key: ResultKey = this.key, store: PlaySessionStore = store(), ui: GamePlayRegistry = fakes.registry): ResultViewModel {
        val games = fakes.games
        val history = ObserveGameHistory(games, daily, completions)
        val observeBoard = ObserveLeaderboard(FakeIdentityService(initial = null), leaderboard, games, calendar)
        return ResultViewModel(
            key = key,
            store = store,
            todaySet = todaySet,
            calendar = calendar,
            history = history,
            rollover = GetNextRollover(games, clock),
            ui = ui,
            games = games,
            insights = ObserveResultInsights(games, history, ComputeStreak(GetPuzzleDay(games, clock)), GetPuzzleDay(games, clock)),
            rank = ObserveResultRank(observeBoard, games, friendDay = null),
            linkedIn = null,
            observePost = null,
            submitPost = null,
            board = signedOutBoard(),
            completions = completions,
            loadReplay = loadSolveReplay(games, daily, completions),
            nextThing = lazy { nextThing() },
            daily = daily,
        )
    }

    private fun ResultViewModel.observed() = apply {
        screen.launch { picker.collect {} }
        dispatcher.scheduler.runCurrent()
    }

    private fun solveLive(store: PlaySessionStore): ActivePlay {
        val play = store.open(GameKey(alpha.value, day.toString()))!!
        dispatcher.scheduler.runCurrent()
        fakes[alpha].latest.win()
        dispatcher.scheduler.runCurrent()
        return play
    }

    private fun solved(game: GameId, time: Long, date: LocalDate = day) =
        CompletionRecord(TestGames.Ref(game, PuzzleKey.Daily(date, 7)), time, 0, RecordStats(1, "{}"), isRecord = true)

    private fun todayResult(solvedElsewhere: Map<GameId, Long> = emptyMap()): ResultViewModel {
        completions.setRecords(solvedElsewhere.map { (game, time) -> solved(game, time) })
        val store = store()
        solveLive(store)
        return vm(store = store).observed()
    }

    private fun name(game: GameId) = fakes.games.displayName(game)

    @Test
    fun `mid-day the picker lists the unsolved game first and suggested, then the solved one with its time`() {
        val picker = todayResult(mapOf(beta to 70_000L)).picker.value

        assertEquals(
            ResultPicker(
                allDone = false,
                cells = listOf(
                    ResultPickerCell(gamma, name(gamma), ResultPickerStatus.NotStarted, suggested = true),
                    ResultPickerCell(beta, name(beta), ResultPickerStatus.Solved(70_000L), suggested = false),
                ),
            ),
            picker,
        )
    }

    @Test
    fun `after the first solve every other game is open and the next one is suggested`() {
        val picker = checkNotNull(todayResult().picker.value)

        assertFalse(picker.allDone)
        assertEquals(listOf(beta, gamma), picker.cells.map { it.gameId })
        assertEquals(listOf(true, false), picker.cells.map { it.suggested })
    }

    @Test
    fun `with one game left it alone is suggested`() {
        val picker = checkNotNull(todayResult(mapOf(gamma to 70_000L)).picker.value)

        assertEquals(listOf(beta, gamma), picker.cells.map { it.gameId })
        assertEquals(listOf(beta), picker.cells.filter { it.suggested }.map { it.gameId })
    }

    @Test
    fun `with every game solved the picker is all done and suggests nothing`() {
        val picker = checkNotNull(todayResult(mapOf(beta to 70_000L, gamma to 80_000L)).picker.value)

        assertTrue(picker.allDone)
        assertTrue(picker.cells.none { it.suggested })
        assertEquals(listOf(ResultPickerStatus.Solved(70_000L), ResultPickerStatus.Solved(80_000L)), picker.cells.map { it.status })
    }

    @Test
    fun `a Challenge main step comes with the picker as well`() {
        val yesterday = solved(alpha, FakeController.TIME_MS + 2_000, day.minusDays(1))
        completions.setRecords(listOf(yesterday, solved(beta, FakeController.TIME_MS), solved(gamma, FakeController.TIME_MS)))
        val code = checkNotNull(ShareCode.parse("AAAAA2"))
        runBlocking {
            matches.create(MatchDraft(code, 24, Player(ME.uid, "me", null), null, listOf(MatchLeg(LegRef.Daily(alpha, day, 7), null)), true, null))
            matches.signedInUid = "ann"
            matches.claim(code, Player("ann", "ann", null))
            matches.signedInUid = ME.uid
        }
        leaderboard.setEntries(LeaderboardRef(alpha.value, day), listOf(LeaderboardEntry("ann", "ann", "alpha/$day/7", 30_000L, 0, 1_700_000_000_000)))
        visibility.putTier("ann", VisibilityTier.Duel)
        val store = store()
        solveLive(store)

        val vm = vm(store = store).observed()
        screen.launch { vm.primary.collect {} }
        dispatcher.scheduler.runCurrent()

        assertEquals(ResultPrimaryAction.ChallengeFriend("ann", "ann"), vm.primary.value)
        assertTrue(checkNotNull(vm.picker.value).allDone)
    }

    @Test
    fun `an unplayable game is absent from the picker`() {
        val store = store(GamePlayRegistry(listOf(fakes[alpha], fakes[beta])))
        solveLive(store)

        val picker = checkNotNull(vm(store = store).observed().picker.value)

        assertEquals(listOf(beta), picker.cells.map { it.gameId })
    }

    @Test
    fun `a practice puzzle has no picker`() {
        daily.setHistory(alpha, listOf(DailyEntry(alpha, day, null, "alpha/v1", 0L)))

        assertNull(todayResult().picker.value)
    }

    @Test
    fun `a past day's result has no picker`() {
        val yesterday = day.minusDays(1)
        daily.setHistory(alpha, listOf(DailyEntry(alpha, day, 7, "alpha/v1", 0L), DailyEntry(alpha, yesterday, 7, "alpha/v1", 0L)))

        assertNull(vm(key.copy(day = yesterday.toString())).observed().picker.value)
    }

    @Test
    fun `the picker waits for the next thing`() {
        val write = CompletableDeferred<Unit>().also { completions.writeGate = it }
        val store = store()
        solveLive(store)
        val vm = vm(store = store).observed()
        assertNull(vm.picker.value)

        write.complete(Unit)
        dispatcher.scheduler.runCurrent()

        assertNotNull(vm.picker.value)
    }

    private companion object {
        val ME = Identity("me", "Me", null)
    }
}
