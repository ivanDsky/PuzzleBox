package com.ivandsky.puzzlebox.resultui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ivandsky.puzzlebox.designsystem.Spacing
import com.ivandsky.puzzlebox.designsystem.colors
import com.ivandsky.puzzlebox.designsystem.tabular
import com.ivandsky.puzzlebox.model.GameId

private val CellMinHeight = 56.dp
private val CellStartPadding = 10.dp
private val DiscSize = 24.dp
private val GlyphSize = 14.dp
private val LineOverlap = (-5).dp

@Composable
internal fun ResultPickerCellView(
    cell: ResultPickerCell,
    tonal: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val outlined = !cell.suggested && cell.status is ResultPickerStatus.Solved
    val fill = when {
        cell.suggested && tonal -> colors.primaryContainer
        cell.suggested -> colors.primary
        outlined -> Color.Transparent
        else -> colors.surfaceContainer
    }
    val content = when {
        cell.suggested && tonal -> colors.onPrimaryContainer
        cell.suggested -> colors.onPrimary
        else -> colors.onSurface
    }
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = CellMinHeight).testTag("result.picker.cell.${cell.gameId.value}"),
        shape = MaterialTheme.shapes.small,
        color = fill,
        contentColor = content,
        border = if (outlined) BorderStroke(1.dp, colors.outlineVariant) else null,
    ) {
        Row(
            modifier = Modifier.padding(start = CellStartPadding, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GameDisc(cell.gameId)
            Column(verticalArrangement = Arrangement.spacedBy(LineOverlap)) {
                Text(
                    text = cell.name,
                    style = MaterialTheme.typography.titleMedium
                        .copy(fontSize = 15.sp, lineHeight = TextUnit.Unspecified, fontWeight = FontWeight.Bold),
                    color = content,
                )
                Text(
                    text = cell.status.words(),
                    style = MaterialTheme.typography.bodySmall
                        .copy(fontSize = 12.5.sp, lineHeight = TextUnit.Unspecified)
                        .let { if (cell.suggested) it.copy(fontWeight = FontWeight.Bold) else it }
                        .tabular(),
                    color = if (cell.suggested) content else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun GameDisc(gameId: GameId) {
    val brand = LocalResultPickerBrands.current(gameId)
    val accent = brand.accent.colors()
    Box(Modifier.size(DiscSize).background(accent.accent, CircleShape), contentAlignment = Alignment.Center) {
        Icon(brand.glyph, contentDescription = null, tint = accent.onAccent, modifier = Modifier.size(GlyphSize))
    }
}
