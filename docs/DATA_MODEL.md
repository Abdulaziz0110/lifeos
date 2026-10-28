# Ma'lumotlar modeli (Room v1)

| Jadval | Asosiy ustunlar | Izoh |
|---|---|---|
| accounts | uuid, name, type, currency, liquid, last4, archived | balans — postinglardan |
| categories | uuid, name, kind, systemKey, colorHex | seed: 20 ta |
| transactions | uuid, type, status, localDate, atMs, zoneId, categoryId, idempotencyKey (UNIQUE), revision, voidedAtMs | o'chirilmaydi |
| postings | txId, accountId, amountMinor (±), currency, rate | FK RESTRICT |
| people, debts, debt_events | direction, principalMinor, dueLocalDate / type, amountMinor, txId | qoldiq — hodisalardan |
| employers, salary_contracts, salary_periods, salary_payments | effectiveFrom, payDay / UNIQUE(employerId, periodKey), expectedMinor (snapshot) / idempotencyKey (UNIQUE) | |
| allowance_rules, allowance_accruals | mode, amountMinor / UNIQUE(ruleId, localDate), status | |
| activities, time_events, time_sessions | type, maxExpectedMinutes / eventId (UNIQUE), type, atMs, endMs, undone / projection | |
| tasks, habits, habit_logs | status, dueLocalDate / UNIQUE(habitId, localDate) | |
| action_presets, formulas | | |
| audit_log, diagnostics_log, app_meta | | diagnostikada summa/ism yo'q |

Pul: `*Minor INTEGER` + `currency`. Kalendar sana: `yyyy-MM-dd` matn. Lahzalar: UTC ms + yozilgan paytdagi `zoneId`.
Migratsiya: `fallbackToDestructiveMigration` ishlatilmaydi; versiya ko'tarilganda ochishdan oldin `files/pre_migration/` ga nusxa (oxirgi 3 ta). Fayl versiyasi koddan yuqori bo'lsa ilova ochilmaydi va ma'lumotga tegmaydi.
