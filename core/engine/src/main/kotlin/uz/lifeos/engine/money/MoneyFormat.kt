package uz.lifeos.engine.money

import java.math.BigDecimal
import java.math.BigInteger

/**
 * Pulni ko'rsatish formati: `1 234 567 so'm`, minus — `−`, guruh ajratgich — NBSP.
 * Kasr qismi nol bo'lsa (UZS uchun odatiy) yashiriladi.
 */
object MoneyFormat {
    const val NBSP = ' '
    const val MINUS = '−'

    fun format(
        minor: Long,
        currency: String,
        symbol: String? = Currencies.of(currency).symbol,
        hideZeroFraction: Boolean = true,
        showPlus: Boolean = false,
        decimalSeparator: Char = ',',
    ): String {
        val digits = Currencies.of(currency).fractionDigits
        val negative = minor < 0
        val absValue = BigInteger.valueOf(minor).abs()
        val divisor = BigInteger.TEN.pow(digits)
        val whole = absValue.divide(divisor)
        val frac = absValue.mod(divisor)
        val sb = StringBuilder()
        if (negative) sb.append(MINUS) else if (showPlus && minor > 0) sb.append('+')
        sb.append(group(whole.toString()))
        if (digits > 0 && !(hideZeroFraction && frac == BigInteger.ZERO)) {
            sb.append(decimalSeparator)
            sb.append(frac.toString().padStart(digits, '0'))
        }
        if (!symbol.isNullOrEmpty()) {
            sb.append(NBSP).append(symbol)
        }
        return sb.toString()
    }

    fun format(money: Money, symbol: String? = Currencies.of(money.currency).symbol): String =
        format(money.minor, money.currency, symbol)

    /** Faqat raqam (tahrirlash maydoni uchun): `1500.5` ko'rinishida, guruhsiz. */
    fun plain(minor: Long, currency: String): String {
        val digits = Currencies.of(currency).fractionDigits
        val v = BigDecimal.valueOf(minor, digits).stripTrailingZeros()
        return if (v.scale() < 0) v.setScale(0).toPlainString() else v.toPlainString()
    }

    internal fun group(s: String): String {
        val sb = StringBuilder()
        val n = s.length
        for (i in 0 until n) {
            if (i > 0 && (n - i) % 3 == 0) sb.append(NBSP)
            sb.append(s[i])
        }
        return sb.toString()
    }
}
