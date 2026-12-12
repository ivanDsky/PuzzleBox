package com.ivandsky.puzzlebox.resultui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ivandsky.puzzlebox.designsystem.PrimaryButton
import com.ivandsky.puzzlebox.designsystem.PuzzleIcons
import com.ivandsky.puzzlebox.designsystem.SecondaryButton
import com.ivandsky.puzzlebox.designsystem.Spacing
import java.time.Instant

/** The header's puzzle line, as the play top bar names it: "Queens · #918", "Tango · Practice", or just the name. */
internal fun resultTitle(game: String, number: Int?, practice: Boolean): String = when {
    number != null -> "$game · #$number"
    practice -> "$game · Practice"
    else -> game
}

/**
 * The result's actions, stacked: the primary spans the full width (the button [step] gives for it: `result.next`,
 * `result.done`, and one tag and one copy for each other next thing; once every daily is solved the [ResultCountdown]
 * to [rolloverAt] stands in its place). Under it, Share (tag `result.share`) and, unless [onPlayAgain] is null,
 * Play again (`result.playAgain`) share a row as labelled pills: Share keeps its own width and Play again takes the
 * rest while both labels fit on one line; when they would not (a large font on a 360 dp phone) the two stack, each
 * full width. Under them: "Challenge <name>" (`result.challenge`) when a [challenge] and its [onChallenge] are given.
 */
@Composable
internal fun ResultActions(
    primary: ResultPrimaryAction,
    onPrimary: () -> Unit,
    onShare: () -> Unit,
    onPlayAgain: (() -> Unit)?,
    rolloverAt: Instant?,
    modifier: Modifier = Modifier,
    challenge: ResultPrimaryAction.ChallengeFriend? = null,
    onChallenge: (() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        val step = primary.step()
        if (step == null) {
            ResultCountdown(rolloverAt, Modifier.fillMaxWidth())
        } else {
            PrimaryButton(text = step.text, onClick = onPrimary, modifier = Modifier.fillMaxWidth().testTag(step.tag))
        }
        ResultSecondaryActions(onShare, onPlayAgain, challenge, onChallenge)
    }
}

@Composable
internal fun ResultSecondaryActions(
    onShare: () -> Unit,
    onPlayAgain: (() -> Unit)?,
    challenge: ResultPrimaryAction.ChallengeFriend?,
    onChallenge: (() -> Unit)?,
) {
    val shareButton: @Composable (Modifier) -> Unit = { modifier ->
        SecondaryButton(
            text = "Share",
            onClick = onShare,
            modifier = modifier.testTag("result.share").semantics { contentDescription = "Share" },
            icon = PuzzleIcons.Share,
            maxLines = 1,
        )
    }
    val playAgainButton: @Composable (Modifier, () -> Unit) -> Unit = { modifier, onClick ->
        SecondaryButton(
            text = "Play again",
            onClick = onClick,
            modifier = modifier.testTag("result.playAgain").semantics { contentDescription = "Play again" },
            icon = PuzzleIcons.Retry,
            maxLines = 1,
        )
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        if (onPlayAgain == null) {
            shareButton(Modifier.fillMaxWidth())
        } else {
            ShareAndPlayAgainRow(Modifier.fillMaxWidth()) {
                shareButton(Modifier)
                playAgainButton(Modifier, onPlayAgain)
            }
        }
        if (challenge != null && onChallenge != null) {
            SecondaryButton(
                text = "Challenge ${challenge.name}",
                onClick = onChallenge,
                modifier = Modifier.fillMaxWidth().testTag("result.challenge"),
            )
        }
    }
}

/**
 * Share and Play again side by side while both labels fit on one line (Share keeps its own width, Play again takes
 * the rest); otherwise stacked, each as wide as the row, so no label is ever cut.
 */
@Composable
private fun ShareAndPlayAgainRow(modifier: Modifier, content: @Composable () -> Unit) {
    val gap = Spacing.sm
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val (share, again) = measurables
        val shareWidth = share.maxIntrinsicWidth(constraints.maxHeight)
        val againWidth = again.maxIntrinsicWidth(constraints.maxHeight)
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val stacked = shareWidth + gapPx + againWidth > constraints.maxWidth
        val sharePlaceable = share.measure(if (stacked) loose.copy(minWidth = constraints.maxWidth) else loose)
        val againPlaceable = again.measure(
            loose.copy(minWidth = if (stacked) constraints.maxWidth else constraints.maxWidth - sharePlaceable.width - gapPx),
        )
        if (stacked) {
            layout(constraints.maxWidth, sharePlaceable.height + gapPx + againPlaceable.height) {
                sharePlaceable.placeRelative(0, 0)
                againPlaceable.placeRelative(0, sharePlaceable.height + gapPx)
            }
        } else {
            layout(constraints.maxWidth, maxOf(sharePlaceable.height, againPlaceable.height)) {
                sharePlaceable.placeRelative(0, 0)
                againPlaceable.placeRelative(sharePlaceable.width + gapPx, 0)
            }
        }
    }
}
