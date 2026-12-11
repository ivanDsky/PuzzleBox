package com.ivandsky.puzzlebox.play.flags

import com.ivandsky.puzzlebox.common.flags.ReleaseFlagKey

enum class PlayFlag(override val label: String, override val releaseDefault: Boolean) : ReleaseFlagKey {
    NextGamePicker(label = "Next-game picker on Result", releaseDefault = false),
    ;

    override val key: String get() = name
}
