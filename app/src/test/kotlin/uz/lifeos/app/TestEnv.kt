package uz.lifeos.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.data.repo.DebtRepository
import uz.lifeos.app.data.repo.DomainEvents
import uz.lifeos.app.data.repo.LedgerRepository
import uz.lifeos.app.data.repo.PlanRepository
import uz.lifeos.app.data.repo.SalaryRepository
import uz.lifeos.app.data.repo.TimeRepository
import uz.lifeos.app.data.Seeder
import uz.lifeos.app.domain.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.Executors

/** Sinov uchun boshqariladigan soat. */
class FakeClock(var now: Long, private val z: ZoneId = ZoneId.of("Asia/Tashkent")) : Clock {
    override fun nowMs(): Long = now
    override fun zone(): ZoneId = z
    fun set(iso: String) { now = LocalDateTime.parse(iso).atZone(z).toInstant().toEpochMilli() }
    fun advanceMinutes(m: Long) { now += m * 60_000L }
}

/** In-memory Room + repozitoriylar (Robolectric). */
class TestEnv(startIso: String = "2026-10-28T09:00") {
    val context: Context = ApplicationProvider.getApplicationContext()
    val clock = FakeClock(0L).also { it.set(startIso) }
    val events = DomainEvents()
    val db: LifeOsDatabase = Room.inMemoryDatabaseBuilder(context, LifeOsDatabase::class.java)
        .setTransactionExecutor(Executors.newSingleThreadExecutor())
        .setQueryExecutor(Executors.newSingleThreadExecutor())
        .build()
    val ledger = LedgerRepository(db, clock, events)
    val debts = DebtRepository(db, ledger, clock, events)
    val salary = SalaryRepository(db, ledger, clock, events)
    val time = TimeRepository(db, clock, events)
    val plan = PlanRepository(db, clock, events)

    suspend fun seed() = Seeder.seedIfEmpty(context, db)

    fun close() = db.close()
}
