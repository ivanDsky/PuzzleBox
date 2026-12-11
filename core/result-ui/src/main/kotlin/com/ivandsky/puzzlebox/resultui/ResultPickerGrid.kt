package com.ivandsky.puzzlebox.resultui

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ivandsky.puzzlebox.designsystem.MotionTokens
import com.ivandsky.puzzlebox.designsystem.rememberReducedMotion

private val CellGap = 6.dp
private const val COLUMNS = 2

@Composable
internal fun ResultPickerGrid(
    cells: List<ResultPickerCell>,
    tonal: Boolean,
    onPick: (ResultPickerCell) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val placement = BoundsTransform { _, _ ->
        if (reduced) snap() else tween(MotionTokens.DurationMedium, easing = MotionTokens.EasingStandard)
    }
    LookaheadScope {
        val lookahead = this
        EqualHeightColumns(modifier.fillMaxWidth()) {
            cells.forEach { cell ->
                key(cell.gameId) {
                    ResultPickerCellView(
                        cell = cell,
                        tonal = tonal,
                        onClick = { onPick(cell) },
                        modifier = Modifier.animateBounds(lookahead, boundsTransform = placement),
                    )
                }
            }
        }
    }
}

@Composable
private fun EqualHeightColumns(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = CellGap.roundToPx()
        val width = (constraints.maxWidth - gap * (COLUMNS - 1)) / COLUMNS
        val rows = measurables.chunked(COLUMNS).map { row ->
            val height = row.maxOf { it.maxIntrinsicHeight(width) }
            row.map { it.measure(Constraints.fixed(width, height)) }
        }
        val total = rows.sumOf { it.first().height } + gap * (rows.size - 1).coerceAtLeast(0)
        layout(constraints.maxWidth, total) {
            var y = 0
            rows.forEach { row ->
                row.forEachIndexed { column, placeable -> placeable.placeRelative(column * (width + gap), y) }
                y += row.first().height + gap
            }
        }
    }
}
