package com.ivandsky.puzzlebox.game.linkedin

import com.ivandsky.puzzlebox.game.BestScore

/**
 * The one place a LinkedIn time becomes a [BestScore], so imports, the board and its UI rank
 * a hint-free solve the same way. Hint-free counts as 0 hints; any hint use counts as 1.
 */
fun linkedInScore(timeMs: Long, hintFree: Boolean): BestScore = BestScore(timeMs, if (hintFree) 0 else 1)

/**
 * This score at the resolution LinkedIn reports, whole seconds (floored, as the clock shows it), so a PuzzleBox time
 * and a LinkedIn time of the same second compare equal wherever the two are ranked together.
 */
fun BestScore.atLinkedInResolution(): BestScore = copy(timeMs = timeMs / 1_000L * 1_000L)
