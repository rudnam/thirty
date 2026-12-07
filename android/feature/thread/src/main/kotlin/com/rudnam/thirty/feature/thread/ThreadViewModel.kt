package com.rudnam.thirty.feature.thread

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.thirty.core.data.DaysRepository
import com.rudnam.thirty.core.model.DayAction
import com.rudnam.thirty.core.model.ThreadMonth
import com.rudnam.thirty.core.model.thread
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

data class ThreadUiState(
    val today: LocalDate,
    val loading: Boolean = true,
    /** Newest month first. */
    val months: List<ThreadMonth> = emptyList(),
)

/** The days read back: the phone's copy, brought up to date from the server when the page opens. */
@HiltViewModel
class ThreadViewModel @Inject constructor(
    private val days: DaysRepository,
    private val clock: Clock,
) : ViewModel() {
    private val fetched = MutableStateFlow(false)

    val state: StateFlow<ThreadUiState> = combine(days.days, fetched) { list, done ->
        val today = LocalDate.now(clock)
        ThreadUiState(today, loading = list.isEmpty() && !done, months = thread(list, today))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThreadUiState(LocalDate.now(clock)))

    init {
        viewModelScope.launch {
            days.refresh()
            fetched.value = true
        }
    }

    fun saveLine(date: LocalDate, line: String) {
        viewModelScope.launch { days.act(DayAction.WriteLine(date, line)) }
    }
}
