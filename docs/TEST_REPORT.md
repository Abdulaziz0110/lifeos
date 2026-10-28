# TEST_REPORT

Sana: 2026-10-28. **Faqat haqiqatan ishga tushirilganlar yozilgan.**

## Muhit
OpenJDK 21, Kotlin 2.1.0 (`kotlinc`). Gradle bog'liqliklari va Android SDK yuklab bo'lmadi (tarmoq 403) — shuning uchun testlar Gradle orqali emas, `kotlinc` bilan kompilyatsiya qilinib, oddiy JUnit-mos runner (`@org.junit.Test` metodlarini reflection bilan chaqiradi) orqali ishga tushirildi.

## `:core:engine` — 55/55 o'tdi
```
PASS MoneyTest.addition_and_currency_mismatch
PASS MoneyTest.format_uzs_hides_zero_fraction_and_uses_nbsp
PASS MoneyTest.overflow_is_rejected_not_corrupted
PASS MoneyTest.parser_flags_ambiguous_grouping
PASS MoneyTest.parser_handles_many_formats
PASS MoneyTest.req_fin_06_decimal_round_trip_is_lossless
PASS MoneyTest.times_rounds_half_up_only_at_end
PASS FormulaTest.data_functions_via_context
PASS FormulaTest.errors_are_typed
PASS FormulaTest.functions_and_logic
PASS FormulaTest.precedence_and_power
PASS FormulaTest.req_frm_01_builtin_library_values
PASS FormulaTest.req_frm_02_decimal_precision
PASS FormulaTest.req_frm_03_division_by_zero_is_error_not_crash
PASS FormulaTest.req_frm_06_large_formula_is_fast_and_limited
PASS FormulaTest.variables_are_listed_in_order
PASS RecurrenceTest.nth_weekday_and_last_weekday
PASS RecurrenceTest.property_next_is_strictly_after_and_monotonic
PASS RecurrenceTest.req_cal_04_monthly_31st_in_short_months
PASS RecurrenceTest.req_cal_05_exdate_does_not_shift_others_and_count_until
PASS RecurrenceTest.t03_leap_year_yearly_rule
PASS RecurrenceTest.weekly_by_days_and_interval
PASS TimeEngineTest.ambiguity_proposals_include_last_event_and_usual_start
PASS TimeEngineTest.pause_resume_excludes_pause
PASS TimeEngineTest.req_time_01_rest_15_to_16_is_60_minutes
PASS TimeEngineTest.req_time_02_cross_midnight_split
PASS TimeEngineTest.req_time_03_dst_days_are_23_and_25_hours
PASS TimeEngineTest.req_time_04_stop_while_idle_is_anomaly_never_silent
PASS TimeEngineTest.req_time_05_rebuild_is_deterministic_regardless_of_input_order
PASS TimeEngineTest.req_time_07_undo_and_backfill_trim
PASS TimeEngineTest.switch_closes_previous_in_one_tap
PASS SalaryDebtTest.allowance_eligibility
PASS SalaryDebtTest.req_debt_01_partial_repayments_sum_exactly
PASS SalaryDebtTest.req_debt_05_overpayment_detected_and_net_balance
PASS SalaryDebtTest.req_sal_01_pay_day_31_in_february_and_business_day
PASS SalaryDebtTest.t02_year_boundary_period_keys
PASS SalaryDebtTest.t04_contract_change_applies_from_next_period_and_old_periods_unchanged
PASS SalaryDebtTest.t05_partial_advance_and_remaining
PASS CaptureParserTest.ambiguous_and_missing_amount_warnings
PASS CaptureParserTest.debt_lent_with_dollars_and_person
PASS CaptureParserTest.debt_with_dative_suffix_and_uzs
PASS CaptureParserTest.f01_taxi_expense
PASS CaptureParserTest.income_salary
PASS CaptureParserTest.russian_and_english
PASS CaptureParserTest.task_with_tomorrow_and_time
PASS CaptureParserTest.unknown_text_is_note_with_guess_flag
PASS CaptureParserTest.user_lexicon_overrides
PASS CaptureParserTest.weekday_moves_to_next_occurrence
PASS CaptureParserTest.work_stop_and_start
PASS MiscEngineTest.n01_deficit_and_unknown_income_horizon
PASS MiscEngineTest.n01_safe_to_spend_example_from_spec
PASS MiscEngineTest.n02_runway_finds_first_negative_day
PASS MiscEngineTest.req_auto_03_backtest_has_no_side_effects_and_counts
PASS MiscEngineTest.req_auto_loop_duplicate_throttle_condition
PASS MiscEngineTest.robust_stats
TOTAL pass=55 fail=0
```

## `:app` JVM testlari (Android'siz qism) — 8/8 o'tdi
```
PASS ArchitectureRulesTest.i18n_all_locales_have_same_keys
PASS ArchitectureRulesTest.money_is_never_float_or_double_in_entities
PASS ArchitectureRulesTest.no_double_bang_and_no_run_blocking_in_main
PASS ArchitectureRulesTest.no_hardcoded_ui_text_literals
PASS ArchitectureRulesTest.req_sec_01_manifest_has_no_internet_and_backup_disabled
PASS ArchitectureRulesTest.t29_domain_does_not_depend_on_android
PASS BackupCryptoTest.round_trip_various_sizes
PASS BackupCryptoTest.wrong_password_and_truncation_fail
TOTAL pass=8 fail=0
```

## Ishga tushirilmagan
| Test | Sabab |
|---|---|
| `LedgerRepositoryTest` (9), `DomainFlowsTest` (6) — Robolectric + Room in-memory | Android SDK / Maven yo'q. CI'da `:app:testDebugUnitTest` bilan ishga tushadi |
| `:app:lintDebug`, `assembleDebug`, `assembleRelease` | Xuddi shu sabab |
| Qurilmadagi qo'l testlari (widget, qayta yuklash, bildirishnoma ruxsati, OEM batareya) | Qurilma/emulyator yo'q |
| Unumdorlik (PERF-01..08) | O'lchanmagan |

## Qo'lda tekshirish ro'yxati (birinchi o'rnatishdan keyin)
1. Onboarding → hisob yaratish → Bugun ekranida "Mavjud pul".
2. `+` → "taksi 25 ming" → Saqlash → Bekor qilish ishlaydi.
3. Vaqt → Ish → 1 daqiqa → To'xtatish; bildirishnomada timer ko'rinadi.
4. Hech narsa ishlamay turib "ish tugadi" → aniqlashtirish oynasi chiqadi.
5. Widget'larni qo'shish → "▶ Ish" ilovani ochmasdan ishlaydi.
6. Telefonni qayta yuklash → ishlayotgan faoliyat va bildirishnoma tiklanadi.
7. Zaxira (parol bilan) → Tiklash → noto'g'ri parol aniq xato beradi.
