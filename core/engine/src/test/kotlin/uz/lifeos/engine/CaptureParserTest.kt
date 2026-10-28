package uz.lifeos.engine

import org.junit.Test
import uz.lifeos.engine.nlp.CaptureParser
import uz.lifeos.engine.nlp.DraftKind
import uz.lifeos.engine.nlp.DraftWarning
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CaptureParserTest {
    private val today = LocalDate.parse("2026-10-28") // chorshanba
    private val p = CaptureParser()
    private fun amt(s: String) = BigDecimal(s)

    @Test
    fun f01_taxi_expense() {
        val d = p.parse("taksi 25 ming", today)
        assertEquals(DraftKind.EXPENSE, d.kind)
        assertEquals(0, amt("25000").compareTo(d.amount))
        assertEquals("transport", d.categoryKey)
        assertEquals(today, d.date)
        assertEquals("taksi", d.title)
        assertTrue(d.warnings.isEmpty())
    }

    @Test
    fun work_stop_and_start() {
        assertEquals(DraftKind.WORK_STOP, p.parse("ish tugadi", today).kind)
        assertEquals(DraftKind.WORK_START, p.parse("Ishni boshladim", today).kind)
        assertEquals(DraftKind.WORK_STOP, p.parse("закончил работу", today).kind)
        assertEquals(DraftKind.REST_START, p.parse("dam olish", today).kind)
    }

    @Test
    fun task_with_tomorrow_and_time() {
        val d = p.parse("ertaga 10:00 Aliga qo'ng'iroq", today)
        assertEquals(DraftKind.TASK, d.kind)
        assertEquals(today.plusDays(1), d.date)
        assertEquals(LocalTime.of(10, 0), d.time)
        assertNull(d.amount)
        assertEquals("Aliga qo'ng'iroq", d.title)
    }

    @Test
    fun debt_lent_with_dollars_and_person() {
        val d = p.parse("Valijon 300$ qarz berdim", today)
        assertEquals(DraftKind.DEBT_LENT, d.kind)
        assertEquals(0, amt("300").compareTo(d.amount))
        assertEquals("USD", d.currency)
        assertEquals("Valijon", d.personName)
    }

    @Test
    fun debt_with_dative_suffix_and_uzs() {
        val d = p.parse("Valijonga 300 000 so'm qarz berdim", today)
        assertEquals(DraftKind.DEBT_LENT, d.kind)
        assertEquals(0, amt("300000").compareTo(d.amount))
        assertEquals("UZS", d.currency)
        assertEquals("Valijon", d.personName)
    }

    @Test
    fun income_salary() {
        val d = p.parse("maosh keldi 5 mln", today)
        assertEquals(DraftKind.INCOME, d.kind)
        assertEquals(0, amt("5000000").compareTo(d.amount))
        assertEquals("salary", d.categoryKey)
    }

    @Test
    fun russian_and_english() {
        val r = p.parse("вчера такси 30 тыс", today)
        assertEquals(DraftKind.EXPENSE, r.kind)
        assertEquals(today.minusDays(1), r.date)
        assertEquals(0, amt("30000").compareTo(r.amount))
        assertEquals("transport", r.categoryKey)
        val e = p.parse("coffee 2.5$", today)
        assertEquals("food", e.categoryKey)
        assertEquals("USD", e.currency)
        assertEquals(0, amt("2.5").compareTo(e.amount))
    }

    @Test
    fun weekday_moves_to_next_occurrence() {
        val d = p.parse("juma kuni internet 120000", today)
        assertEquals(LocalDate.parse("2026-10-30"), d.date)
        assertEquals("communication", d.categoryKey)
    }

    @Test
    fun ambiguous_and_missing_amount_warnings() {
        assertTrue(DraftWarning.AMBIGUOUS_AMOUNT in p.parse("non 1,500", today).warnings)
        val d = p.parse("Ali qarz oldim", today)
        assertEquals(DraftKind.DEBT_BORROWED, d.kind)
        assertTrue(DraftWarning.NO_AMOUNT in d.warnings)
    }

    @Test
    fun user_lexicon_overrides() {
        val custom = CaptureParser(mapOf("shaurma" to "food"))
        assertEquals("food", custom.parse("shaurma 28000", today).categoryKey)
    }

    @Test
    fun unknown_text_is_note_with_guess_flag() {
        val d = p.parse("yangi g'oya: ilova uchun widget", today)
        assertEquals(DraftKind.NOTE, d.kind)
        assertTrue(DraftWarning.GUESSED_KIND in d.warnings)
    }
}
