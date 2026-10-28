package uz.lifeos.engine.money

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Valyuta tavsifi. [fractionDigits] — minor birliklar soni (UZS uchun 2 = tiyin).
 * @see REQ-FIN-06
 */
data class Currency(val code: String, val fractionDigits: Int, val symbol: String)

object Currencies {
    val UZS = Currency("UZS", 2, "so'm")
    val USD = Currency("USD", 2, "$")
    val RUB = Currency("RUB", 2, "₽")
    val EUR = Currency("EUR", 2, "€")
    val KZT = Currency("KZT", 2, "₸")

    val all: List<Currency> = listOf(UZS, USD, RUB, EUR, KZT)
    private val byCode = all.associateBy { it.code }

    fun of(code: String): Currency {
        val c = code.trim().uppercase()
        return byCode[c] ?: Currency(c, 2, c)
    }
}

/**
 * Pul qiymati: butun minor birliklar ([minor]) + valyuta kodi.
 * Hech qachon Float/Double ishlatilmaydi.
 * @see REQ-FIN-01
 */
data class Money(val minor: Long, val currency: String) : Comparable<Money> {

    val digits: Int get() = Currencies.of(currency).fractionDigits

    operator fun plus(other: Money): Money {
        requireSameCurrency(other)
        return Money(Math.addExact(minor, other.minor), currency)
    }

    operator fun minus(other: Money): Money {
        requireSameCurrency(other)
        return Money(Math.subtractExact(minor, other.minor), currency)
    }

    operator fun unaryMinus(): Money = Money(Math.negateExact(minor), currency)

    fun isZero(): Boolean = minor == 0L
    fun isNegative(): Boolean = minor < 0L
    fun abs(): Money = if (minor < 0) -this else this

    /** Ko'paytirish (masalan kg × narx). Yaxlitlash faqat oxirida. */
    fun times(factor: BigDecimal, mode: RoundingMode = RoundingMode.HALF_UP): Money =
        fromDecimal(toDecimal().multiply(factor, MathContext.DECIMAL128), currency, mode)

    fun toDecimal(): BigDecimal = BigDecimal.valueOf(minor, digits)

    override fun compareTo(other: Money): Int {
        requireSameCurrency(other)
        return minor.compareTo(other.minor)
    }

    private fun requireSameCurrency(other: Money) {
        require(currency == other.currency) { "Valyutalar mos emas: $currency va ${other.currency}" }
    }

    companion object {
        fun zero(currency: String) = Money(0L, currency)

        /** Kasr qiymatni minor birlikka aylantiradi. Overflow bo'lsa ArithmeticException. */
        fun fromDecimal(value: BigDecimal, currency: String, mode: RoundingMode = RoundingMode.HALF_UP): Money {
            val d = Currencies.of(currency).fractionDigits
            val scaled = value.setScale(d, mode)
            return Money(scaled.unscaledValue().longValueExactCompat(), currency)
        }

        fun toMinor(value: BigDecimal, currency: String, mode: RoundingMode = RoundingMode.HALF_UP): Long =
            fromDecimal(value, currency, mode).minor
    }
}

/** Android minSdk 26 da BigInteger.longValueExact mavjud emas (API 31+), shuning uchun o'zimiz. */
internal fun java.math.BigInteger.longValueExactCompat(): Long {
    if (this.bitLength() > 63) throw ArithmeticException("Summa juda katta")
    return this.toLong()
}
