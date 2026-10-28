# Arxitektura

## Modullar
- `:core:engine` — sof Kotlin/JVM (stdlib + java.math/java.time). Money, Formula, Recurrence, Time (event projector), Salary/Allowance, Debt, Stats, Cashflow, Automation, NLP (Capture). Android'ga bog'liq emas, tez JVM testlar.
- `:app` — Android: Compose + Material 3, Room, WorkManager, DataStore, Glance.

## `:app` paketlari
```
uz.lifeos.app
├─ LifeOsApp, MainActivity, QuickEntryActivity
├─ di/AppContainer            qo'lda DI (lazy)
├─ domain/                    toza modellar (android import yo'q — test bilan)
├─ data/db                    Room entity, DAO, LifeOsDatabase (v1)
├─ data/repo                  Ledger, Salary, Debt, Time, Plan, Settings, DataDoctor, DomainEvents
├─ data/backup                BackupManager (.lifeosbak), BackupCrypto (AES-GCM)
├─ core/ui                    tema (7-bo'lim ranglari), komponentlar, kiritish maydonlari
├─ feature/<modul>            ekran + ViewModel
├─ widget/                    Glance QuickWidget, RemoteViews TimerWidget, QS tile
└─ work/                      bildirishnomalar, ActionReceiver, WorkManager ishlari, tizim qabul qiluvchilari
```

## Oqimlar
- **Yozish:** UI → ViewModel → Repository (`db.withTransaction`) → commit → `DomainEvents.publish` → LifeOsApp effektlari (widget yangilash, bildirishnoma, yo'lkira accrual).
- **O'qish:** Room `Flow` → `combine` → `stateIn(WhileSubscribed)` → Compose.
- **Vaqt:** `time_events` append-only. Jonli hodisa: joriy sessiya boshidan beri qayta loyihalanadi; tahrir/backfill/undo — to'liq `rebuild()` (deterministik, test bilan solishtiriladi).
- **Fon:** `DailyWorker` (12 soat) + ilova ochilganda watchdog; `ForgottenTimerWorker` (faoliyat chegarasi); `SystemEventsReceiver` (boot, yangilanish, vaqt zonasi).

## Yangi modul qo'shish
1. Entity + DAO → `LifeOsDatabase` (versiya +1, `Migration(n, n+1)` qo'lda SQL, test).
2. `LifeOsDatabase.TABLES_IN_ORDER` ga jadval (backup avtomatik oladi).
3. Repository (`withTransaction`, `DomainEvents`).
4. `feature/<modul>` ekran + `Routes` + "Ko'proq" ro'yxati.
5. `tools/strings_source.py` ga uz/ru/en matnlar → `python3 tools/gen_strings.py`.
6. Test + `REQ-*` belgisi → `python3 tools/trace.py`.
