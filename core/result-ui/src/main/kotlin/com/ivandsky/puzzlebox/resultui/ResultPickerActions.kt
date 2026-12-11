package com.ivandsky.puzzlebox.resultui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.ivandsky.puzzlebox.designsystem.PrimaryButton
import com.ivandsky.puzzlebox.designsystem.PuzzleBoxPreviews
import com.ivandsky.puzzlebox.designsystem.PuzzleBoxTheme
import com.ivandsky.puzzlebox.designsystem.Spacing
import com.ivandsky.puzzlebox.model.GameId
import java.time.Instant

private val PendingPicker = ResultPicker(
    allDone = false,
    cells = List(4) { ResultPickerCell(GameId("pending$it"), "", ResultPickerStatus.NotStarted, suggested = false) },
)

@Composable
fun ResultPickerActions(
    picker: ResultPicker?,
    mainStep: ResultPrimaryAction?,
    onMainStep: () -> Unit,
    onPick: (ResultPickerCell) -> Unit,
    onShare: () -> Unit,
    onPlayAgain: (() -> Unit)?,
    modifier: Modifier = Modifier,
    rolloverAt: Instant? = null,
    challenge: ResultPrimaryAction.ChallengeFriend? = null,
    onChallenge: (() -> Unit)? = null,
) {
    val pending = picker == null
    val shown = picker ?: PendingPicker
    Column(
        modifier = modifier
            .then(if (pending) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier)
            .fillMaxWidth()
            .testTag("result.picker"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        mainStep?.step()?.let { step ->
            PrimaryButton(
                text = step.text,
                onClick = { if (!pending) onMainStep() },
                modifier = Modifier.fillMaxWidth().testTag(step.tag),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            ResultPickerHeader(shown.allDone, rolloverAt)
            ResultPickerGrid(shown.cells, tonal = mainStep != null, onPick = { if (!pending) onPick(it) })
        }
        ResultSecondaryActions(
            onShare = { if (!pending) onShare() },
            onPlayAgain = onPlayAgain?.let { again -> { if (!pending) again() } },
            challenge = visibleChallenge(mainStep, challenge),
            onChallenge = onChallenge?.let { challenged -> { if (!pending) challenged() } },
        )
    }
}

private val previewCells = listOf(
    ResultPickerCell(GameId("tango"), "Tango", ResultPickerStatus.KeepGoing, suggested = true),
    ResultPickerCell(GameId("minisudoku"), "Mini Sudoku", ResultPickerStatus.NotStarted, suggested = false),
    ResultPickerCell(GameId("strands"), "Strands", ResultPickerStatus.Offline, suggested = false),
    ResultPickerCell(GameId("queens"), "Queens", ResultPickerStatus.Solved(123_000L), suggested = false),
)

@Composable
private fun PickerPreview(picker: ResultPicker?, mainStep: ResultPrimaryAction? = null) {
    PuzzleBoxTheme {
        ResultPickerActions(picker, mainStep, onMainStep = {}, onPick = {}, onShare = {}, onPlayAgain = {})
    }
}

@PuzzleBoxPreviews
@Composable
internal fun ResultPickerActionsPreview() {
    PuzzleBoxTheme {
        ResultPickerActions(
            picker = ResultPicker(allDone = false, cells = previewCells),
            mainStep = null,
            onMainStep = {},
            onPick = {},
            onShare = {},
            onPlayAgain = {},
        )
    }
}

@PuzzleBoxPreviews
@Composable
internal fun ResultPickerActionsMainStepPreview() {
    PickerPreview(ResultPicker(allDone = false, cells = previewCells), ResultPrimaryAction.ChallengeFriend("u1", "Ann"))
}

@PuzzleBoxPreviews
@Composable
internal fun ResultPickerActionsAllDonePreview() {
    val solved = previewCells.map { it.copy(status = ResultPickerStatus.Solved(90_000L), suggested = false) }
    PickerPreview(ResultPicker(allDone = true, cells = solved))
}

@PuzzleBoxPreviews
@Composable
internal fun ResultPickerActionsPendingPreview() {
    PickerPreview(null)
}
