package uz.lifeos.engine.formula

/**
 * Tayyor formulalar kutubxonasi (≥15). Nomlar/tavsiflar ilovada string resurslardan olinadi —
 * bu yerda faqat barqaror [key], manba va o'zgaruvchilar.
 * @see REQ-FRM-01
 */
data class BuiltinFormula(
    val key: String,
    val source: String,
    /** Natija qanday ko'rinishda ko'rsatiladi: MONEY, PERCENT, NUMBER. */
    val resultKind: ResultKind,
)

enum class ResultKind { MONEY, PERCENT, NUMBER }

object BuiltinFormulas {
    val all: List<BuiltinFormula> = listOf(
        // a = 100·(x − y)/x — chegirma foizi (x: asl narx, y: chegirmali narx)
        BuiltinFormula("discount_percent", "100 * (narx - yangi_narx) / narx", ResultKind.PERCENT),
        // x = 100·y/(100 − a) — chegirmadan oldingi narx
        BuiltinFormula("original_price", "ORIG_PRICE(yangi_narx, chegirma)", ResultKind.MONEY),
        BuiltinFormula("markup_price", "MARKUP(tannarx, ustama)", ResultKind.MONEY),
        BuiltinFormula("margin_percent", "MARGIN(narx, tannarx)", ResultKind.PERCENT),
        BuiltinFormula("profit", "(narx - tannarx) * soni", ResultKind.MONEY),
        BuiltinFormula("break_even", "doimiy_xarajat / (narx - tannarx)", ResultKind.NUMBER),
        BuiltinFormula("commission", "summa * foiz / 100", ResultKind.MONEY),
        BuiltinFormula("hourly_rate", "daromad / soat", ResultKind.MONEY),
        BuiltinFormula("daily_budget", "(qoldiq - majburiy) / kunlar", ResultKind.MONEY),
        BuiltinFormula("simple_interest", "asosiy * yillik_foiz / 100 * kunlar / 365", ResultKind.MONEY),
        BuiltinFormula("goal_monthly", "(maqsad - jamgarma) / oylar", ResultKind.MONEY),
        BuiltinFormula("fx_convert", "summa * kurs", ResultKind.MONEY),
        BuiltinFormula("cost_with_shrinkage", "tannarx / (1 - yoqotish / 100)", ResultKind.MONEY),
        BuiltinFormula("weighted_avg_price", "(soni1 * narx1 + soni2 * narx2) / (soni1 + soni2)", ResultKind.MONEY),
        BuiltinFormula("vat_extract", "summa * qqs / (100 + qqs)", ResultKind.MONEY),
        BuiltinFormula("qty_price", "soni * narx * (1 - chegirma / 100)", ResultKind.MONEY),
    )

    fun byKey(key: String): BuiltinFormula? = all.firstOrNull { it.key == key }
}
