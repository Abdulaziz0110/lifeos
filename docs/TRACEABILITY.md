# TRACEABILITY (avtomatik: `python3 tools/trace.py`)

Holat: **COVERED** — kodda va testda; **CODE-ONLY** — testsiz; **UNCOVERED** — topilmadi (amalga oshirilmagan yoki belgilanmagan).

| ID | Kod | Test | Holat |
|---|---|---|---|
| REQ-FIN-01 | LedgerRepository.kt, Money.kt | LedgerRepositoryTest.kt | COVERED |
| REQ-FIN-02 | LedgerRepository.kt | LedgerRepositoryTest.kt | COVERED |
| REQ-FIN-03 | LedgerRepository.kt, Models.kt | LedgerRepositoryTest.kt | COVERED |
| REQ-FIN-04 | LedgerRepository.kt, Models.kt | LedgerRepositoryTest.kt | COVERED |
| REQ-FIN-05 | LedgerRepository.kt | — | CODE-ONLY |
| REQ-FIN-06 | LedgerRepository.kt, Money.kt, MoneyParser.kt | MoneyTest.kt | COVERED |
| REQ-SAL-01 | SalaryEngine.kt, SalaryRepository.kt | SalaryDebtTest.kt | COVERED |
| REQ-SAL-02 | SalaryEngine.kt, SalaryRepository.kt | — | CODE-ONLY |
| REQ-SAL-03 | SalaryEngine.kt, SalaryRepository.kt | — | CODE-ONLY |
| REQ-SAL-04 | SalaryEngine.kt, SalaryRepository.kt | DomainFlowsTest.kt | COVERED |
| REQ-SAL-05 | SalaryEngine.kt, SalaryRepository.kt | — | CODE-ONLY |
| REQ-SAL-06 | SalaryEngine.kt, SalaryRepository.kt | — | CODE-ONLY |
| REQ-SAL-07 | SalaryEngine.kt, SalaryRepository.kt | — | CODE-ONLY |
| REQ-DEBT-01 | DebtMath.kt | SalaryDebtTest.kt | COVERED |
| REQ-DEBT-02 | DebtRepository.kt | — | CODE-ONLY |
| REQ-DEBT-03 | DebtRepository.kt | — | CODE-ONLY |
| REQ-DEBT-04 | DebtMath.kt, DebtRepository.kt | — | CODE-ONLY |
| REQ-DEBT-05 | DebtMath.kt, DebtRepository.kt | SalaryDebtTest.kt | COVERED |
| REQ-DEBT-06 | — | — | UNCOVERED |
| REQ-DEBT-07 | — | — | UNCOVERED |
| REQ-TIME-01 | TimeEngine.kt, TimeRepository.kt | TimeEngineTest.kt | COVERED |
| REQ-TIME-02 | TimeEngine.kt, TimeRepository.kt | TimeEngineTest.kt | COVERED |
| REQ-TIME-03 | TimeEngine.kt, TimeRepository.kt | TimeEngineTest.kt | COVERED |
| REQ-TIME-04 | Notifications.kt, TimeRepository.kt | TimeEngineTest.kt | COVERED |
| REQ-TIME-05 | TimeEngine.kt, TimeRepository.kt | DomainFlowsTest.kt, TimeEngineTest.kt | COVERED |
| REQ-TIME-06 | TimeRepository.kt | — | CODE-ONLY |
| REQ-TIME-07 | TimeEngine.kt, TimeRepository.kt | TimeEngineTest.kt | COVERED |
| REQ-TIME-08 | TimeRepository.kt | — | CODE-ONLY |
| REQ-CAL-01 | — | — | UNCOVERED |
| REQ-CAL-02 | — | — | UNCOVERED |
| REQ-CAL-03 | — | — | UNCOVERED |
| REQ-CAL-04 | Recurrence.kt | RecurrenceTest.kt | COVERED |
| REQ-CAL-05 | Recurrence.kt | RecurrenceTest.kt | COVERED |
| REQ-CAL-06 | — | — | UNCOVERED |
| REQ-WGT-01 | ActionReceiver.kt, QuickWidget.kt | — | CODE-ONLY |
| REQ-WGT-02 | — | — | UNCOVERED |
| REQ-WGT-03 | — | — | UNCOVERED |
| REQ-WGT-04 | — | — | UNCOVERED |
| REQ-WGT-05 | — | — | UNCOVERED |
| REQ-WGT-06 | QuickWidget.kt | — | CODE-ONLY |
| REQ-AUTO-01 | Automation.kt | — | CODE-ONLY |
| REQ-AUTO-02 | Automation.kt | — | CODE-ONLY |
| REQ-AUTO-03 | Automation.kt | MiscEngineTest.kt | COVERED |
| REQ-AUTO-04 | — | — | UNCOVERED |
| REQ-AUTO-05 | — | — | UNCOVERED |
| REQ-FRM-01 | Ast.kt, BuiltinFormulas.kt, Evaluator.kt, Parser.kt | FormulaTest.kt | COVERED |
| REQ-FRM-02 | Evaluator.kt | FormulaTest.kt | COVERED |
| REQ-FRM-03 | Ast.kt, Evaluator.kt | FormulaTest.kt | COVERED |
| REQ-FRM-04 | — | — | UNCOVERED |
| REQ-FRM-05 | — | — | UNCOVERED |
| REQ-FRM-06 | — | FormulaTest.kt | TEST-ONLY |
| REQ-SEC-01 | — | ArchitectureRulesTest.kt | TEST-ONLY |
| REQ-SEC-02 | — | — | UNCOVERED |
| REQ-SEC-03 | — | — | UNCOVERED |
| REQ-SEC-04 | — | — | UNCOVERED |
| REQ-SEC-05 | BackupManager.kt | — | CODE-ONLY |
| REQ-BAK-01 | BackupManager.kt | DomainFlowsTest.kt | COVERED |
| REQ-BAK-02 | BackupManager.kt | DomainFlowsTest.kt | COVERED |
| REQ-BAK-03 | BackupManager.kt | BackupCryptoTest.kt | COVERED |
| REQ-BAK-04 | BackupManager.kt | — | CODE-ONLY |
| REQ-BAK-05 | BackupManager.kt | — | CODE-ONLY |
| REQ-BAK-06 | — | — | UNCOVERED |
| REQ-UX-01 | — | — | UNCOVERED |
| REQ-UX-02 | — | — | UNCOVERED |
| REQ-UX-03 | — | — | UNCOVERED |
| REQ-UX-04 | — | — | UNCOVERED |
| REQ-UX-05 | — | — | UNCOVERED |
| REQ-UX-06 | — | — | UNCOVERED |
| REQ-UX-07 | — | — | UNCOVERED |
| REQ-UX-08 | — | — | UNCOVERED |
| REQ-UX-09 | — | — | UNCOVERED |
| REQ-UX-10 | — | — | UNCOVERED |
| REQ-I18N-01 | — | — | UNCOVERED |
| REQ-I18N-02 | — | — | UNCOVERED |
| REQ-I18N-03 | — | — | UNCOVERED |
| REQ-I18N-04 | — | — | UNCOVERED |
| REQ-CI-01 | — | — | UNCOVERED |
| REQ-CI-02 | — | — | UNCOVERED |
| REQ-CI-03 | — | — | UNCOVERED |
| REQ-CI-04 | — | — | UNCOVERED |
| REQ-CI-05 | — | — | UNCOVERED |
| REQ-PERF-01 | — | — | UNCOVERED |
| REQ-PERF-02 | — | — | UNCOVERED |
| REQ-PERF-03 | — | — | UNCOVERED |
| REQ-PERF-04 | — | — | UNCOVERED |
| REQ-PERF-05 | — | — | UNCOVERED |
| REQ-PERF-06 | — | — | UNCOVERED |
| REQ-PERF-07 | — | — | UNCOVERED |
| REQ-PERF-08 | — | — | UNCOVERED |
| REQ-DATA-01 | — | — | UNCOVERED |
| REQ-DATA-02 | — | — | UNCOVERED |
| REQ-DATA-03 | — | — | UNCOVERED |
| REQ-DATA-04 | — | — | UNCOVERED |
| REQ-DATA-05 | — | — | UNCOVERED |
| REQ-DATA-06 | — | — | UNCOVERED |
| F01 | CaptureParser.kt | CaptureParserTest.kt | COVERED |
| F02 | — | — | UNCOVERED |
| F03 | — | — | UNCOVERED |
| F04 | SalaryEngine.kt | — | CODE-ONLY |
| F05 | SalaryEngine.kt | — | CODE-ONLY |
| F06 | LedgerRepository.kt | — | CODE-ONLY |
| F07 | — | — | UNCOVERED |
| F08 | Stats.kt | — | CODE-ONLY |
| F09 | — | — | UNCOVERED |
| F10 | DebtsScreen.kt | — | CODE-ONLY |
| F11 | MoneyScreen.kt | — | CODE-ONLY |
| F12 | — | — | UNCOVERED |
| F13 | — | — | UNCOVERED |
| F14 | — | — | UNCOVERED |
| F15 | — | — | UNCOVERED |
| F16 | MoneyScreen.kt | — | CODE-ONLY |
| F17 | PlanRepository.kt | — | CODE-ONLY |
| F18 | — | — | UNCOVERED |
| F19 | — | — | UNCOVERED |
| F20 | — | — | UNCOVERED |
| F21 | — | — | UNCOVERED |
| F22 | — | — | UNCOVERED |
| F23 | — | — | UNCOVERED |
| F24 | — | — | UNCOVERED |
| F25 | — | — | UNCOVERED |
| F26 | — | — | UNCOVERED |
| F27 | — | — | UNCOVERED |
| F28 | — | — | UNCOVERED |
| F29 | — | — | UNCOVERED |
| F30 | — | — | UNCOVERED |
| N01 | Cashflow.kt | MiscEngineTest.kt | COVERED |
| N02 | Cashflow.kt | MiscEngineTest.kt | COVERED |
| N03 | CaptureParser.kt | — | CODE-ONLY |
| N04 | — | — | UNCOVERED |
| N05 | TimeEngine.kt | — | CODE-ONLY |
| N06 | — | — | UNCOVERED |
| N07 | — | — | UNCOVERED |
| N08 | Stats.kt | — | CODE-ONLY |
| N09 | — | — | UNCOVERED |
| N10 | — | — | UNCOVERED |
| N11 | — | — | UNCOVERED |
| N12 | — | — | UNCOVERED |
| N13 | Automation.kt | — | CODE-ONLY |
| N14 | — | — | UNCOVERED |
| N15 | — | — | UNCOVERED |
| N16 | — | — | UNCOVERED |
| N17 | — | — | UNCOVERED |
| N18 | — | — | UNCOVERED |
| N19 | — | — | UNCOVERED |
| N20 | — | — | UNCOVERED |
| N21 | — | — | UNCOVERED |
| N22 | — | — | UNCOVERED |
| N23 | — | — | UNCOVERED |
| N24 | — | — | UNCOVERED |
| N25 | — | — | UNCOVERED |
| N26 | — | — | UNCOVERED |

**Jami:** COVERED: 27, CODE-ONLY: 30, TEST-ONLY: 2, UNCOVERED: 92
