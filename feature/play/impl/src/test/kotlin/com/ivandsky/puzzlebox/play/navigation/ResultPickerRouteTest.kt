package com.ivandsky.puzzlebox.play.navigation

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.ivandsky.puzzlebox.common.di.commonModule
import com.ivandsky.puzzlebox.common.flags.ReleaseFlags
import com.ivandsky.puzzlebox.data.calendar.GameCalendar
import com.ivandsky.puzzlebox.data.cloud.CloudSync
import com.ivandsky.puzzlebox.data.identity.IdentityService
import com.ivandsky.puzzlebox.data.leaderboard.LeaderboardRepository
import com.ivandsky.puzzlebox.data.leaderboard.SubmitStatusTracker
import com.ivandsky.puzzlebox.data.match.MatchRepository
import com.ivandsky.puzzlebox.data.repository.CompletionRepository
import com.ivandsky.puzzlebox.data.repository.CustomBoardRepository
import com.ivandsky.puzzlebox.data.repository.DailyEntry
import com.ivandsky.puzzlebox.data.repository.DailyRepository
import com.ivandsky.puzzlebox.data.repository.ReceivedPuzzleRepository
import com.ivandsky.puzzlebox.data.repository.SavedPlayRepository
import com.ivandsky.puzzlebox.data.repository.SharedPuzzleRepository
import com.ivandsky.puzzlebox.data.repository.UserPreferencesRepository
import com.ivandsky.puzzlebox.data.visibility.HiddenPuzzles
import com.ivandsky.puzzlebox.data.visibility.VisibilityRepository
import com.ivandsky.puzzlebox.designsystem.AccentSlot
import com.ivandsky.puzzlebox.designsystem.GameGlyphs
import com.ivandsky.puzzlebox.designsystem.PuzzleBoxTheme
import com.ivandsky.puzzlebox.designsystem.colors
import com.ivandsky.puzzlebox.domain.ComputeStreak
import com.ivandsky.puzzlebox.domain.GetNextRollover
import com.ivandsky.puzzlebox.domain.GetPuzzleDay
import com.ivandsky.puzzlebox.domain.ObserveGameHistory
import com.ivandsky.puzzlebox.domain.ObserveGameStats
import com.ivandsky.puzzlebox.domain.ObserveLeaderboard
import com.ivandsky.puzzlebox.domain.ObserveResultRank
import com.ivandsky.puzzlebox.domain.ObserveTodaySet
import com.ivandsky.puzzlebox.domain.SyncTodayPuzzles
import com.ivandsky.puzzlebox.domain.ranks.ObserveFriendUids
import com.ivandsky.puzzlebox.game.CompletionRecord
import com.ivandsky.puzzlebox.game.GameRegistry
import com.ivandsky.puzzlebox.game.RecordStats
import com.ivandsky.puzzlebox.game.today
import com.ivandsky.puzzlebox.gameui.GameBrand
import com.ivandsky.puzzlebox.gameui.GamePlayRegistry
import com.ivandsky.puzzlebox.gameui.PlayLayout
import com.ivandsky.puzzlebox.model.GameId
import com.ivandsky.puzzlebox.model.PuzzleKey
import com.ivandsky.puzzlebox.navigation.NavigationState
import com.ivandsky.puzzlebox.navigation.Navigator
import com.ivandsky.puzzlebox.play.FakeController
import com.ivandsky.puzzlebox.play.FakeGames
import com.ivandsky.puzzlebox.play.PlaySessionStore
import com.ivandsky.puzzlebox.play.api.GameKey
import com.ivandsky.puzzlebox.play.api.ResultKey
import com.ivandsky.puzzlebox.play.di.playModule
import com.ivandsky.puzzlebox.play.domain.FinishLeg
import com.ivandsky.puzzlebox.play.domain.ListCommunityPuzzles
import com.ivandsky.puzzlebox.play.domain.ObserveResultInsights
import com.ivandsky.puzzlebox.play.domain.nextthing.ObserveResultNextThing
import com.ivandsky.puzzlebox.play.friend.dismissedGoogleSignIn
import com.ivandsky.puzzlebox.play.hubOffFriendDay
import com.ivandsky.puzzlebox.play.loadSolveReplay
import com.ivandsky.puzzlebox.testing.calendar.FakeGameCalendar
import com.ivandsky.puzzlebox.testing.cloud.FakeCloudSync
import com.ivandsky.puzzlebox.testing.flags.FakeReleaseFlags
import com.ivandsky.puzzlebox.testing.game.TestGames
import com.ivandsky.puzzlebox.testing.repository.FakeCompletionRepository
import com.ivandsky.puzzlebox.testing.repository.FakeCustomBoardRepository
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
import com.ivandsky.puzzlebox.testing.repository.FakeUserPreferencesRepository
import com.ivandsky.puzzlebox.testing.repository.FakeVisibilityRepository
import java.time.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "mdpi")
class ResultPickerRouteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val alpha = TestGames.alpha
    private val beta = TestGames.beta
    private val gamma = GameId("gamma")
    private val day = TestGames.definition(alpha).cadence.today()
    private val fakes = FakeGames(listOf(alpha, beta, gamma))
    private val daily = FakeDailyRepository().apply {
        listOf(alpha, beta, gamma).forEach { game ->
            setToday(game, TestGames.puzzle(game))
            setHistory(game, listOf(DailyEntry(game, day, 7, "${game.value}/v1", 0L)))
        }
    }
    private val betaTime = 70_000L
    private val completions = FakeCompletionRepository().apply {
        setRecords(listOf(CompletionRecord(TestGames.Ref(beta, PuzzleKey.Daily(day, 7)), betaTime, 0, RecordStats(1, "{}"), isRecord = true)))
    }
    private val result = ResultKey(alpha.value, day.toString(), FakeController.TIME_MS, 0)
    private var navigator = navigatorOn(result)
    private var koin: KoinApplication? = null

    @After
    fun tearDown() {
        stopKoin() // close() alone leaves the JVM-global context registered for later tests
    }

    private val slots = mapOf(alpha to AccentSlot.Orange, beta to AccentSlot.Violet, gamma to AccentSlot.Teal)
    private val accents = mutableMapOf<GameId, Color>()

    private fun navigatorOn(key: ResultKey) = Navigator(NavigationState(RootKey, listOf(listOf(RootKey, key))))

    private fun showResult(key: ResultKey = result) {
        stopKoin() // tests share the JVM-global Koin context
        navigator = navigatorOn(key)
        koin = startGraph(FakeReleaseFlags())
        val store = koin!!.koin.get<PlaySessionStore>()
        composeRule.runOnIdle { store.open(GameKey(alpha.value, day.toString())) }
        composeRule.waitForIdle()
        composeRule.runOnIdle { fakes[alpha].latest.win() }
        composeRule.waitForIdle()
        composeRule.setContent {
            PuzzleBoxTheme(darkTheme = false) {
                slots.forEach { (id, slot) -> accents[id] = slot.colors().accent }
                NavDisplay(
                    backStack = navigator.state.currentStack,
                    onBack = { navigator.pop() },
                    entryProvider = entryProvider {
                        entry<RootKey> { Text("root", Modifier.testTag("root")) }
                        playEntry(navigator, PlayLayout.SinglePane, onOpenRanks = { _, _ -> }, onMakeOne = {})
                        resultEntry(navigator, onOpenRanks = { _, _ -> })
                    },
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun tapCell(game: GameId) {
        val tag = "result.picker.cell.${game.value}"
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `tapping an unsolved cell replaces the result with that game`() {
        showResult()

        tapCell(gamma)

        assertEquals(listOf(RootKey, GameKey(gamma.value)), navigator.state.currentStack)
        composeRule.onNodeWithTag("fake.board").assertExists()
    }

    @Test
    fun `each picker cell wears its own game's brand colour`() {
        slots.forEach { (id, slot) -> fakes[id].brand = GameBrand(slot, GameGlyphs.Tango) }
        showResult()
        val others = listOf(beta, gamma)
        others.forEach { id ->
            val tag = "result.picker.cell.${id.value}"
            composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        }

        others.forEach { id ->
            val pixels = composeRule.onNodeWithTag("result.picker.cell.${id.value}").performScrollTo().captureToImage().toPixelMap()
            assertEquals(id.value, accents.getValue(id).toArgb(), pixels[DISC_EDGE_X, pixels.height / 2].toArgb())
        }
    }

    @Test
    fun `tapping a solved cell replaces the result with that game's own result`() {
        showResult()

        tapCell(beta)

        assertEquals(listOf(RootKey, ResultKey(beta.value, day.toString(), betaTime, 0)), navigator.state.currentStack)
    }

    @Test
    fun `back from a picked game returns to where the result was opened from`() {
        showResult()
        tapCell(gamma)

        composeRule.runOnIdle { (composeRule as AndroidComposeTestRule<*, *>).activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(listOf<NavKey>(RootKey), navigator.state.currentStack)
        composeRule.onNodeWithTag("root").assertExists()
    }

    @Test
    fun `today's counted result shows the picker and no Next button`() {
        showResult()

        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodesWithTag("result.picker").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("result.next").assertDoesNotExist()
    }

    @Test
    fun `a practice result keeps its Next button and shows no picker`() {
        daily.setHistory(alpha, listOf(DailyEntry(alpha, day, null, "${alpha.value}/v1", 0L)))

        showResult()

        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodesWithTag("result.next").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("result.picker").assertDoesNotExist()
    }

    @Test
    fun `a past day's result shows no picker`() {
        val past = day.minusDays(1)
        daily.setHistory(alpha, listOf(DailyEntry(alpha, day, 7, "${alpha.value}/v1", 0L), DailyEntry(alpha, past, 6, "${alpha.value}/v1", 0L)))

        showResult(ResultKey(alpha.value, past.toString(), FakeController.TIME_MS, 0))

        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodesWithTag("result.done").fetchSemanticsNodes().isNotEmpty() || composeRule.onAllNodesWithTag("result.next").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("result.picker").assertDoesNotExist()
    }

    private fun startGraph(flags: ReleaseFlags): KoinApplication = startKoin {
        modules(
            commonModule,
            module {
                single<GameRegistry> { fakes.games }
                single<GamePlayRegistry> { fakes.registry }
                single<DailyRepository> { daily }
                single<CompletionRepository> { completions }
                single<SavedPlayRepository> { FakeSavedPlayRepository() }
                single<ReceivedPuzzleRepository> { FakeReceivedPuzzleRepository() }
                single<SharedPuzzleRepository> { FakeSharedPuzzleRepository() }
                single<MatchRepository> { FakeMatchRepository() }
                single<GameCalendar> { FakeGameCalendar(day) }
                single { SyncTodayPuzzles(get(), get(), get()) }
                factory { ObserveTodaySet(get(), get(), get(), get(), get(), get()) }
                factory { ObserveGameHistory(get(), get(), get()) }
                factory { GetPuzzleDay(get()) }
                factory { ComputeStreak(get()) }
                factory { ObserveGameStats(get(), get(), get()) }
                factory { GetNextRollover(get()) }
                single<ReleaseFlags> { flags }
                factory { loadSolveReplay(get(), get(), get()) }
                single<IdentityService> { FakeIdentityService() }
                single<LeaderboardRepository> { FakeLeaderboardRepository() }
                single<HiddenPuzzles> { FakeHiddenPuzzles() }
                single<UserPreferencesRepository> { FakeUserPreferencesRepository() }
                single<VisibilityRepository> { FakeVisibilityRepository() }
                single { SubmitStatusTracker() }
                single { dismissedGoogleSignIn }
                single<CustomBoardRepository> { FakeCustomBoardRepository() }
                factory { ObserveLeaderboard(get(), get(), get(), get()) }
                factory { ObserveResultRank(get(), get(), friendDay = null) }
                factory { ObserveFriendUids(get(), get()) }
            },
            module { single<CloudSync> { FakeCloudSync() } },
            playModule,
            module {
                factory { FinishLeg(FakeMatchResultOutbox(), FakeSelfMatchRepository(), FakeIdentityService()) { Instant.EPOCH } }
                factory { ObserveResultInsights(get(), get(), get(), get()) }
                factory {
                    ObserveResultNextThing(
                        registry = get(), identity = get(), history = get(), todaySet = get(), friendPuzzles = get(),
                        friendUids = get(), leaderboard = get(), visibility = get(), computeStreak = get(),
                        puzzleDay = get(), nextRollover = get(), communityPuzzles = ListCommunityPuzzles(get(), get(), get()) { 0L },
                    )
                }
            },
            hubOffFriendDay,
        )
    }

    private data object RootKey : NavKey

    private companion object {
        const val DISC_EDGE_X = 13
    }
}
