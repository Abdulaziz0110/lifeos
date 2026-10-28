package uz.lifeos.app.data.repo

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Modullar orasidagi hodisalar (4.3). Commit'dan keyin nashr etiladi. */
sealed interface DomainEvent {
    object TransactionsChanged : DomainEvent
    data class SessionClosed(val activityId: Long, val startMs: Long, val endMs: Long) : DomainEvent
    data class TimeChanged(val running: Boolean) : DomainEvent
    object TasksChanged : DomainEvent
    object DebtsChanged : DomainEvent
    object SalaryChanged : DomainEvent
    object DataRestored : DomainEvent
}

class DomainEvents {
    private val flow = MutableSharedFlow<DomainEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<DomainEvent> = flow.asSharedFlow()

    fun publish(e: DomainEvent) {
        flow.tryEmit(e)
    }
}
