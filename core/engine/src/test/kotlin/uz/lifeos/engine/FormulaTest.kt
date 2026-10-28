package uz.lifeos.engine

import org.junit.Test
import uz.lifeos.engine.formula.AstTools
import uz.lifeos.engine.formula.BuiltinFormulas
import uz.lifeos.engine.formula.FormulaContext
import uz.lifeos.engine.formula.FormulaError
import uz.lifeos.engine.formula.FormulaEvaluator
import uz.lifeos.engine.formula.FormulaParser
import uz.lifeos.engine.formula.Formulas
import uz.lifeos.engine.formula.Value
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FormulaTest {
    private fun bd(s: String) = BigDecimal(s)
    private fun eq(expected: String, actual: BigDecimal) =
        assertEquals(0, bd(expected).compareTo(actual), "kutilgan $expected, olindi ${actual.toPlainString()}")

    @Test
    fun req_frm_02_decimal_precision() {
        eq("0.3", Formulas.evaluate("0.1 + 0.2", emptyMap()))
        eq("1", Formulas.evaluate("1/3*3", emptyMap()).setScale(10, java.math.RoundingMode.HALF_UP))
    }

    @Test
    fun precedence_and_power() {
        eq("14", Formulas.evaluate("2 + 3 * 4", emptyMap()))
        eq("20", Formulas.evaluate("(2 + 3) * 4", emptyMap()))
        eq("512", Formulas.evaluate("2 ^ 3 ^ 2", emptyMap()))
        eq("-4", Formulas.evaluate("-2 ^ 2", emptyMap()).negate().negate().let { it }) // -(2^2)
        eq("1", Formulas.evaluate("10 % 3", emptyMap()))
        eq("0.25", Formulas.evaluate("2 ^ -2", emptyMap()))
        eq("6", Formulas.evaluate("2 × 3", emptyMap()))
    }

    @Test
    fun req_frm_03_division_by_zero_is_error_not_crash() {
        assertFailsWith<FormulaError.DivisionByZero> { Formulas.evaluate("5 / (2 - 2)", emptyMap()) }
        assertFailsWith<FormulaError.DivisionByZero> { Formulas.evaluate("MARGIN(0, 5)", emptyMap()) }
    }

    @Test
    fun errors_are_typed() {
        assertFailsWith<FormulaError.UnknownVariable> { Formulas.evaluate("x + 1", emptyMap()) }
        assertFailsWith<FormulaError.UnknownFunction> { Formulas.evaluate("FOO(1)", emptyMap()) }
        assertFailsWith<FormulaError.Arity> { Formulas.evaluate("ABS(1, 2)", emptyMap()) }
        assertFailsWith<FormulaError.Syntax> { Formulas.evaluate("(1 + 2", emptyMap()) }
        assertFailsWith<FormulaError.Syntax> { Formulas.evaluate("1 + ", emptyMap()) }
        assertFailsWith<FormulaError.Type> { Formulas.evaluate("1 + (2 > 1)", emptyMap()) }
        assertFailsWith<FormulaError.Domain> { Formulas.evaluate("2 ^ 0.5", emptyMap()) }
        assertFailsWith<FormulaError.Domain> { Formulas.evaluate("SQRT(-1)", emptyMap()) }
    }

    @Test
    fun functions_and_logic() {
        eq("10", Formulas.evaluate("IF(x > 5, 10, 20)", mapOf("x" to bd("6"))))
        eq("20", Formulas.evaluate("IF(x > 5 AND x < 6, 10, 20)", mapOf("x" to bd("6"))))
        eq("1235", Formulas.evaluate("ROUND(1234.5)", emptyMap()))
        eq("1234.57", Formulas.evaluate("ROUND(1234.567, 2)", emptyMap()))
        eq("1200", Formulas.evaluate("ROUND(1234, -2)", emptyMap()))
        eq("3", Formulas.evaluate("MIN(5, 3, 9)", emptyMap()))
        eq("9", Formulas.evaluate("MAX(5, 3, 9)", emptyMap()))
        eq("17", Formulas.evaluate("SUM(5, 3, 9)", emptyMap()))
        eq("4", Formulas.evaluate("AVG(2, 4, 6)", emptyMap()))
        eq("10", Formulas.evaluate("CLAMP(15, 0, 10)", emptyMap()))
        eq("12", Formulas.evaluate("SQRT(144)", emptyMap()))
        eq("15", Formulas.evaluate("PCT(150, 10)", emptyMap()))
    }

    @Test
    fun data_functions_via_context() {
        val ctx = object : FormulaContext {
            override fun callData(name: String, args: List<Value>): Value? =
                if (name == "WORK_HOURS") Value.Num(bd("160")) else null
        }
        eq("12500", FormulaEvaluator(mapOf("maosh" to bd("2000000")), ctx).evalNumber(FormulaParser.parse("maosh / WORK_HOURS()")))
    }

    @Test
    fun variables_are_listed_in_order() {
        assertEquals(listOf("narx", "tannarx", "soni"), AstTools.variables(FormulaParser.parse("(narx - tannarx) * soni + narx")))
    }

    @Test
    fun req_frm_01_builtin_library_values() {
        assertTrue(BuiltinFormulas.all.size >= 15)
        val cases: Map<String, Pair<Map<String, String>, String>> = mapOf(
            "discount_percent" to (mapOf("narx" to "200000", "yangi_narx" to "150000") to "25"),
            "original_price" to (mapOf("yangi_narx" to "150000", "chegirma" to "25") to "200000"),
            "markup_price" to (mapOf("tannarx" to "100000", "ustama" to "30") to "130000"),
            "margin_percent" to (mapOf("narx" to "130000", "tannarx" to "100000") to "23.0769230769230769230769230769231"),
            "profit" to (mapOf("narx" to "130", "tannarx" to "100", "soni" to "10") to "300"),
            "break_even" to (mapOf("doimiy_xarajat" to "3000000", "narx" to "130000", "tannarx" to "100000") to "100"),
            "commission" to (mapOf("summa" to "1000000", "foiz" to "2.5") to "25000"),
            "hourly_rate" to (mapOf("daromad" to "4800000", "soat" to "160") to "30000"),
            "daily_budget" to (mapOf("qoldiq" to "2400000", "majburiy" to "600000", "kunlar" to "9") to "200000"),
            "simple_interest" to (mapOf("asosiy" to "10000000", "yillik_foiz" to "24", "kunlar" to "365") to "2400000"),
            "goal_monthly" to (mapOf("maqsad" to "12000000", "jamgarma" to "2000000", "oylar" to "10") to "1000000"),
            "fx_convert" to (mapOf("summa" to "100", "kurs" to "12850.50") to "1285050"),
            "cost_with_shrinkage" to (mapOf("tannarx" to "95000", "yoqotish" to "5") to "100000"),
            "weighted_avg_price" to (mapOf("soni1" to "10", "narx1" to "100", "soni2" to "30", "narx2" to "200") to "175"),
            "vat_extract" to (mapOf("summa" to "112000", "qqs" to "12") to "12000"),
            "qty_price" to (mapOf("soni" to "2.5", "narx" to "40000", "chegirma" to "10") to "90000"),
        )
        for (f in BuiltinFormulas.all) {
            val (vars, expected) = cases[f.key] ?: error("Test yo'q: ${f.key}")
            val actual = Formulas.evaluate(f.source, vars.mapValues { bd(it.value) })
            assertEquals(0, bd(expected).compareTo(actual.round(java.math.MathContext(33))), "${f.key}: $actual")
        }
    }

    @Test
    fun req_frm_06_large_formula_is_fast_and_limited() {
        val big = "SUM(" + (1..160).joinToString(", ") { "x * 2" } + ")"
        assertTrue(AstTools.nodeCount(FormulaParser.parse(big)) in 400..500)
        val start = System.nanoTime()
        eq("320", Formulas.evaluate(big, mapOf("x" to BigDecimal.ONE)))
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue(ms < 500, "sekin: $ms ms")
        val tooBig = (1..400).joinToString(" + ") { "x" }
        assertFailsWith<FormulaError.TooComplex> { FormulaParser.parse(tooBig) }
        val deep = "(".repeat(100) + "1" + ")".repeat(100)
        assertFailsWith<FormulaError.TooComplex> { FormulaParser.parse(deep) }
    }
}
