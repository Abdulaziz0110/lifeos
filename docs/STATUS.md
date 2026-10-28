# LIFE OS — STATUS (halol hisobot)

Sana: 2026-10-28 · Loyiha versiyasi: 1.0 (DB sxema v1, backup formatVersion 1)

## 0. Ishlab chiqish muhiti (nima bor edi, nima yo'q edi)

| Vosita | Holat |
|---|---|
| Fayl yaratish, bash, zip | ✅ bor |
| JDK | ✅ OpenJDK 21 |
| Kotlin kompilyatori | ✅ kotlinc 2.1.0 (GitHub releases'dan) |
| Gradle | ⚠️ 8.14.3 bor, lekin **Maven Central / Google Maven / Gradle Plugin Portal bloklangan (HTTP 403)** — hech qanday bog'liqlikni yuklab bo'lmadi |
| Android SDK | ❌ yo'q (dl.google.com bloklangan) |
| Emulyator / qurilma | ❌ yo'q |

**Natija:** `./gradlew assembleDebug` bu muhitda **ishga tushirilmadi**. Android qismi birinchi marta GitHub Actions'da kompilyatsiya qilinadi.

## 1. VERIFIED (haqiqatan ishga tushirib tekshirilgan)

| Nima | Qanday | Natija |
|---|---|---|
| `:core:engine` — Money, MoneyParser/Format, Formula (parser+evaluator+16 tayyor formula), Recurrence, TimeProjector, SessionSplitter, AmbiguityResolver, SalaryEngine, AllowanceEngine, DebtMath, RobustStats/Anomaly, Cashflow (Safe-to-Spend, Runway), AutomationEvaluator, CaptureParser (uz/ru/en) | `kotlinc 2.1.0` bilan kompilyatsiya + 55 ta test, o'zim yozgan JUnit-mos runner orqali (Gradle emas) | **55/55 o'tdi** |
| `BackupCrypto` (AES-256-GCM, PBKDF2, bo'laklab, qisqartirishni aniqlash) | kotlinc + 2 test (0 B … 3 MiB, noto'g'ri parol, qisqartirilgan/buzilgan fayl) | **o'tdi** |
| `ArchitectureRulesTest` (INTERNET yo'q, allowBackup=false, taqiqlangan ruxsatlar yo'q, domain'da android import yo'q, entity'larda Double/Float yo'q, qattiq yozilgan `Text("...")` yo'q, `!!`/`runBlocking` yo'q, uz/ru/en kalitlar bir xil) | kotlinc + runner | **6/6 o'tdi** |
| Lokalizatsiya | `tools/gen_strings.py`: 490 kalit × 3 til, ishlatilgan = mavjud, argumentlar soni tillar bo'yicha bir xil | **o'tdi** |
| XML resurslar va manifest | `xmllint --noout` | **to'g'ri** |
| `android-build.yml` | YAML parse + `actionlint 1.7.7` | **xatosiz** |

> Eslatma: testlar Gradle orqali emas, kotlinc + stub runner bilan ishga tushirildi. Gradle'da (`:core:engine:test`) xuddi shu test fayllari JUnit4 bilan ishlaydi.

## 2. IMPLEMENTED-UNVERIFIED (kod yozilgan, bu muhitda kompilyatsiya/ishga tushirilmagan)

**Android ilova (`:app`) to'liq shu toifada.** Har bir ko'rinadigan tugma haqiqiy amalga ulangan.

- **Pul:** hisoblar (yaratish, tahrir, arxiv, asosiy hisob, oxirgi 4 raqam), tranzaksiyalar (chiqim, kirim, qaytarim, o'tkazma — valyutalararo kurs bilan, komissiya alohida chiqim), summa maydonida ifoda (`25000+3000`), dublikat ogohlantirishi, void/unvoid + Undo, oylik kirim/chiqim/sof + o'tgan oy bilan solishtirish, kategoriyalar bo'yicha, haqiqiy balans bilan solishtirish (ADJUSTMENT), presetlar, CSV eksport.
- **Maosh:** ish joylari, shartnoma tarixi (`effectiveFrom`), davr snapshot'lari (UNIQUE), holatlar (SCHEDULED/DUE/PARTIAL/RECEIVED/OVERDUE/SKIPPED), "To'liq keldi" (idempotent), qisman/avans/bonus, davrni o'tkazish, maosh kuni bildirishnomasi (amal tugmasi bilan).
- **Yo'lkira:** qoida (har ish kuni / qo'lda / ish sessiyasi bo'lsa), kunlik accrual (UNIQUE), Today'dagi "Ha/Yo'q" chip, "To'langan deb belgilash" → bitta INCOME.
- **Qarzlar:** berdim/oldim, hisobli yoki hisobsiz, to'lov (ortiqcha to'lov: rad yoki teskari qarz), kechirish, tuzatish, muddat, shaxs bo'yicha sof balans, eslatma matni (ACTION_SEND).
- **Vaqt:** event log + projection, START/SWITCH/STOP/PAUSE/RESUME, noaniq STOP hal qiluvchi (N05), o'tgan vaqt (BACKFILL), Undo, yarim tun bo'linishi, kunlik taqsimot, doimiy bildirishnoma (chronometer + To'xtatish/Pauza), unutilgan timer eslatmasi (hech qachon jimgina yopmaydi), faoliyat qo'shish/arxivlash.
- **Bugun:** Safe-to-Spend (N01), "pul qachon tugaydi" sanasi (N02, faqat matn), Radar (N24: kechikkan qarz, maosh, uzoq timer), bugungi pul, vazifalar, odatlar.
- **Quick Capture (N03):** matn → draft chip'lar (tur/summa/hisob/kategoriya/sana/shaxs) → saqlash → Undo.
- **Reja:** vazifalar (bugun/ertaga/muddatsiz, kechiktirish, o'chirish+Undo), odatlar (skip bilan "adolatli" streak, haftalik maqsad, 12 haftalik heatmap).
- **Formulalar:** 16 tayyor + foydalanuvchi formulalari, jonli kalkulyator (BigDecimal).
- **Zaxira/Tiklash:** `.lifeosbak` (ZIP + manifest + sha256), ixtiyoriy AES-256-GCM shifr, to'liq dry-run validatsiya, pre-restore nusxa, bitta tranzaksiyada almashtirish, zip-slip himoyasi.
- **Data Doctor**, **Sozlamalar** (til, mavzu, asosiy valyuta, FLAG_SECURE default yoqilgan, summalarni yashirish, zaxira summa, bildirishnoma holati, OEM batareya yo'riqnomasi), **Onboarding** (4 qadam).
- **Widget/tezkor kirish:** Quick Actions (Glance: Ish ▶/■, 2 preset, + Chiqim), Joriy faoliyat (RemoteViews + Chronometer), Quick Settings "Ish" tile, 3 statik shortcut, dialog-mavzuli `QuickEntryActivity`.
- **Fon:** WorkManager kunlik ish + watchdog, BOOT/PACKAGE_REPLACED/TIMEZONE/TIME_SET qabul qiluvchi.
- **Robolectric testlar** (`LedgerRepositoryTest`, `DomainFlowsTest`) — yozilgan, **ishga tushirilmagan**.

## 3. NOT-IMPLEMENTED (UI'da ko'rsatilmaydi)

| Bo'lim | Sabab |
|---|---|
| Kalendar, eslatma/alarm (14-bo'lim), vazifa vaqtida bildirishnoma | Hajm; alarm ruxsatlari ham e'lon qilinmagan |
| Takroriy tranzaksiyalar (10.5) | Faqat `RecurrenceEngine` (testlangan); UI/generator yo'q |
| Byudjet, konvert (N17), maqsadlar (F23, N18), What-If (F24, N20) | Hajm |
| Heatmap (F07), Insights/anomaliya UI (F08, N08, F30), takroriy "oqish" (N09) | Statistika dvigateli bor (testlangan), UI yo'q |
| Avtomatlashtirish qoidalari UI, dry-run UI (F18, N13) | Faqat `AutomationEvaluator` (testlangan) |
| Global qidiruv (F20), teglar (F21), loyihalar (F22), eslatmalar/notes (N22) | Hajm |
| Kun/hafta/oy sharhi ekranlari (F14–F16), Day Replay (N14), vaqt byudjeti (F13, N16), Time-to-Money (F25, N06) | Hajm |
| Import (CSV/XLSX), bank bildirishnomalarini o'qish | Hajm (eksport bor) |
| Ilova qulfi (biometrik/PIN), DB shifrlash (SQLCipher) | Hajm; DB shifrlangan deb da'vo qilinmaydi |
| Valyuta kurs jurnali (N19), ovoz (N04), chek OCR (N07), va'da kuzatuvchi (N11), formula-bog'langan maydonlar (N12), energiya bahosi (N15), odat avto-baholash (N21), planner autopilot (N25), deep link/broadcast (N26) | Hajm |
| Widget'lar W2, W3, W5–W8; dinamik shortcut'lar; Dashboard tahriri (F29); Trash/Audit ekrani (audit_log yoziladi, ekran yo'q) | Hajm |
| Baseline Profile, Macrobenchmark, instrumented testlar, MigrationTestHelper | v1 da migratsiya yo'q; emulyator yo'q |

## 4. Spetsifikatsiyadan ongli chetlanishlar

1. **DI:** Hilt o'rniga qo'lda `AppContainer` (L6). Sabab: Android build'ni bu yerda tekshirib bo'lmadi; annotation processing xatolari xavfini kamaytirish. Hilt'ga o'tish — keyingi bosqich.
2. **Navigatsiya:** type-safe emas, string marshrutlar.
3. **Qatlamlar:** use-case'lar repozitoriylar ichida; UI ba'zi `data` turlarini (entity/row) bevosita ishlatadi. `domain` paketi toza (test bilan majburlangan).
4. **Balans:** keshlangan emas — har safar SQL `SUM` (indeks bilan). Data Doctor kesh solishtirish o'rniga posting yaxlitligini tekshiradi.
5. **Hodisalar:** outbox jadvali yo'q; hodisa commit'dan keyin `SharedFlow` orqali nashr etiladi.
6. **Room sxema JSON** (`app/schemas/`) birinchi CI build'da yaratiladi va `reports-*` artifact'ga qo'shiladi — repo'ga qo'shib qo'ying.
7. **Valyuta:** UZS ham 2 kasr (tiyin) bilan saqlanadi; ko'rsatishda `.00` yashiriladi.

## 5. Bog'liqlik versiyalari — **UNVERIFIED**

Tarmoq yopiq bo'lgani uchun Maven'dan tasdiqlanmadi. 2024-oxiri/2025-boshidagi o'zaro mos barqaror to'plam tanlandi (`gradle/libs.versions.toml`):
Gradle 8.11.1 · AGP 8.7.3 · Kotlin 2.1.0 · KSP 2.1.0-1.0.29 · Compose BOM 2024.12.01 · Room 2.6.1 · WorkManager 2.10.0 · Glance 1.1.1 · Navigation 2.8.5 · Lifecycle 2.8.7 · DataStore 1.1.1 · AppCompat 1.7.0 · Robolectric 4.14.1 · compileSdk/targetSdk 35, minSdk 26, JDK 17.

**Build xato bersa:** Actions → xato run → `reports-…` artifact (build.log) ni yuboring. Ko'pincha tuzatish faqat `libs.versions.toml` dagi bitta qator yoki bitta faylda bo'ladi.
