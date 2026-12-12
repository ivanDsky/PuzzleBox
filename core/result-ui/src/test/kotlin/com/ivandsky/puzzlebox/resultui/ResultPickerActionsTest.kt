package com.ivandsky.puzzlebox.resultui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ivandsky.puzzlebox.designsystem.PuzzleBoxTheme
import com.ivandsky.puzzlebox.model.GameId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class ResultPickerActionsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val tango = ResultPickerCell(GameId("tango"), "Tango", ResultPickerStatus.KeepGoing, suggested = true)
    private val sudoku = ResultPickerCell(GameId("minisudoku"), "Mini Sudoku", ResultPickerStatus.NotStarted, suggested = false)
    private val strands = ResultPickerCell(GameId("strands"), "Strands", ResultPickerStatus.Offline, suggested = false)
    private val queens = ResultPickerCell(GameId("queens"), "Queens", ResultPickerStatus.Solved(123_000L), suggested = false)
    private val mid = ResultPicker(allDone = false, cells = listOf(tango, sudoku, strands, queens))
    private val challenge = ResultPrimaryAction.ChallengeFriend("u1", "Ann")

    private var primary = Color.Unspecified
    private var primaryContainer = Color.Unspecified
    private var plainFill = Color.Unspecified
    private var background = Color.Unspecified
    private var outlineVariant = Color.Unspecified
    private var onSurface = Color.Unspecified

    private var picker by mutableStateOf<ResultPicker?>(mid)
    private val picked = mutableListOf<ResultPickerCell>()
    private var mainStepTaps = 0
    private var shares = 0

    private fun show(
        mainStep: ResultPrimaryAction? = null,
        fontScale: Float = 1f,
        rolloverAt: Instant? = null,
        rowChallenge: ResultPrimaryAction.ChallengeFriend? = null,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                PuzzleBoxTheme(darkTheme = false) {
                    primary = MaterialTheme.colorScheme.primary
                    primaryContainer = MaterialTheme.colorScheme.primaryContainer
                    plainFill = MaterialTheme.colorScheme.surfaceContainer
                    background = MaterialTheme.colorScheme.surface
                    outlineVariant = MaterialTheme.colorScheme.outlineVariant
                    onSurface = MaterialTheme.colorScheme.onSurface
                    Surface {
                        Box(Modifier.width(336.dp).testTag("host")) {
                            ResultPickerActions(
                                picker = picker,
                                mainStep = mainStep,
                                onMainStep = { mainStepTaps++ },
                                onPick = { picked += it },
                                onShare = { shares++ },
                                onPlayAgain = {},
                                rolloverAt = rolloverAt,
                                challenge = rowChallenge,
                                onChallenge = {},
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `cells sit two to a row in the given order with their status words`() {
        show()

        composeRule.onNodeWithTag("result.picker.label").assertTextEquals("Play next")
        cell(tango).assertTextEquals("Tango", "Keep going")
        cell(sudoku).assertTextEquals("Mini Sudoku", "Not started")
        cell(strands).assertTextEquals("Strands", "Offline")
        cell(queens).assertTextEquals("Queens", "Result · 2:03")
        assertEquals(bounds(tango).top, bounds(sudoku).top)
        assertEquals(bounds(strands).top, bounds(queens).top)
        assertTrue(bounds(strands).top > bounds(tango).top)
        assertTrue(bounds(sudoku).left > bounds(tango).left)
        assertEquals(bounds(tango).left, bounds(strands).left)
        mid.cells.forEach { assertEquals(it.name, 56.dp, height(it)) }
    }

    @Test
    fun `a lone last cell keeps half the width`() {
        picker = ResultPicker(allDone = false, cells = listOf(tango, sudoku, queens))
        show()

        assertEquals(bounds(tango).right - bounds(tango).left, bounds(queens).right - bounds(queens).left)
    }

    @Test
    fun `with no main step the suggested cell is solid green and the others are plain`() {
        show()

        assertColor(primary, fillOf(tag(tango)))
        assertColor(plainFill, fillOf(tag(sudoku)))
    }

    @Test
    fun `with a main step its button is the only solid green and the suggested cell is tonal`() {
        show(mainStep = challenge)

        assertColor(primary, fillOf("result.challengeMain"))
        assertColor(primaryContainer, fillOf(tag(tango)))
        mid.cells.forEach { assertNotEquals(primary.red, fillOf(tag(it)).red, TOLERANCE) }
        composeRule.onNodeWithTag("result.challengeMain").performClick()
        assertEquals(1, mainStepTaps)
        assertTrue(
            composeRule.onNodeWithTag("result.challengeMain").getUnclippedBoundsInRoot().bottom <
                composeRule.onNodeWithTag("result.picker.label").getUnclippedBoundsInRoot().top,
        )
    }

    @Test
    fun `a solved cell is outline only and not dimmed`() {
        show()

        assertColor(background, fillOf(tag(queens)))
        val pixels = composeRule.onNodeWithTag(tag(queens)).captureToImage().toPixelMap()
        assertColor(outlineVariant, pixels[pixels.width / 2, 0])
        assertEquals(onSurface, layoutOf("Queens").layoutInput.style.color)
    }

    @Test
    fun `all done shows the countdown words over today's games with no green cell`() {
        picker = ResultPicker(
            allDone = true,
            cells = listOf(queens, tango.copy(status = ResultPickerStatus.Solved(90_000L), suggested = false)),
        )
        show(rolloverAt = Instant.now().plusSeconds(6 * 3600 + 12 * 60 + 40))

        composeRule.onNodeWithText("All of today's puzzles solved").assertExists()
        composeRule.onNodeWithText("New ones in 6:12:", substring = true).assertExists()
        composeRule.onNodeWithTag("result.picker.label").assertTextEquals("Today's games")
        composeRule.onAllNodesWithText("Play next").assertCountEquals(0)
        assertColor(background, fillOf(tag(queens)))
        assertColor(background, fillOf(tag(tango)))
    }

    @Test
    fun `at font scale 2 names wrap in full and a row's cells share a height`() {
        show(fontScale = 2f)

        mid.cells.forEach { item ->
            val layout = layoutOf(item.name)
            assertFalse(item.name, layout.didOverflowHeight)
            assertEquals(item.name, item.name.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
            assertTrue(item.name, (0 until layout.lineCount).all { layout.getLineRight(it) <= layout.size.width + 1f })
            assertFalse(item.name, (0 until layout.lineCount).any(layout::isLineEllipsized))
        }
        assertTrue(layoutOf("Mini Sudoku").lineCount > 1)
        assertTrue(height(tango) > 56.dp)
        assertEquals(height(tango), height(sudoku))
        assertEquals(height(strands), height(queens))
    }

    @Test
    fun `at font scale 1_3 names wrap in full and a row's cells share a height`() {
        show(fontScale = 1.3f)

        mid.cells.forEach { item ->
            val layout = layoutOf(item.name)
            assertFalse(item.name, layout.didOverflowHeight)
            assertEquals(item.name, item.name.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
            assertFalse(item.name, (0 until layout.lineCount).any(layout::isLineEllipsized))
        }
        assertEquals(height(tango), height(sudoku))
        assertEquals(height(strands), height(queens))
    }

    @Test
    fun `a cell tap picks that cell`() {
        show()

        cell(strands).performClick()
        cell(queens).performClick()

        assertEquals(listOf(strands, queens), picked)
    }

    @Test
    fun `a null picker holds the space with no semantics and taps do nothing`() {
        picker = null
        show(mainStep = challenge)

        composeRule.onAllNodesWithTag("result.picker").assertCountEquals(0)
        composeRule.onAllNodesWithTag("result.share").assertCountEquals(0)
        composeRule.onAllNodesWithTag("result.challengeMain").assertCountEquals(0)
        composeRule.onAllNodesWithText("Play next").assertCountEquals(0)
        composeRule.onNodeWithTag("host").assertHeightIsAtLeast(200.dp)
        for (y in 4 until 260 step 12) {
            composeRule.onNodeWithTag("host").performTouchInput { click(Offset(60f, y.toFloat())) }
        }
        assertTrue(picked.isEmpty())
        assertEquals(0, mainStepTaps)
        assertEquals(0, shares)
    }

    @Test
    fun `share and the challenge row stay under the grid`() {
        show(rowChallenge = challenge)

        val share = composeRule.onNodeWithTag("result.share").getUnclippedBoundsInRoot()
        assertTrue(share.top > bounds(queens).bottom)
        composeRule.onNodeWithTag("result.playAgain").assertExists()
        composeRule.onNodeWithTag("result.challenge").assertTextEquals("Challenge Ann")
    }

    @Test
    fun `the challenge row hides when the main button is that challenge`() {
        show(mainStep = challenge, rowChallenge = challenge)

        composeRule.onAllNodesWithTag("result.challenge").assertCountEquals(0)
    }

    @Test
    fun `a reorder moves the cells to their new places instead of jumping`() {
        show()
        val from = bounds(sudoku)
        val to = bounds(strands)
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { picker = mid.copy(cells = listOf(tango, strands, sudoku, queens)) }
        step(frames = 8)

        val midway = bounds(sudoku)
        assertTrue("left $midway", midway.left < from.left && midway.left > to.left)
        assertTrue("top $midway", midway.top > from.top && midway.top < to.top)
        step(frames = 30)
        assertEquals(to, bounds(sudoku))
    }

    private fun step(frames: Int) = repeat(frames) {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun tag(item: ResultPickerCell) = "result.picker.cell.${item.gameId.value}"

    private fun cell(item: ResultPickerCell) = composeRule.onNodeWithTag(tag(item))

    private fun bounds(item: ResultPickerCell) = cell(item).getUnclippedBoundsInRoot()

    private fun height(item: ResultPickerCell) = bounds(item).let { it.bottom - it.top }

    private fun fillOf(tag: String): Color {
        val pixels = composeRule.onNodeWithTag(tag).captureToImage().toPixelMap()
        return pixels[pixels.width / 2, 4]
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single()
    }

    private fun assertColor(expected: Color, actual: Color) {
        assertEquals("red", expected.red, actual.red, TOLERANCE)
        assertEquals("green", expected.green, actual.green, TOLERANCE)
        assertEquals("blue", expected.blue, actual.blue, TOLERANCE)
    }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
