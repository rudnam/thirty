package com.rudnam.thirty.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.thirty.core.data.DaysRepository
import com.rudnam.thirty.core.data.Outcome
import com.rudnam.thirty.core.datastore.UserPreferencesRepository
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.DayAction
import com.rudnam.thirty.core.model.MAX_LINE_LENGTH
import com.rudnam.thirty.core.model.MAX_TARGET_LENGTH
import com.rudnam.thirty.core.model.Moments
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import com.rudnam.thirty.core.model.current
import com.rudnam.thirty.core.model.recentTargets
import com.rudnam.thirty.core.model.thread
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** Which of the day's moments the screen shows. */
enum class TodayScreen {
    /** Nothing has loaded yet. */
    Loading,

    /** "What will you do on purpose today?" */
    What,

    /** "When?" */
    When,

    /** Chosen, waiting to begin. */
    Chosen,

    /** The half hour: running, paused, time up, or past it. */
    Session,

    /** The half hour, still running, with the session screen left for the rest of the app. */
    Running,

    /** "One line for today?" */
    Line,

    /** Done, and the line written or skipped. */
    Finished,

    /** Moved to tomorrow. */
    Moved,
}

data class TodayUiState(
    val today: LocalDate,
    val loading: Boolean = true,
    /** The day the screen is about: today's, or a session still running from yesterday. */
    val day: Day? = null,
    /** The five days before today, oldest first; null where nothing was chosen. */
    val recent: List<Pair<LocalDate, Day?>> = emptyList(),
    /** Things chosen before, for one tap on a hard day. */
    val again: List<String> = emptyList(),
    val moments: Moments = Moments(),
    /** Choosing or changing: what's typed and when it's for. */
    val draft: String = "",
    val draftAt: When = When.AnyTime,
    /** Choosing is on its second step. */
    val askingWhen: Boolean = false,
    /** Changing a choice already made (rather than making the first). */
    val changing: Boolean = false,
    /** The line being written. */
    val lineDraft: String = "",
    /** Writing the line again from the finished screen. */
    val editingLine: Boolean = false,
    /** The session screen was left while the time runs on. */
    val away: Boolean = false,
    /** Today's line was skipped: it isn't asked again. */
    val lineSkipped: Boolean = false,
    /** This month so far: days on purpose, of how many. */
    val onPurpose: Int = 0,
    val counted: Int = 0,
    /** Why the last sync didn't work; the phone's copy is shown meanwhile. */
    val problem: Outcome<Unit>? = null,
) {
    val screen: TodayScreen
        get() {
            if (loading) return TodayScreen.Loading
            val d = day
            return when {
                d == null || changing -> if (askingWhen) TodayScreen.When else TodayScreen.What
                d.status == Status.Set -> TodayScreen.Chosen
                d.status.started -> if (away) TodayScreen.Running else TodayScreen.Session
                d.status == Status.Done -> if (editingLine || (d.line.isEmpty() && !lineSkipped)) TodayScreen.Line else TodayScreen.Finished
                else -> TodayScreen.Moved
            }
        }

    val canGoOn: Boolean get() = draft.isNotBlank()
}

/** The day's state from the days on the phone, as of [date]. */
fun todayState(list: List<Day>, date: LocalDate, moments: Moments = Moments(), lineSkipped: LocalDate? = null): TodayUiState {
    val byDate = list.associateBy { it.date }
    val month = thread(list, date).firstOrNull()
    val day = current(byDate, date)
    return TodayUiState(
        today = date,
        loading = false,
        day = day,
        recent = (5L downTo 1L).map { n -> date.minusDays(n).let { it to byDate[it] } },
        again = recentTargets(list, date),
        moments = moments,
        lineSkipped = day != null && lineSkipped == day.date,
        onPurpose = month?.onPurpose ?: 0,
        counted = month?.counted ?: 0,
    )
}

/** What the day's controls do. */
interface TodayActions {
    fun setDraft(text: String)

    /** One tap on something chosen before: straight on to when. */
    fun again(target: String)
    fun askWhen()

    /** Chooses what's typed, for any time today, and begins the half hour at once. */
    fun startNow() {}
    fun pickWhen(at: When)

    /** From when back to what, or out of changing. */
    fun back()
    fun choose()
    fun change()
    fun begin()
    fun pause()
    fun finish()
    fun setLine(text: String)
    fun keepLine()
    fun skipLine()
    fun editLine()

    /** Leaves the session screen; the time keeps running. */
    fun leaveSession() {}

    /** Back to the session screen. */
    fun openSession() {}

    /** The clock moved on: a run may have reached thirty minutes, or the date changed. */
    fun tick()
    fun refresh()
}

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val days: DaysRepository,
    private val preferences: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel(), TodayActions {
    private val today = MutableStateFlow(LocalDate.now(clock))

    /** What's this screen's own, rather than the repository's. */
    private data class Local(
        val fetched: Boolean = false,
        val draft: String = "",
        val draftAt: When = When.AnyTime,
        val askingWhen: Boolean = false,
        val changing: Boolean = false,
        val lineDraft: String = "",
        val editingLine: Boolean = false,
        val away: Boolean = false,
        val problem: Outcome<Unit>? = null,
    )

    private val local = MutableStateFlow(Local())

    val state: StateFlow<TodayUiState> = combine(days.days, preferences.preferences, today, local) { list, prefs, date, l ->
        todayState(list, date, prefs.moments, prefs.lineSkipped).copy(
            loading = list.isEmpty() && !l.fetched,
            draft = l.draft,
            draftAt = l.draftAt,
            askingWhen = l.askingWhen,
            changing = l.changing,
            lineDraft = l.lineDraft,
            editingLine = l.editingLine,
            away = l.away,
            problem = l.problem,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState(LocalDate.now(clock)))

    init {
        refresh()
    }

    private val date: LocalDate get() = state.value.day?.date ?: today.value

    private fun act(action: DayAction) {
        viewModelScope.launch { days.act(action) }
    }

    override fun setDraft(text: String) = local.update { it.copy(draft = text.replace('\n', ' ').take(MAX_TARGET_LENGTH)) }

    // One tap fills it in; then start now, or set it for later.
    override fun again(target: String) = local.update { it.copy(draft = target) }

    override fun askWhen() {
        if (local.value.draft.isNotBlank()) local.update { it.copy(askingWhen = true) }
    }

    override fun pickWhen(at: When) = local.update { it.copy(draftAt = if (it.draftAt == at) When.AnyTime else at) }

    override fun back() = local.update {
        if (it.askingWhen) it.copy(askingWhen = false) else it.copy(changing = false, draft = "", draftAt = When.AnyTime)
    }

    override fun choose() {
        val l = local.value
        if (l.draft.isBlank()) return
        val on = if (l.changing) date else today.value
        local.update { Local(fetched = it.fetched, problem = it.problem) }
        act(DayAction.Choose(on, l.draft, l.draftAt))
    }

    override fun startNow() {
        val l = local.value
        if (l.draft.isBlank()) return
        val on = if (l.changing) date else today.value
        local.update { Local(fetched = it.fetched, problem = it.problem) }
        viewModelScope.launch {
            days.act(DayAction.Choose(on, l.draft, When.AnyTime))
            days.act(DayAction.Start(on))
        }
    }

    override fun change() {
        val d = state.value.day ?: return
        if (d.status != Status.Set) return
        local.update { it.copy(changing = true, askingWhen = false, draft = d.target, draftAt = d.at) }
    }

    override fun begin() {
        local.update { it.copy(away = false) }
        act(DayAction.Start(date))
    }

    override fun leaveSession() = local.update { it.copy(away = true) }

    override fun openSession() = local.update { it.copy(away = false) }

    override fun pause() = act(DayAction.Pause(date))

    override fun finish() = act(DayAction.Finish(date))


    override fun setLine(text: String) = local.update { it.copy(lineDraft = text.replace('\n', ' ').take(MAX_LINE_LENGTH)) }

    override fun keepLine() {
        val line = local.value.lineDraft
        if (line.isBlank()) return
        local.update { it.copy(lineDraft = "", editingLine = false) }
        act(DayAction.WriteLine(date, line))
    }

    override fun skipLine() {
        val on = date
        if (local.value.editingLine) {
            local.update { it.copy(editingLine = false, lineDraft = "") }
            return
        }
        viewModelScope.launch { preferences.skipLine(on) }
    }

    override fun editLine() {
        val d = state.value.day ?: return
        local.update { it.copy(editingLine = true, lineDraft = d.line) }
    }

    override fun tick() {
        today.value = LocalDate.now(clock)
        viewModelScope.launch { days.settle() }
    }

    override fun refresh() {
        viewModelScope.launch {
            days.settle()
            val outcome = days.refresh()
            local.update { it.copy(fetched = true, problem = outcome.takeUnless { o -> o is Outcome.Done || o is Outcome.SignedOut }) }
        }
    }
}
