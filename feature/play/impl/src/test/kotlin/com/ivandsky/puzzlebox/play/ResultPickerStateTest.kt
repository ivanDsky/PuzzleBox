package com.ivandsky.puzzlebox.play

import com.ivandsky.puzzlebox.domain.TodayEntry
import com.ivandsky.puzzlebox.domain.TodayStatus
import com.ivandsky.puzzlebox.model.GameId
import com.ivandsky.puzzlebox.model.ShareCode
import com.ivandsky.puzzlebox.play.domain.nextUnsolved
import com.ivandsky.puzzlebox.resultui.ResultPickerCell
import com.ivandsky.puzzlebox.resultui.ResultPickerStatus
import com.ivandsky.puzzlebox.resultui.ResultPrimaryAction
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultPickerStateTest {

    private val zip = GameId("zip")
    private val tango = GameId("tango")
    private val queens = GameId("queens")
    private val miniSudoku = GameId("mini-sudoku")
    private val strands = GameId("strands")
    private val games = listOf(zip, tango, queens, miniSudoku, strands)

    private val solved = TodayStatus.Solved(61_000L)
    private val started = TodayStatus.InProgress(5_000L)
    private val fresh = TodayStatus.NotStarted

    private fun today(vararg statuses: TodayStatus) =
        games.zip(statuses.toList()) { game, status -> TodayEntry(game, game.value.uppercase(), status) }

    private fun cell(game: GameId, status: ResultPickerStatus, suggested: Boolean = false) =
        ResultPickerCell(game, game.value.uppercase(), status, suggested)

    @Test
    fun `mid-day lists unsolved first with the first of them suggested and solved last with their time`() {
        val picker = today(solved, started, solved, fresh, fresh).toResultPicker(after = zip)

        assertFalse(picker.allDone)
        assertEquals(
            listOf(
                cell(tango, ResultPickerStatus.KeepGoing, suggested = true),
                cell(miniSudoku, ResultPickerStatus.NotStarted),
                cell(strands, ResultPickerStatus.NotStarted),
                cell(queens, ResultPickerStatus.Solved(61_000L)),
            ),
            picker.cells,
        )
    }

    @Test
    fun `a first solve lists the four others in game order with the next one suggested`() {
        val picker = today(solved, fresh, fresh, fresh, fresh).toResultPicker(after = zip)

        assertEquals(listOf(tango, queens, miniSudoku, strands), picker.cells.map { it.gameId })
        assertEquals(listOf(true, false, false, false), picker.cells.map { it.suggested })
        assertTrue(picker.cells.all { it.status == ResultPickerStatus.NotStarted })
    }

    @Test
    fun `with one game left it is the only suggested cell and leads the solved ones`() {
        val picker = today(solved, solved, solved, fresh, solved).toResultPicker(after = zip)

        assertFalse(picker.allDone)
        assertEquals(listOf(miniSudoku, tango, queens, strands), picker.cells.map { it.gameId })
        assertEquals(listOf(miniSudoku), picker.cells.filter { it.suggested }.map { it.gameId })
    }

    @Test
    fun `with every game solved the picker is all done and nothing is suggested`() {
        val picker = today(solved, solved, solved, solved, solved).toResultPicker(after = queens)

        assertTrue(picker.allDone)
        assertEquals(listOf(miniSudoku, strands, zip, tango), picker.cells.map { it.gameId })
        assertTrue(picker.cells.none { it.suggested })
        assertTrue(picker.cells.all { it.status is ResultPickerStatus.Solved })
    }

    @Test
    fun `the game just solved is never listed, even while its own status is still unsolved`() {
        val picker = today(started, fresh, fresh, fresh, fresh).toResultPicker(after = zip)

        assertEquals(listOf(tango, queens, miniSudoku, strands), picker.cells.map { it.gameId })
    }

    @Test
    fun `an offline game is an unsolved cell that can be suggested`() {
        val picker = today(solved, TodayStatus.Offline, fresh, fresh, fresh).toResultPicker(after = zip)

        assertEquals(cell(tango, ResultPickerStatus.Offline, suggested = true), picker.cells.first())
    }

    @Test
    fun `the suggested cell is the game the old Next named`() {
        val set = today(fresh, solved, started, solved, fresh)

        assertEquals(set.nextUnsolved(after = tango), set.toResultPicker(after = tango).cells.single { it.suggested }.gameId)
    }

    @Test
    fun `a set with no other game is an all done picker with no cells`() {
        val picker = listOf(TodayEntry(zip, "ZIP", solved)).toResultPicker(after = zip)

        assertTrue(picker.allDone)
        assertEquals(emptyList<ResultPickerCell>(), picker.cells)
    }

    @Test
    fun `the next daily and all done leave the picker as the main step`() {
        assertNull(ResultPrimaryAction.Next(tango, "Tango").pickerMainStep())
        assertNull(ResultPrimaryAction.AllDone.pickerMainStep())
        assertNull(null.pickerMainStep())
    }

    @Test
    fun `a Challenge main step leaves the suggested cell the first unsolved one`() {
        val set = today(solved, started, fresh, solved, fresh)
        val challenge = ResultPrimaryAction.ChallengeFriend("u1", "Ann")

        assertEquals(challenge, challenge.pickerMainStep())
        assertEquals(tango, set.toResultPicker(after = zip).cells.single { it.suggested }.gameId)
    }

    @Test
    fun `any other next thing keeps its own main step`() {
        val day = LocalDate.parse("2026-12-10")
        val code = checkNotNull(ShareCode.parse("ABC234"))
        listOf(
            ResultPrimaryAction.ChallengeFriend("u1", "Ann"),
            ResultPrimaryAction.MissedDay(tango, day, "Tango"),
            ResultPrimaryAction.FriendPuzzle(code, tango, "Ann"),
            ResultPrimaryAction.CommunityPuzzle(code, tango, "Bob"),
        ).forEach { action -> assertEquals(action, action.pickerMainStep()) }
    }
}
