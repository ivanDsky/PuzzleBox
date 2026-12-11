package com.ivandsky.puzzlebox.play.domain

import com.ivandsky.puzzlebox.domain.TodayEntry
import com.ivandsky.puzzlebox.domain.TodayStatus
import com.ivandsky.puzzlebox.model.GameId
import org.junit.Assert.assertEquals
import org.junit.Test

class PickerOrderTest {

    private val zip = GameId("zip")
    private val tango = GameId("tango")
    private val queens = GameId("queens")
    private val miniSudoku = GameId("mini-sudoku")
    private val strands = GameId("strands")
    private val games = listOf(zip, tango, queens, miniSudoku, strands)

    private val solved = TodayStatus.Solved(1L)
    private val started = TodayStatus.InProgress(1L)
    private val fresh = TodayStatus.NotStarted
    private val offline = TodayStatus.Offline

    @Test
    fun `mid-day puts unsolved games first and the solved one last`() {
        val set = today(solved, started, solved, fresh, fresh)

        assertEquals(listOf(tango, miniSudoku, strands, queens), set.order(after = zip))
    }

    @Test
    fun `first solve keeps the set's order`() {
        val set = today(solved, fresh, fresh, fresh, fresh)

        assertEquals(listOf(tango, queens, miniSudoku, strands), set.order(after = zip))
    }

    @Test
    fun `the one game left comes first`() {
        val set = today(solved, solved, solved, fresh, solved)

        assertEquals(listOf(miniSudoku, strands, zip, tango), set.order(after = queens))
    }

    @Test
    fun `all solved lists the others in cycling order`() {
        val set = today(solved, solved, solved, solved, solved)

        assertEquals(listOf(miniSudoku, strands, zip, tango), set.order(after = queens))
    }

    @Test
    fun `the last game wraps around to the top`() {
        val set = today(fresh, solved, fresh, solved, solved)

        assertEquals(listOf(zip, queens, tango, miniSudoku), set.order(after = strands))
    }

    @Test
    fun `an offline game counts as unsolved`() {
        val set = today(solved, solved, offline, solved, solved)

        assertEquals(listOf(queens, tango, miniSudoku, strands), set.order(after = zip))
    }

    @Test
    fun `a game outside the set starts at the top`() {
        val set = today(solved, fresh, solved, started, offline)

        assertEquals(listOf(tango, miniSudoku, strands, zip, queens), set.order(after = GameId("outside")))
    }

    @Test
    fun `the first unsolved game is always nextUnsolved`() {
        val statuses = listOf(solved, started, fresh, offline)
        val sets = (0..games.size).flatMap { size ->
            (1..size).fold(listOf(emptyList<TodayStatus>())) { rows, _ ->
                rows.flatMap { row -> statuses.map { row + it } }
            }
        }.map { today(*it.toTypedArray()) }

        sets.forEach { set ->
            (games + GameId("outside")).forEach { after ->
                val firstUnsolved = set.pickerOrder(after).firstOrNull { it.status !is TodayStatus.Solved }?.game

                assertEquals("$after in $set", set.nextUnsolved(after), firstUnsolved)
            }
        }
    }

    private fun today(vararg statuses: TodayStatus) =
        statuses.mapIndexed { index, status -> TodayEntry(games[index], games[index].value, status) }

    private fun List<TodayEntry>.order(after: GameId) = pickerOrder(after).map { it.game }
}
