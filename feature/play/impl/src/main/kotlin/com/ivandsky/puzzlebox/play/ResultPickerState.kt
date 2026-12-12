package com.ivandsky.puzzlebox.play

import com.ivandsky.puzzlebox.domain.TodayEntry
import com.ivandsky.puzzlebox.domain.TodayStatus
import com.ivandsky.puzzlebox.model.GameId
import com.ivandsky.puzzlebox.play.domain.pickerOrder
import com.ivandsky.puzzlebox.resultui.ResultPicker
import com.ivandsky.puzzlebox.resultui.ResultPickerCell
import com.ivandsky.puzzlebox.resultui.ResultPickerStatus
import com.ivandsky.puzzlebox.resultui.ResultPrimaryAction

internal fun List<TodayEntry>.toResultPicker(after: GameId): ResultPicker {
    val ordered = pickerOrder(after)
    val suggested = ordered.firstOrNull { it.status !is TodayStatus.Solved }?.game
    return ResultPicker(
        allDone = suggested == null,
        cells = ordered.map { entry ->
            ResultPickerCell(entry.game, entry.displayName, entry.status.toPickerStatus(), suggested = entry.game == suggested)
        },
    )
}

internal fun ResultPrimaryAction?.pickerMainStep(): ResultPrimaryAction? = when (this) {
    is ResultPrimaryAction.Next, ResultPrimaryAction.AllDone -> null
    else -> this
}

private fun TodayStatus.toPickerStatus(): ResultPickerStatus = when (this) {
    TodayStatus.NotStarted -> ResultPickerStatus.NotStarted
    is TodayStatus.InProgress -> ResultPickerStatus.KeepGoing
    TodayStatus.Offline -> ResultPickerStatus.Offline
    is TodayStatus.Solved -> ResultPickerStatus.Solved(timeMs)
}
