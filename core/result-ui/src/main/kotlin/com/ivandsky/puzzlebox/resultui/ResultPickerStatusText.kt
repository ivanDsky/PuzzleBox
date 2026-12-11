package com.ivandsky.puzzlebox.resultui

import com.ivandsky.puzzlebox.designsystem.formatDuration

internal fun ResultPickerStatus.words(): String = when (this) {
    ResultPickerStatus.NotStarted -> "Not started"
    ResultPickerStatus.KeepGoing -> "Keep going"
    ResultPickerStatus.Offline -> "Offline"
    is ResultPickerStatus.Solved -> "Result · ${formatDuration(timeMs)}"
}
