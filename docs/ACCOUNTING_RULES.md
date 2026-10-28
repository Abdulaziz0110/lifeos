# Moliyaviy hisob qoidalari (qisqa)

**Pul** — `Long` minor birlik (tiyin/sent) + valyuta kodi. Float/Double yo'q. Foiz, kurs, formula — `BigDecimal(DECIMAL128)`, yaxlitlash faqat oxirida (HALF_UP).

**Tranzaksiya = sarlavha + postinglar.** Balans = POSTED postinglar yig'indisi.

| Tur | Posting | Oylik kirim | Oylik chiqim |
|---|---|---|---|
| INCOME, SALARY_RECEIPT | +X | ✔ | — |
| EXPENSE | −X | — | ✔ |
| REFUND | +X | — | chiqimni kamaytiradi |
| TRANSFER | −X A, +Y B (kurs saqlanadi) | — | — (komissiya alohida EXPENSE) |
| ADJUSTMENT | ±X | — | — ("Tuzatishlar") |
| OPENING | ±X | — | — |
| DEBT_LEND / DEBT_BORROW / DEBT_REPAY_IN / DEBT_REPAY_OUT | ±X | — | — |

**Misol:** Valijonga 300 000 qarz berdim → hisob −300 000, oylik chiqim o'zgarmaydi, "menga qarzdor" +300 000. 100 000 qaytardi → hisob +100 000, oylik kirim o'zgarmaydi, qoldiq 200 000.

**Oy almashishi:** hech narsa nollanmaydi; oylik hisobot = doimiy jadvallar ustida `[1-kun, oxirgi kun]` filtri.

**Void:** qator saqlanadi, `status=VOIDED`, audit_log'ga yoziladi. Qarz tranzaksiyalari qarz sahifasidan (to'lov/tuzatish/kechirish) o'zgartiriladi.

**Dublikatdan himoya:** `idempotencyKey` (UNIQUE): maosh "to'liq" — `salary:{ish joyi}:{yyyy-MM}:FULL`; yo'lkira to'lovi; qo'lda kiritishda 2 daqiqa ichidagi bir xil summa — ogohlantirish.

**Maosh:** kutilgan summa davr yaratilganda snapshot; shartnoma o'zgarishi `effectiveFrom` dan keyingi (hali yaratilmagan) davrlarga ta'sir qiladi. Holat: SCHEDULED → DUE → PARTIAL/RECEIVED, muddat + 2 kun o'tsa OVERDUE. BONUS kutilgan summani qoplamaydi.

**Qarz qoldig'i** = asosiy + oshirish + foiz + tuzatish − to'lovlar − kechirilgan. Ortiqcha to'lov: rad yoki ortig'i teskari yo'nalishdagi yangi qarz.
