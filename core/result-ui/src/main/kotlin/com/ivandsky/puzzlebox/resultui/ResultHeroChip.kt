package com.ivandsky.puzzlebox.resultui

/**
 * One stat chip under the hero time: [tag] is its test tag, [label] sits under the [value]; a non-null [onClick] makes it a button.
 * A [loading] chip draws skeleton lines in place of its value and label.
 */
data class ResultHeroChip(
    val tag: String,
    val value: String,
    val label: String,
    val onClick: (() -> Unit)? = null,
    val loading: Boolean = false,
)
