package com.ivandsky.puzzlebox.resultui

import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.ivandsky.puzzlebox.designsystem.AccentSlot
import com.ivandsky.puzzlebox.designsystem.GameGlyphs
import com.ivandsky.puzzlebox.designsystem.PuzzleBoxTheme
import com.ivandsky.puzzlebox.designsystem.Spacing
import com.ivandsky.puzzlebox.domain.ResultRank
import com.ivandsky.puzzlebox.gameui.GameBrand
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The side card while the rank waits on the board read after a post: the rank row is two skeleton lines in its own
 * slot, beside the placed row. Rendered with `-Proborazzi.record=true` (untracked review captures in `snapshots/`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-420dpi")
class ResultRankLoadingGoldenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `loading, light`() = capture(ResultRank.Loading, dark = false, "ResultRankLoading.png")

    @Test
    fun `loading, dark`() = capture(ResultRank.Loading, dark = true, "ResultRankLoading_dark.png")

    @Test
    fun `placed, light`() = capture(ResultRank.Ranked(14, 212, 7), dark = false, "ResultRankPlaced.png")

    private fun capture(rank: ResultRank, dark: Boolean, file: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        composeRule.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            CompositionLocalProvider(LocalConfiguration provides config) {
                PuzzleBoxTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.padding(Spacing.lg).width(328.dp)) {
                            ResultSideCard(
                                model = heroSampleModel(rank = rank),
                                brand = GameBrand(AccentSlot.Violet, GameGlyphs.Queens),
                                onSignIn = {},
                                signInNote = null,
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            File(checkNotNull(System.getProperty("user.dir"))).resolve("snapshots/$file").canonicalFile.absolutePath,
        )
    }
}
