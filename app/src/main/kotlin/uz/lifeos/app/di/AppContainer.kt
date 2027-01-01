package uz.lifeos.app.di

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import uz.lifeos.app.data.backup.BackupManager
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.data.repo.DataDoctor
import uz.lifeos.app.data.repo.DebtRepository
import uz.lifeos.app.data.repo.DomainEvents
import uz.lifeos.app.data.repo.LedgerRepository
import uz.lifeos.app.data.repo.PlanRepository
import uz.lifeos.app.data.repo.SalaryRepository
import uz.lifeos.app.data.repo.SettingsRepository
import uz.lifeos.app.data.repo.TimeRepository
import uz.lifeos.app.domain.Clock
import uz.lifeos.app.update.Updater
import uz.lifeos.engine.nlp.CaptureParser

enum class StartupState { CHECKING, READY, DB_NEWER }

/**
 * Qo'lda DI konteyneri. (L6 dagi Hilt o'rniga — ishlab chiqish muhitida Android build'ni tekshirib bo'lmagani uchun
 * annotation processing xavfini kamaytirish maqsadida; docs/STATUS.md.)
 * Hamma narsa lazy: Application.onCreate yengil qoladi (26.2).
 */
class AppContainer(val context: Context, val clock: Clock = Clock.System) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val events = DomainEvents()
    val startup = MutableStateFlow(StartupState.CHECKING)
    val startupState: StateFlow<StartupState> get() = startup

    val db: LifeOsDatabase by lazy { LifeOsDatabase.build(context) }
    val settings by lazy { SettingsRepository(context) }
    val ledger by lazy { LedgerRepository(db, clock, events) }
    val debts by lazy { DebtRepository(db, ledger, clock, events) }
    val salary by lazy { SalaryRepository(db, ledger, clock, events) }
    val time by lazy { TimeRepository(db, clock, events) }
    val plan by lazy { PlanRepository(db, clock, events) }
    val doctor by lazy { DataDoctor(db, time, clock) }
    val backup by lazy { BackupManager(context, db) }
    val captureParser by lazy { CaptureParser() }
    val updater by lazy { Updater(context, appScope, settings) { backup } }

    /** Vidjet yoki bildirishnomadan kelgan manzil (ekran ochilgach bir marta ishlatiladi). */
    val openRoute = MutableStateFlow<String?>(null)
}
