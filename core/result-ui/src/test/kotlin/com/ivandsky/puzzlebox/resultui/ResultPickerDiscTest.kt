package com.ivandsky.puzzlebox.resultui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.ivandsky.puzzlebox.designsystem.AccentSlot
import com.ivandsky.puzzlebox.designsystem.GameGlyphs
import com.ivandsky.puzzlebox.designsystem.PuzzleBoxTheme
import com.ivandsky.puzzlebox.designsystem.colors
import com.ivandsky.puzzlebox.gameui.GameBrand
import com.ivandsky.puzzlebox.model.GameId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class ResultPickerDiscTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val slots = mapOf(GameId("tango") to AccentSlot.Orange, GameId("queens") to AccentSlot.Violet)

    @Test
    fun `each cell's disc takes its own game's brand colour`() {
        val accents = mutableMapOf<GameId, Color>()
        val cells = slots.keys.map { ResultPickerCell(it, it.value, ResultPickerStatus.NotStarted, suggested = false) }
        composeRule.setContent {
            PuzzleBoxTheme(darkTheme = false) {
                slots.forEach { (id, slot) -> accents[id] = slot.colors().accent }
                CompositionLocalProvider(
                    LocalResultPickerBrands provides { GameBrand(slots.getValue(it), GameGlyphs.Tango) },
                ) {
                    ResultPickerActions(
                        picker = ResultPicker(allDone = false, cells = cells),
                        mainStep = null,
                        onMainStep = {},
                        onPick = {},
                        onShare = {},
                        onPlayAgain = {},
                    )
                }
            }
        }

        slots.keys.forEach { assertEquals(it.value, accents.getValue(it).toArgb(), discColorOf(it).toArgb()) }
    }

    private fun discColorOf(id: GameId): Color {
        val pixels = composeRule.onNodeWithTag("result.picker.cell.${id.value}").captureToImage().toPixelMap()
        return pixels[DISC_EDGE_X, pixels.height / 2]
    }

    private companion object {
        const val DISC_EDGE_X = 13
    }
}
