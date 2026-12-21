package com.ivandsky.puzzlebox.play

import com.ivandsky.puzzlebox.domain.ResultRank
import com.ivandsky.puzzlebox.resultui.ResultHeroChip

/**
 * The Result hero's rank chip, "#12 of 340", that opens the hub through [onClick]. While the rank is
 * [ResultRank.Loading] the chip holds its place as a placeholder, so the Today chip never shows first and then gives way
 * to the place (#2135). Null for a hidden or signed-out rank, so the Today chip keeps its place when there is no place
 * to show.
 */
internal fun resultRankChip(rank: ResultRank, onClick: () -> Unit): ResultHeroChip? = when (rank) {
    is ResultRank.Ranked -> ResultHeroChip("result.hero.chip.rank", "#${rank.position}", "of ${rank.count}", onClick)
    ResultRank.Loading -> ResultHeroChip("result.hero.chip.rank.loading", value = "", label = "", loading = true)
    ResultRank.Hidden, ResultRank.SignedOut -> null
}
