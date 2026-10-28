package uz.lifeos.engine.money

import java.math.BigDecimal

/**
 * Foydalanuvchi kiritgan summani o'qish.
 * Qo'llab-quvvatlanadi: `1500`, `1 500`, `1 500,50`, `1.500,50`, `1,500.50`, `1500.5`, `25k`, `1.5 mln`.
 * Agar ajratgich ma'nosi aniq bo'lmasa (`1,500`), guruhlash deb olinadi va [ParsedAmount.ambiguous] = true.
 * @see REQ-FIN-06
 */
data class ParsedAmount(val value: BigDecimal, val ambiguous: Boolean)

object MoneyParser {

    private val multipliers: List<Pair<Regex, BigDecimal>> = listOf(
        Regex("(mlrd|млрд|billion|bn)$") to BigDecimal("1000000000"),
        Regex("(mln|million|млн|миллион|million|m)$") to BigDecimal("1000000"),
        Regex("(ming|минг|тыс\\.?|тысяч[аи]?|thousand|k|к)$") to BigDecimal("1000"),
    )

    fun parse(raw: String): ParsedAmount? {
        var s = raw.trim().lowercase()
            .replace(' ', ' ')
            .replace(' ', ' ')
            .replace('−', '-')
        if (s.isEmpty()) return null
        var negative = false
        if (s.startsWith("-")) { negative = true; s = s.substring(1).trim() }
        if (s.startsWith("+")) s = s.substring(1).trim()

        var mult = BigDecimal.ONE
        for ((re, m) in multipliers) {
            val match = re.find(s)
            if (match != null) {
                val before = s.substring(0, match.range.first).trim()
                if (before.isNotEmpty() && before.last().isDigit()) {
                    mult = m
                    s = before
                    break
                }
            }
        }
        val numberPart = s.replace(" ", "")
        if (numberPart.isEmpty() || !numberPart.all { it.isDigit() || it == '.' || it == ',' }) return null
        if (!numberPart.first().isDigit() && numberPart.length == 1) return null

        val (normalized, ambiguous) = normalize(numberPart) ?: return null
        val value = try { BigDecimal(normalized) } catch (e: NumberFormatException) { return null }
        var result = value.multiply(mult)
        if (negative) result = result.negate()
        return ParsedAmount(result, ambiguous)
    }

    /** Ajratgichlarni `.` kasr ko'rinishiga keltiradi. */
    private fun normalize(s: String): Pair<String, Boolean>? {
        val dots = s.count { it == '.' }
        val commas = s.count { it == ',' }
        if (dots == 0 && commas == 0) return s to false
        if (dots > 0 && commas > 0) {
            val lastDot = s.lastIndexOf('.')
            val lastComma = s.lastIndexOf(',')
            val decimalSep = if (lastDot > lastComma) '.' else ','
            val groupSep = if (decimalSep == '.') ',' else '.'
            if (s.count { it == decimalSep } > 1) return null
            val cleaned = s.replace(groupSep.toString(), "").replace(decimalSep, '.')
            return cleaned to false
        }
        val sep = if (dots > 0) '.' else ','
        val count = if (dots > 0) dots else commas
        if (count > 1) {
            // bir nechta bir xil ajratgich — guruhlash; har guruh 3 raqam bo'lishi shart
            val parts = s.split(sep)
            if (parts.drop(1).any { it.length != 3 } || parts.first().isEmpty() || parts.first().length > 3) return null
            return s.replace(sep.toString(), "") to false
        }
        val idx = s.indexOf(sep)
        val before = s.substring(0, idx)
        val after = s.substring(idx + 1)
        if (before.isEmpty()) return ("0." + after) to false
        if (after.isEmpty()) return before to false
        return if (after.length == 3 && before.length <= 3 && before != "0") {
            // `1,500` yoki `1.500` — guruhlash deb olinadi, lekin noaniq
            (before + after) to true
        } else {
            "$before.$after" to false
        }
    }
}
