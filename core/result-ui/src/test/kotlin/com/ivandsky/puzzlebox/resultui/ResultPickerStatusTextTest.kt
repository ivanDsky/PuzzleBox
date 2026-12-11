package com.ivandsky.puzzlebox.resultui

import org.junit.Assert.assertEquals
import org.junit.Test

class ResultPickerStatusTextTest {

    @Test
    fun `an unsolved status reads in plain words`() {
        assertEquals("Not started", ResultPickerStatus.NotStarted.words())
        assertEquals("Keep going", ResultPickerStatus.KeepGoing.words())
        assertEquals("Offline", ResultPickerStatus.Offline.words())
    }

    @Test
    fun `a solved status carries its record time`() {
        assertEquals("Result · 2:03", ResultPickerStatus.Solved(123_000L).words())
        assertEquals("Result · 0:58", ResultPickerStatus.Solved(58_000L).words())
        assertEquals("Result · 1:00:05", ResultPickerStatus.Solved(3_605_000L).words())
    }
}
