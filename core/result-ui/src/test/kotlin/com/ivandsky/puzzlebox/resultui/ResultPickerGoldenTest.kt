package com.ivandsky.puzzlebox.resultui

import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.ivandsky.puzzlebox.designsystem.AccentSlot
import com.ivandsky.puzzlebox.designsystem.GameGlyphs
import com.ivandsky.puzzlebox.designsystem.PuzzleBoxTheme
import com.ivandsky.puzzlebox.game.BestScore
import com.ivandsky.puzzlebox.gameui.GameBrand
import com.ivandsky.puzzlebox.gameui.RecordVerdict
import com.ivandsky.puzzlebox.model.GameId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ResultPickerGoldenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private data class Page(
        val name: String,
        val picker: ResultPicker,
        val done: Int,
        val total: Int = 5,
        val mainStep: ResultPrimaryAction? = null,
    )

    private val brands = mapOf(
        GameId("tango") to GameBrand(AccentSlot.Orange, GameGlyphs.Tango),
        GameId("queens") to GameBrand(AccentSlot.Violet, GameGlyphs.Queens),
        GameId("minisudoku") to GameBrand(AccentSlot.Teal, GameGlyphs.Sudoku),
        GameId("strands") to GameBrand(AccentSlot.Pink, GameGlyphs.Strands),
    )

    private val tango = cell("tango", "Tango")
    private val sudoku = cell("minisudoku", "Mini Sudoku")
    private val strands = cell("strands", "Strands")
    private val queens = cell("queens", "Queens")

    private val tangoNext = tango.copy(status = ResultPickerStatus.KeepGoing, suggested = true)
    private val tangoSolved = tango.copy(status = ResultPickerStatus.Solved(90_000L))
    private val queensSolved = queens.copy(status = ResultPickerStatus.Solved(123_000L))
    private val sudokuSolved = sudoku.copy(status = ResultPickerStatus.Solved(58_000L))
    private val strandsSolved = strands.copy(status = ResultPickerStatus.Solved(221_000L))
    private val midCells = listOf(tangoNext, sudoku, strands, queensSolved)

    private val pages = listOf(
        Page("mid", ResultPicker(false, midCells), done = 2),
        Page("first", ResultPicker(false, listOf(tango.copy(suggested = true), queens, sudoku, strands)), done = 1),
        Page("oneleft", ResultPicker(false, listOf(strands.copy(suggested = true), tangoSolved, queensSolved, sudokuSolved)), done = 4),
        Page("alldone", ResultPicker(true, listOf(tangoSolved, queensSolved, sudokuSolved, strandsSolved)), done = 5),
        Page("challenge", ResultPicker(false, midCells), done = 2, mainStep = ResultPrimaryAction.ChallengeFriend("u1", "Ann")),
        Page("noplay", ResultPicker(false, listOf(tangoNext, sudoku, queensSolved)), done = 2, total = 4),
    )

    @Test
    @Config(qualifiers = PHONE)
    fun `phone, light`() = capture(dark = false, device = "phone")

    @Test
    @Config(qualifiers = PHONE)
    fun `phone, dark`() = capture(dark = true, device = "phone")

    @Test
    @Config(qualifiers = TABLET)
    fun `tablet, light`() = capture(dark = false, device = "tablet")

    @Test
    @Config(qualifiers = TABLET)
    fun `tablet, dark`() = capture(dark = true, device = "tablet")

    private fun cell(id: String, name: String) =
        ResultPickerCell(GameId(id), name, ResultPickerStatus.NotStarted, suggested = false)

    private fun capture(dark: Boolean, device: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var page by mutableStateOf(pages.first())
        composeRule.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalResultPickerBrands provides { brands.getValue(it) },
            ) {
                PuzzleBoxTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        key(page.name) { ResultPage(page) }
                    }
                }
            }
        }
        for (next in pages) {
            composeRule.runOnUiThread { page = next }
            composeRule.waitForIdle()
            composeRule.onRoot().captureRoboImage(
                File(checkNotNull(System.getProperty("user.dir")))
                    .resolve("snapshots/ResultPicker_${next.name}_${device}_${if (dark) "dark" else "light"}.png")
                    .canonicalFile
                    .absolutePath,
            )
        }
    }

    @Composable
    private fun ResultPage(page: Page) {
        ResultHeroScreen(
            facts = heroSampleFacts(
                verdict = RecordVerdict.NotBest,
                timeMs = 41_000L,
                previous = BestScore(38_000L, 0),
                earlier = emptyList(),
                game = "Zip",
                number = 631,
                streak = 4,
                doneToday = page.done,
                total = page.total,
            ).copy(dateLine = "Today · Tue 8 Dec"),
            brand = GameBrand(AccentSlot.Blue, GameGlyphs.Zip),
            actions = {
                ResultPickerActions(
                    picker = page.picker,
                    mainStep = page.mainStep,
                    onMainStep = {},
                    onPick = {},
                    onShare = {},
                    onPlayAgain = {},
                    rolloverAt = Instant.now().plusMillis(22_360_900L),
                )
            },
        )
    }

    private companion object {
        const val PHONE = "w412dp-h915dp-mdpi"
        const val TABLET = "w1280dp-h800dp-land-mdpi"
    }
}
