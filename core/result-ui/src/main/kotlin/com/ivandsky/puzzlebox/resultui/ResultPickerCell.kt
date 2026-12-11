package com.ivandsky.puzzlebox.resultui

import com.ivandsky.puzzlebox.model.GameId

data class ResultPickerCell(val gameId: GameId, val name: String, val status: ResultPickerStatus, val suggested: Boolean)
