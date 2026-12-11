package com.ivandsky.puzzlebox.resultui

import androidx.compose.runtime.compositionLocalOf
import com.ivandsky.puzzlebox.gameui.GameBrand
import com.ivandsky.puzzlebox.model.GameId

val LocalResultPickerBrands = compositionLocalOf<(GameId) -> GameBrand> { { GameBrand.Neutral } }
