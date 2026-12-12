package com.ivandsky.puzzlebox.resultui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ivandsky.puzzlebox.designsystem.PuzzleBoxTheme
import com.ivandsky.puzzlebox.designsystem.Spacing
import com.ivandsky.puzzlebox.model.GameId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The result's action pair shows each label whole, on one line, at a 360 dp phone's hero width, also at font 1.3. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-420dpi")
class ResultActionsLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `share and play again sit on one row, each label on one line, at 264 dp`() {
        show(width = 264.dp, fontScale = 1f)

        assertEquals(topOf("result.share"), topOf("result.playAgain"))
        assertWholeLabel("Share")
        assertWholeLabel("Play again")
    }

    @Test
    fun `share and play again stay on one row at 316 dp, normal font`() {
        show(width = 316.dp, fontScale = 1f)

        assertEquals(topOf("result.share"), topOf("result.playAgain"))
        assertWholeLabel("Share")
        assertWholeLabel("Play again")
    }

    @Test
    fun `play again shows whole at font 1_3 on a 360 dp phone and both buttons keep 48 dp`() {
        show(width = 264.dp, fontScale = 1.3f)

        assertWholeLabel("Share")
        assertWholeLabel("Play again")
        composeRule.onNodeWithTag("result.share").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("result.playAgain").assertHeightIsAtLeast(48.dp)
    }

    private fun show(width: Dp, fontScale: Float) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                PuzzleBoxTheme(darkTheme = false) {
                    Surface {
                        Box(Modifier.padding(Spacing.lg).width(width)) {
                            ResultHeroActions(
                                primary = ResultPrimaryAction.Next(GameId("queens"), "Queens"),
                                onPrimary = {},
                                onShare = {},
                                onPlayAgain = {},
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun topOf(tag: String): Float = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top

    private fun assertWholeLabel(label: String) {
        val node = composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val layout = layouts.single()
        assertEquals("$label lines", 1, layout.lineCount)
        assertFalse("$label dropped a line", layout.multiParagraph.didExceedMaxLines)
        assertTrue("$label runs past its box", layout.getLineRight(0) <= layout.size.width)
    }
}
