package com.ivandsky.puzzlebox.data.linkedin

import com.ivandsky.puzzlebox.data.calendar.GameCalendar
import com.ivandsky.puzzlebox.data.cloud.OwnerScope
import com.ivandsky.puzzlebox.data.repository.CompletionRepository
import com.ivandsky.puzzlebox.data.repository.DailyRepository
import com.ivandsky.puzzlebox.database.linkedin.FetchLogEntity
import com.ivandsky.puzzlebox.database.linkedin.LinkedInDatabase
import com.ivandsky.puzzlebox.game.CompletionRecord
import com.ivandsky.puzzlebox.game.GameRegistry
import com.ivandsky.puzzlebox.game.linkedin.LinkedInAccountSource
import com.ivandsky.puzzlebox.model.GameId
import com.ivandsky.puzzlebox.model.PuzzleKey
import java.time.LocalDate
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * What the day view shows and the entry to its sync. The only caller of the account's own-result and
 * board reads is [LinkedInDaySync], so every rule about asking LinkedIn is kept there; a day viewed from
 * two places is still synced once ([LinkedInSyncState.shared]). Takes no dispatcher: Room's suspend DAOs
 * are main-safe and the source is a suspending port.
 */
internal class RoomLinkedInDays(
    private val link: LinkedInLink,
    private val source: LinkedInAccountSource,
    private val completions: CompletionRepository,
    private val daily: DailyRepository,
    private val calendar: GameCalendar,
    private val registry: GameRegistry,
    db: LinkedInDatabase,
    private val budget: LinkedInCallBudget,
    private val avatars: LinkedInAvatars,
    storeLock: LinkedInStoreLock,
    postLog: LinkedInPostLog,
    ownerScope: OwnerScope,
    private val clock: () -> Long,
) : LinkedInDays, LinkedInBoardAfterPost {

    /** The only state kept between calls; everything else is read from the link and the database. */
    internal val syncState = LinkedInSyncState()

    private val fetchLog = db.fetchLogDao()
    private val ghosts = LinkedInGhostWriter(db, ownerScope)
    private val savedBoards = SavedBoardDays(db, avatars, ownerScope)

    private val window = LinkedInDayWindow(calendar)

    private val daySync = LinkedInDaySync(
        link, source, completions, daily, window, registry, fetchLog, ghosts, budget, avatars, storeLock, postLog, syncState, clock = clock,
    )

    override suspend fun sync(game: GameId, day: LocalDate): LinkedInSync = sync(game, day, userStarted = false)

    override suspend fun refresh(game: GameId, day: LocalDate): LinkedInSync = sync(game, day, userStarted = true)

    private suspend fun sync(game: GameId, day: LocalDate, userStarted: Boolean): LinkedInSync {
        // Read once: the profile that keys the claim is the one the sync then asks as.
        val linked = link.state.first()
        if (linked !is LinkState.Connected) return daySync.unlinked(linked)
        val profileId = linked.profileId
        return syncState.shared(DayKey(profileId, game, day), hurry = userStarted) { daySync.sync(game, day, profileId, userStarted) }
    }

    override suspend fun read(game: GameId, day: LocalDate, profileId: String): LinkedInBoardAfterPost.Result =
        daySync.readBoardAfterPost(game, day, profileId)

    override fun setBoardPending(game: GameId, day: LocalDate, profileId: String, pending: Boolean) =
        syncState.setBoardPending(DayKey(profileId, game, day), pending)

    override fun willRead(game: GameId, day: LocalDate): Boolean = daySync.willRead(game, day)

    /**
     * The day as the phone holds it. While it is collected the day is on screen, so the photos still missing
     * after its board read are asked for once more ([LinkedInAvatars.reaskWhileShown]); the caller is
     * registered before anything is emitted, so a board read after this is collected is seen.
     */
    override fun observe(game: GameId, day: LocalDate): Flow<LinkedInDayData> = flow {
        coroutineScope {
            launch(start = CoroutineStart.UNDISPATCHED) { avatars.reaskWhileShown(game, day) }
            emitAll(observed(game, day))
        }
    }

    private fun observed(game: GameId, day: LocalDate): Flow<LinkedInDayData> =
        perLink { linked, profileId ->
            combine(
                imported(game, day),
                savedBoards.observe(game, day, profileId),
                fetches(game, day, profileId),
                combine(inFlight(game, day, profileId), boardPending(game, day, profileId), ::Pair),
                lastSync(game, day, profileId),
            ) { import, board, fetches, (inFlight, pending), lastSync -> dayData(linked, game, day, import, board, fetches, inFlight, pending, lastSync) }
            // Room emits again on any write to a table, so a sync of another day would repeat this one.
        }.distinctUntilChanged()

    /**
     * One listener per source for the whole range, where [observe] holds one per day: a game's month is five flows,
     * not five a day, and a write to a table re-reads it once.
     */
    override fun observeRange(game: GameId, from: LocalDate, to: LocalDate): Flow<Map<LocalDate, LinkedInDayData>> {
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()
        if (days.isEmpty()) return flowOf(emptyMap())
        return perLink { linked, profileId ->
            combine(
                imports(game),
                savedBoards.observe(game, days, profileId),
                fetches(game, from, to, profileId),
                combine(inFlight(game, profileId), boardPending(game, profileId), ::Pair),
                lastSync(game, profileId),
            ) { imports, boards, fetches, (inFlight, pending), lastSync ->
                days.associateWith { day ->
                    dayData(linked, game, day, imports[day], boards.getValue(day), fetches[day].orEmpty(), day in inFlight, day in pending, lastSync[day])
                }
            }
        }.distinctUntilChanged()
    }

    /** [read] for the link as it stands and the profile it reads as (null without one), started again when the link changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> perLink(read: (linked: LinkState, profileId: String?) -> Flow<T>): Flow<T> =
        link.state.flatMapLatest { linked ->
            // Memory hygiene only: results are keyed by profile, so none can show under another account
            // whether or not this ever saw the link go away.
            if (linked !is LinkState.Connected) syncState.clear()
            val profileId = when (linked) {
                LinkState.NotConnected -> null
                is LinkState.Connected -> linked.profileId
                is LinkState.Paused -> linked.profileId
            }
            read(linked, profileId)
        }

    /** One day from its parts, by the one rule both reads share, so a day of a range is the day [observe] reports. */
    private fun dayData(
        linked: LinkState,
        game: GameId,
        day: LocalDate,
        import: CompletionRecord?,
        board: SavedBoardDays.Saved,
        fetches: List<FetchLogEntity>,
        inFlight: Boolean,
        boardPending: Boolean,
        lastSync: LinkedInSync?,
    ): LinkedInDayData {
        // Read on every emission, never watched: a day held open across the game's midnight
        // keeps its delta until its holder subscribes again.
        val delta = window.deltaOf(game, day)
        return LinkedInDayData(
            link = linked,
            delta = delta,
            boardInWindow = window.inBoardWindow(delta),
            inFlight = inFlight,
            lastSync = lastSync,
            own = ownState(import, fetches),
            ghosts = board.ghosts,
            boardFetchedAtMs = board.readAtMs,
            boardComplete = board.complete,
            owner = board.owner,
            boardPending = boardPending,
        )
    }

    /**
     * The day's import, whatever the link: a disconnect keeps imports, and the day still shows the
     * result as LinkedIn's. A record and a play-again of one day are the same result, so the first will do.
     */
    private fun imported(game: GameId, day: LocalDate): Flow<CompletionRecord?> =
        completions.observeImports().map { rows ->
            rows.firstOrNull { it.puzzleRef.gameId == game && (it.puzzleRef.key as? PuzzleKey.Daily)?.date == day }
        }

    /** [imported] for every day of [game] at once, by day. */
    private fun imports(game: GameId): Flow<Map<LocalDate, CompletionRecord>> =
        completions.observeImports().map { rows ->
            buildMap {
                rows.filter { it.puzzleRef.gameId == game }.forEach { row ->
                    (row.puzzleRef.key as? PuzzleKey.Daily)?.let { getOrPut(it.date) { row } }
                }
            }
        }

    private fun inFlight(game: GameId, day: LocalDate, profileId: String?): Flow<Boolean> =
        if (profileId == null) flowOf(false) else syncState.inFlight(DayKey(profileId, game, day))

    private fun boardPending(game: GameId, day: LocalDate, profileId: String?): Flow<Boolean> =
        if (profileId == null) flowOf(false) else syncState.boardPending(DayKey(profileId, game, day))

    private fun lastSync(game: GameId, day: LocalDate, profileId: String?): Flow<LinkedInSync?> =
        if (profileId == null) flowOf(null) else syncState.lastSync(DayKey(profileId, game, day))

    private fun fetches(game: GameId, day: LocalDate, profileId: String?): Flow<List<FetchLogEntity>> =
        if (profileId == null) flowOf(emptyList()) else fetchLog.observe(game.value, day.toString(), profileId)

    private fun inFlight(game: GameId, profileId: String?): Flow<Set<LocalDate>> =
        if (profileId == null) flowOf(emptySet()) else syncState.inFlight(profileId, game)

    private fun boardPending(game: GameId, profileId: String?): Flow<Set<LocalDate>> =
        if (profileId == null) flowOf(emptySet()) else syncState.boardPending(profileId, game)

    private fun lastSync(game: GameId, profileId: String?): Flow<Map<LocalDate, LinkedInSync>> =
        if (profileId == null) flowOf(emptyMap()) else syncState.lastSync(profileId, game)

    private fun fetches(game: GameId, from: LocalDate, to: LocalDate, profileId: String?): Flow<Map<LocalDate, List<FetchLogEntity>>> =
        if (profileId == null) {
            flowOf(emptyMap())
        } else {
            fetchLog.observeBetween(game.value, from.toString(), to.toString(), profileId).map { rows -> rows.groupBy { LocalDate.parse(it.day) } }
        }

    private fun ownState(import: CompletionRecord?, fetches: List<FetchLogEntity>): LinkedInOwnState = when {
        import != null -> LinkedInOwnState.Imported(import)
        fetches.any { it.item == LinkedInItem.Own.name && it.outcome == LinkedInOutcome.NotPlayed.name } ->
            LinkedInOwnState.NotPlayed
        else -> LinkedInOwnState.Unknown
    }
}
