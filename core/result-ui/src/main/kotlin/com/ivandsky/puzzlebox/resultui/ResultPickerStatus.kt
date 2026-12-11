package com.ivandsky.puzzlebox.resultui

sealed interface ResultPickerStatus {
    data object NotStarted : ResultPickerStatus
    data object KeepGoing : ResultPickerStatus
    data object Offline : ResultPickerStatus
    data class Solved(val timeMs: Long) : ResultPickerStatus
}
