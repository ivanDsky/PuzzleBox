package com.ivandsky.puzzlebox.play.domain

import com.ivandsky.puzzlebox.domain.TodayEntry
import com.ivandsky.puzzlebox.domain.TodayStatus
import com.ivandsky.puzzlebox.model.GameId

/** Today's other games for Result's picker: unsolved first, in this set's order cycling from [after], then solved in the same cycling order. Never [after]. */
fun List<TodayEntry>.pickerOrder(after: GameId): List<TodayEntry> {
    val start = indexOfFirst { it.game == after } + 1
    val (solved, unsolved) = indices
        .map { this[(start + it) % size] }
        .filter { it.game != after }
        .partition { it.status is TodayStatus.Solved }
    return unsolved + solved
}
