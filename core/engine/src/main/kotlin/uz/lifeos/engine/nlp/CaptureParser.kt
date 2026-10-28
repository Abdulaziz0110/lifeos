package uz.lifeos.engine.nlp

import uz.lifeos.engine.money.MoneyParser
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Quick Capture natijasi turi. @see F01 @see N03 */
enum class DraftKind {
    EXPENSE, INCOME,
    WORK_START, WORK_STOP, REST_START, REST_STOP,
    TASK,
    DEBT_LENT, DEBT_BORROWED, DEBT_REPAID_TO_ME, DEBT_I_REPAID,
    NOTE,
}

enum class DraftWarning { AMBIGUOUS_AMOUNT, NO_AMOUNT, NO_PERSON, GUESSED_KIND }

data class CaptureDraft(
    val kind: DraftKind,
    val amount: BigDecimal?,
    val currency: String?,
    /** Kategoriya barqaror kaliti (`transport`, `food`, ...), ilova ID ga moslaydi. */
    val categoryKey: String?,
    val personName: String?,
    val date: LocalDate,
    val time: LocalTime?,
    val title: String,
    val warnings: Set<DraftWarning>,
)

/**
 * Deterministik, qoidaga asoslangan parser (uz/ru/en). ML yo'q.
 * Noaniqlikda savol bermaydi — ogohlantirish bilan draft qaytaradi.
 * @see N03
 */
class CaptureParser(
    /** Kalit so'z → kategoriya kaliti. Foydalanuvchi qo'shimchalari standartdan ustun. */
    userLexicon: Map<String, String> = emptyMap(),
) {
    private val lexicon: Map<String, String> = DEFAULT_LEXICON + userLexicon.mapKeys { it.key.lowercase() }

    fun parse(input: String, today: LocalDate): CaptureDraft {
        val original = input.trim()
        val text = normalize(original)
        val warnings = LinkedHashSet<DraftWarning>()
        val consumed = ArrayList<IntRange>()

        // 1) Summa va valyuta
        val amountMatch = findAmount(text)
        var amount: BigDecimal? = null
        var currency: String? = null
        if (amountMatch != null) {
            amount = amountMatch.value
            currency = amountMatch.currency
            if (amountMatch.ambiguous) warnings.add(DraftWarning.AMBIGUOUS_AMOUNT)
            consumed.add(amountMatch.range)
        }

        // 2) Sana va vaqt
        val (date, dateRanges) = findDate(text, today)
        consumed.addAll(dateRanges)
        val timeMatch = findTime(text)
        timeMatch?.let { consumed.add(it.second) }

        // 3) Tur
        val kind = detectKind(text, amount != null, timeMatch != null || dateRanges.isNotEmpty())
        if (kind.second) warnings.add(DraftWarning.GUESSED_KIND)

        // 4) Shaxs (qarzlar uchun)
        var person: String? = null
        if (kind.first in DEBT_KINDS) {
            person = findPerson(original)
            if (person == null) warnings.add(DraftWarning.NO_PERSON)
        }
        if (kind.first in MONEY_KINDS && amount == null) warnings.add(DraftWarning.NO_AMOUNT)

        // 5) Kategoriya
        val category = if (kind.first == DraftKind.EXPENSE || kind.first == DraftKind.INCOME) findCategory(text, kind.first) else null

        val title = buildTitle(original, text, consumed)
        return CaptureDraft(kind.first, amount, currency, category, person, date, timeMatch?.first, title, warnings)
    }

    // ---------------- yordamchilar ----------------

    private data class AmountMatch(val value: BigDecimal, val currency: String?, val ambiguous: Boolean, val range: IntRange)

    private fun findAmount(text: String): AmountMatch? {
        // prefiks valyuta: $300
        PREFIX_CURRENCY.find(text)?.let { m ->
            val parsed = MoneyParser.parse(m.groupValues[2] + (m.groupValues[3].takeIf { it.isNotBlank() }?.let { " $it" } ?: ""))
            if (parsed != null) return AmountMatch(parsed.value, currencyOf(m.groupValues[1]), parsed.ambiguous, m.range)
        }
        for (m in AMOUNT.findAll(text)) {
            val numRange = m.groups[1]?.range ?: continue
            // vaqt qismi (10:30) — summa emas
            if ((numRange.last + 1 < text.length && text[numRange.last + 1] == ':') || (numRange.first > 0 && text[numRange.first - 1] == ':')) continue
            val numberPart = m.groupValues[1].trim()
            val multiplier = m.groupValues[2].trim()
            val cur = m.groupValues[3].trim()
            // vaqt (10:30) ni summa deb olmaslik
            if (TIME_LIKE.matches(numberPart)) continue
            // "soat 10" ni summa deb olmaslik
            val before = text.substring(0, m.range.first).trimEnd()
            if (before.endsWith("soat") || before.endsWith("в") || before.endsWith("at")) continue
            val parsed = MoneyParser.parse(if (multiplier.isNotEmpty()) "$numberPart $multiplier" else numberPart) ?: continue
            if (parsed.value.signum() <= 0) continue
            // sana ichidagi raqamlarni (masalan "5-noyabr") summa deb olmaslik — kichik raqamlar valyuta/ko'paytuvchisiz e'tiborsiz
            val after = text.substring(m.range.last + 1)
            if (multiplier.isEmpty() && cur.isEmpty() && after.startsWith("-")) continue
            return AmountMatch(parsed.value, if (cur.isNotEmpty()) currencyOf(cur) else null, parsed.ambiguous, m.range)
        }
        return null
    }

    private fun currencyOf(token: String): String? = when (token.lowercase().trim('.')) {
        "$", "usd", "dollar", "dollor", "доллар", "долларов", "доллара", "dollars" -> "USD"
        "so'm", "som", "sum", "сум", "сўм", "uzs", "so'mlik" -> "UZS"
        "rub", "руб", "рубль", "рублей", "₽", "rubl" -> "RUB"
        "€", "eur", "euro", "евро", "yevro" -> "EUR"
        else -> null
    }

    private fun findDate(text: String, today: LocalDate): Pair<LocalDate, List<IntRange>> {
        val ranges = ArrayList<IntRange>()
        var date = today
        for ((word, offset) in RELATIVE_DAYS) {
            val m = Regex("(?<![\\p{L}])${Regex.escape(word)}(?![\\p{L}])").find(text)
            if (m != null) { date = today.plusDays(offset); ranges.add(m.range); return date to ranges }
        }
        for ((word, dow) in WEEKDAYS) {
            val m = Regex("(?<![\\p{L}])${Regex.escape(word)}\\p{L}{0,3}(?![\\p{L}])").find(text)
            if (m != null) {
                date = today.with(TemporalAdjusters.next(dow))
                ranges.add(m.range)
                return date to ranges
            }
        }
        return date to ranges
    }

    private fun findTime(text: String): Pair<LocalTime, IntRange>? {
        TIME.find(text)?.let { m ->
            val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toInt()
            if (h in 0..23 && min in 0..59) return LocalTime.of(h, min) to m.range
        }
        HOUR_ONLY.find(text)?.let { m ->
            val h = m.groupValues[2].toInt()
            if (h in 0..23) return LocalTime.of(h, 0) to m.range
        }
        return null
    }

    /** @return tur va "taxmin qilindi" belgisi */
    private fun detectKind(text: String, hasAmount: Boolean, hasTime: Boolean): Pair<DraftKind, Boolean> {
        fun has(list: List<String>) = list.any { kw -> containsWord(text, kw) }
        return when {
            has(DEBT_LENT_KW) -> DraftKind.DEBT_LENT to false
            has(DEBT_BORROWED_KW) -> DraftKind.DEBT_BORROWED to false
            has(DEBT_I_REPAID_KW) -> DraftKind.DEBT_I_REPAID to false
            has(DEBT_REPAID_TO_ME_KW) -> DraftKind.DEBT_REPAID_TO_ME to false
            has(WORK_STOP_KW) -> DraftKind.WORK_STOP to false
            has(WORK_START_KW) -> DraftKind.WORK_START to false
            has(REST_STOP_KW) -> DraftKind.REST_STOP to false
            has(REST_START_KW) -> DraftKind.REST_START to false
            has(TASK_KW) -> DraftKind.TASK to false
            hasAmount && (has(INCOME_KW) || text.startsWith("+")) -> DraftKind.INCOME to false
            hasAmount -> DraftKind.EXPENSE to (!has(EXPENSE_KW) && findCategory(text, DraftKind.EXPENSE) == null)
            hasTime -> DraftKind.TASK to true
            else -> DraftKind.NOTE to true
        }
    }

    private fun findCategory(text: String, kind: DraftKind): String? {
        if (kind == DraftKind.INCOME) {
            if (containsAnyStem(text, listOf("maosh", "oylik", "зарплат", "salary", "avans", "аванс"))) return "salary"
            if (containsAnyStem(text, listOf("bonus", "бонус", "premiya", "премия"))) return "bonus"
            if (containsAnyStem(text, listOf("yo'lkira", "yol puli", "проезд"))) return "allowance"
            return null
        }
        // eng uzun kalitlar birinchi
        for (k in lexicon.keys.sortedByDescending { it.length }) {
            if (containsStem(text, k)) return lexicon[k]
        }
        return null
    }

    private fun findPerson(original: String): String? {
        val tokens = original.split(Regex("[\\s,.;:!?]+")).filter { it.isNotBlank() }
        for (t in tokens) {
            val first = t.first()
            if (!first.isLetter() || !first.isUpperCase()) continue
            val lower = normalize(t)
            if (ALL_KEYWORD_WORDS.contains(lower)) continue
            if (RELATIVE_DAYS.any { it.first == lower }) continue
            return stripCaseSuffix(t)
        }
        return null
    }

    /** O'zbekcha kelishik qo'shimchalarini olib tashlash: Valijonga → Valijon. */
    private fun stripCaseSuffix(name: String): String {
        val suffixes = listOf("dan", "ga", "ka", "qa", "ning", "ni", "га", "у", "ю")
        for (s in suffixes) {
            if (name.length > s.length + 2 && name.endsWith(s)) return name.dropLast(s.length)
        }
        return name
    }

    private fun buildTitle(original: String, normalized: String, consumed: List<IntRange>): String {
        // normalize uzunlikni saqlaydi, shuning uchun original indekslari mos keladi
        if (original.length != normalized.length) return original
        val keep = BooleanArray(original.length) { true }
        for (r in consumed) for (i in r) if (i in keep.indices) keep[i] = false
        val sb = StringBuilder()
        for (i in original.indices) if (keep[i]) sb.append(original[i])
        return sb.toString().replace(Regex("\\s+"), " ").trim().trim(',', '.', ';', '-')
            .trim().ifEmpty { original }
    }

    companion object {
        private val DEBT_KINDS = setOf(DraftKind.DEBT_LENT, DraftKind.DEBT_BORROWED, DraftKind.DEBT_REPAID_TO_ME, DraftKind.DEBT_I_REPAID)
        private val MONEY_KINDS = DEBT_KINDS + setOf(DraftKind.EXPENSE, DraftKind.INCOME)

        /** Uzunlikni saqlaydigan normalizatsiya (indekslar mos qolishi uchun). */
        fun normalize(s: String): String = buildString(s.length) {
            for (c in s) append(
                when (c) {
                    'ʻ', 'ʼ', '’', '‘', '`', '´' -> '\''
                    ' ' -> ' '
                    else -> c.lowercaseChar()
                }
            )
        }

        private fun containsWord(text: String, phrase: String): Boolean =
            Regex("(?<![\\p{L}'])${Regex.escape(phrase)}(?![\\p{L}])").containsMatchIn(text)

        private fun containsStem(text: String, stem: String): Boolean =
            Regex("(?<![\\p{L}'])${Regex.escape(stem)}").containsMatchIn(text)

        private fun containsAnyStem(text: String, stems: List<String>) = stems.any { containsStem(text, it) }

        private const val NUM = "(\\d[\\d .,]*\\d|\\d)"
        private const val MULT = "(mlrd|mln|million|ming|минг|тыс\\.?|тысяч[аи]?|млн|thousand|k|к|m)?"
        private const val CUR = "(\\$|usd|dollars?|dollor|доллар(?:ов|а)?|so'm(?:lik)?|som|sum|сум|сўм|uzs|rub|руб(?:лей|ль)?|₽|€|eur|euro|евро|yevro)?"
        private val AMOUNT = Regex("(?<![\\p{L}\\d])$NUM\\s?$MULT(?![\\p{L}])\\s?$CUR(?![\\p{L}])")
        private val PREFIX_CURRENCY = Regex("(\\$|€|₽)\\s?$NUM\\s?(k|ming|mln|тыс|млн)?(?![\\p{L}])")
        private val TIME = Regex("(?<!\\d)([01]?\\d|2[0-3])[:.]([0-5]\\d)(?!\\d)")
        private val TIME_LIKE = Regex("([01]?\\d|2[0-3])[:.][0-5]\\d")
        private val HOUR_ONLY = Regex("(?<![\\p{L}])(soat|в|at)\\s(\\d{1,2})(?!\\d)")

        private val RELATIVE_DAYS: List<Pair<String, Long>> = listOf(
            "indinga" to 2L, "послезавтра" to 2L, "day after tomorrow" to 2L,
            "bugun" to 0L, "сегодня" to 0L, "today" to 0L,
            "ertaga" to 1L, "завтра" to 1L, "tomorrow" to 1L,
            "kecha" to -1L, "вчера" to -1L, "yesterday" to -1L,
        )

        private val WEEKDAYS: List<Pair<String, DayOfWeek>> = listOf(
            "dushanba" to DayOfWeek.MONDAY, "seshanba" to DayOfWeek.TUESDAY, "chorshanba" to DayOfWeek.WEDNESDAY,
            "payshanba" to DayOfWeek.THURSDAY, "juma" to DayOfWeek.FRIDAY, "shanba" to DayOfWeek.SATURDAY, "yakshanba" to DayOfWeek.SUNDAY,
            "понедельник" to DayOfWeek.MONDAY, "вторник" to DayOfWeek.TUESDAY, "сред" to DayOfWeek.WEDNESDAY,
            "четверг" to DayOfWeek.THURSDAY, "пятниц" to DayOfWeek.FRIDAY, "суббот" to DayOfWeek.SATURDAY, "воскресень" to DayOfWeek.SUNDAY,
            "monday" to DayOfWeek.MONDAY, "tuesday" to DayOfWeek.TUESDAY, "wednesday" to DayOfWeek.WEDNESDAY,
            "thursday" to DayOfWeek.THURSDAY, "friday" to DayOfWeek.FRIDAY, "saturday" to DayOfWeek.SATURDAY, "sunday" to DayOfWeek.SUNDAY,
        )

        private val DEBT_LENT_KW = listOf("qarz berdim", "qarzga berdim", "дал в долг", "одолжил", "lent", "qarz berildi")
        private val DEBT_BORROWED_KW = listOf("qarz oldim", "qarzga oldim", "взял в долг", "занял", "borrowed")
        private val DEBT_REPAID_TO_ME_KW = listOf("qarzini qaytardi", "qaytardi", "вернул долг", "вернул", "paid me back", "repaid me")
        private val DEBT_I_REPAID_KW = listOf("qarzimni qaytardim", "qaytardim", "вернул ему", "вернула ему", "i repaid", "paid back")
        private val WORK_STOP_KW = listOf("ish tugadi", "ishni tugatdim", "ishdan chiqdim", "ish tugatildi", "работа закончена", "закончил работу", "закончила работу", "work done", "stop work", "finished work")
        private val WORK_START_KW = listOf("ish boshlandi", "ishni boshladim", "ishga keldim", "начал работу", "начала работу", "start work", "started work")
        private val REST_STOP_KW = listOf("dam tugadi", "tanaffus tugadi", "отдых закончен", "перерыв закончен", "break over", "rest over")
        private val REST_START_KW = listOf("dam olish", "tanaffus", "dam olyapman", "отдых", "перерыв", "break", "rest")
        private val TASK_KW = listOf("eslatma", "eslat", "vazifa", "qo'ng'iroq", "todo", "напомни", "задача", "позвонить", "remind", "task", "call")
        private val INCOME_KW = listOf("maosh", "oylik", "daromad", "tushdi", "keldi", "avans", "bonus", "зарплата", "аванс", "доход", "пришло", "salary", "income", "received")
        private val EXPENSE_KW = listOf("xarajat", "to'ladim", "sotib oldim", "расход", "купил", "заплатил", "spent", "paid", "bought")

        private val ALL_KEYWORD_WORDS: Set<String> = (DEBT_LENT_KW + DEBT_BORROWED_KW + DEBT_REPAID_TO_ME_KW + DEBT_I_REPAID_KW +
            WORK_STOP_KW + WORK_START_KW + REST_STOP_KW + REST_START_KW + TASK_KW + INCOME_KW + EXPENSE_KW)
            .flatMap { it.split(' ') }.toSet()

        /** Standart leksikon: so'z o'zagi → kategoriya kaliti. */
        val DEFAULT_LEXICON: Map<String, String> = mapOf(
            "taksi" to "transport", "taxi" to "transport", "такси" to "transport", "avtobus" to "transport", "metro" to "transport",
            "автобус" to "transport", "метро" to "transport", "benzin" to "transport", "бензин" to "transport", "yo'l" to "transport", "yandex" to "transport",
            "ovqat" to "food", "non" to "food", "bozor" to "food", "tushlik" to "food", "nonushta" to "food", "kechki ovqat" to "food",
            "продукт" to "food", "еда" to "food", "обед" to "food", "хлеб" to "food", "food" to "food", "lunch" to "food", "grocer" to "food",
            "kafe" to "food", "кафе" to "food", "choy" to "food", "kofe" to "food", "кофе" to "food", "coffee" to "food",
            "internet" to "communication", "интернет" to "communication", "telefon" to "communication", "телефон" to "communication",
            "aloqa" to "communication", "связь" to "communication", "paynet" to "communication",
            "ijara" to "housing", "аренда" to "housing", "kommunal" to "housing", "коммунал" to "housing", "svet" to "housing", "свет" to "housing",
            "gaz" to "housing", "газ" to "housing", "suv" to "housing", "rent" to "housing",
            "kiyim" to "clothes", "одежд" to "clothes", "poyabzal" to "clothes", "обувь" to "clothes", "clothes" to "clothes",
            "dori" to "health", "лекарств" to "health", "apteka" to "health", "аптек" to "health", "shifokor" to "health", "врач" to "health",
            "kitob" to "education", "книг" to "education", "kurs" to "education", "курс" to "education", "kontrakt" to "education", "o'qish" to "education",
            "kino" to "leisure", "кино" to "leisure", "o'yin" to "leisure", "игр" to "leisure", "sayohat" to "leisure",
            "sovg'a" to "gifts", "подар" to "gifts", "gift" to "gifts",
            "soliq" to "taxes", "налог" to "taxes", "jarima" to "taxes", "штраф" to "taxes",
        )
    }
}
