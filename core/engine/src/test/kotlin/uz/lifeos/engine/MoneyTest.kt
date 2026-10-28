package uz.lifeos.engine

import org.junit.Test
import uz.lifeos.engine.money.Money
import uz.lifeos.engine.money.MoneyFormat
import uz.lifeos.engine.money.MoneyParser
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class MoneyTest {

    @Test
    fun req_fin_06_decimal_round_trip_is_lossless() {
        val m = Money.fromDecimal(BigDecimal("12345.67"), "UZS")
        assertEquals(1234567L, m.minor)
        assertEquals(BigDecimal("12345.67"), m.toDecimal())
    }

    @Test
    fun addition_and_currency_mismatch() {
        val a = Money(100, "UZS") + Money(250, "UZS")
        assertEquals(350, a.minor)
        assertFailsWith<IllegalArgumentException> { Money(1, "UZS") + Money(1, "USD") }
    }

    @Test
    fun overflow_is_rejected_not_corrupted() {
        assertFailsWith<ArithmeticException> { Money(Long.MAX_VALUE, "UZS") + Money(1, "UZS") }
    }

    @Test
    fun times_rounds_half_up_only_at_end() {
        // yaxlitlash faqat oxirgi bosqichda: 1.00 × 2.345 = 2.345 → 2.35 (HALF_UP)
        val price = Money.fromDecimal(BigDecimal("333.335"), "USD", java.math.RoundingMode.DOWN) // 333.33
        assertEquals(33333, price.minor)
        val v = Money(0, "USD")
        assertEquals(0, v.times(BigDecimal("3")).minor)
        assertEquals(235, Money(100, "USD").times(BigDecimal("2.345")).minor)
        assertEquals(234, Money(100, "USD").times(BigDecimal("2.345"), java.math.RoundingMode.HALF_EVEN).minor)
    }

    @Test
    fun format_uzs_hides_zero_fraction_and_uses_nbsp() {
        val nb = MoneyFormat.NBSP
        assertEquals("1${nb}234${nb}567${nb}so'm", MoneyFormat.format(123456700, "UZS"))
        assertEquals("${MoneyFormat.MINUS}45${nb}000${nb}so'm", MoneyFormat.format(-4500000, "UZS"))
        assertEquals("12,50${nb}$", MoneyFormat.format(1250, "USD"))
        assertEquals("0", MoneyFormat.format(0, "UZS", symbol = null))
        assertEquals("1500.5", MoneyFormat.plain(150050, "UZS"))
        assertEquals("25000", MoneyFormat.plain(2500000, "UZS"))
    }

    @Test
    fun parser_handles_many_formats() {
        fun p(s: String) = MoneyParser.parse(s)?.value?.stripTrailingZeros()?.toPlainString()
        assertEquals("1500", p("1500"))
        assertEquals("1500", p("1 500"))
        assertEquals("1500.5", p("1 500,50"))
        assertEquals("1500.5", p("1.500,50"))
        assertEquals("1500.5", p("1,500.50"))
        assertEquals("1500.5", p("1500.5"))
        assertEquals("25000", p("25k"))
        assertEquals("25000", p("25 ming"))
        assertEquals("1500000", p("1.5 mln"))
        assertEquals("1500000", p("1,5 млн"))
        assertEquals("1234567", p("1.234.567"))
        assertEquals("-200", p("-200"))
        assertEquals("0.5", p(",5"))
        assertNull(MoneyParser.parse(""))
        assertNull(MoneyParser.parse("abc"))
        assertNull(MoneyParser.parse("1.2.3,4,5"))
    }

    @Test
    fun parser_flags_ambiguous_grouping() {
        val r = MoneyParser.parse("1,500")!!
        assertEquals(0, r.value.compareTo(BigDecimal(1500)))
        assertTrue(r.ambiguous)
        assertFalse(MoneyParser.parse("1,50")!!.ambiguous)
        assertEquals(0, MoneyParser.parse("1,50")!!.value.compareTo(BigDecimal("1.5")))
    }
}
