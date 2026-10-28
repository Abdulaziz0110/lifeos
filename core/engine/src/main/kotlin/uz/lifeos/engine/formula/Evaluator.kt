package uz.lifeos.engine.formula

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Tashqi ma'lumot manbalari (SUM_TX, WORK_HOURS va h.k.).
 * Dvigatel sof qoladi; implementatsiya ilova qatlamida.
 */
interface FormulaContext {
    /** Ma'lumot funksiyasi; noma'lum bo'lsa null qaytaradi. */
    fun callData(name: String, args: List<Value>): Value? = null

    object Empty : FormulaContext
}

/**
 * BigDecimal (DECIMAL128) asosidagi hisoblovchi. Dinamik kod bajarilmaydi.
 * @see REQ-FRM-01 @see REQ-FRM-02 @see REQ-FRM-03
 */
class FormulaEvaluator(
    private val variables: Map<String, BigDecimal>,
    private val context: FormulaContext = FormulaContext.Empty,
    private val booleanVariables: Map<String, Boolean> = emptyMap(),
) {
    private val mc = MathContext.DECIMAL128

    fun eval(e: Expr): Value = when (e) {
        is Expr.Num -> Value.Num(e.value)
        is Expr.Bool -> Value.Bool(e.value)
        is Expr.Var -> variables[e.name]?.let { Value.Num(it) }
            ?: booleanVariables[e.name]?.let { Value.Bool(it) }
            ?: throw FormulaError.UnknownVariable(e.name)
        is Expr.Unary -> when (e.op) {
            UnaryOp.NEG -> Value.Num(num(eval(e.operand)).negate())
            UnaryOp.NOT -> Value.Bool(!bool(eval(e.operand)))
        }
        is Expr.Binary -> binary(e)
        is Expr.Call -> call(e)
    }

    fun evalNumber(e: Expr): BigDecimal = num(eval(e))
    fun evalBoolean(e: Expr): Boolean = bool(eval(e))

    private fun binary(e: Expr.Binary): Value {
        when (e.op) {
            BinaryOp.AND -> return Value.Bool(bool(eval(e.left)) && bool(eval(e.right)))
            BinaryOp.OR -> return Value.Bool(bool(eval(e.left)) || bool(eval(e.right)))
            else -> Unit
        }
        val l = eval(e.left)
        val r = eval(e.right)
        if (e.op == BinaryOp.EQ || e.op == BinaryOp.NE) {
            val eq = when {
                l is Value.Num && r is Value.Num -> l.v.compareTo(r.v) == 0
                l is Value.Bool && r is Value.Bool -> l.v == r.v
                else -> throw FormulaError.Type("Son va mantiqiy qiymatni taqqoslab bo'lmaydi")
            }
            return Value.Bool(if (e.op == BinaryOp.EQ) eq else !eq)
        }
        val a = num(l)
        val b = num(r)
        return when (e.op) {
            BinaryOp.ADD -> Value.Num(a.add(b, mc))
            BinaryOp.SUB -> Value.Num(a.subtract(b, mc))
            BinaryOp.MUL -> Value.Num(a.multiply(b, mc))
            BinaryOp.DIV -> {
                if (b.signum() == 0) throw FormulaError.DivisionByZero
                Value.Num(a.divide(b, mc))
            }
            BinaryOp.MOD -> {
                if (b.signum() == 0) throw FormulaError.DivisionByZero
                Value.Num(a.remainder(b, mc))
            }
            BinaryOp.POW -> Value.Num(pow(a, b))
            BinaryOp.LT -> Value.Bool(a < b)
            BinaryOp.LE -> Value.Bool(a <= b)
            BinaryOp.GT -> Value.Bool(a > b)
            BinaryOp.GE -> Value.Bool(a >= b)
            BinaryOp.EQ, BinaryOp.NE, BinaryOp.AND, BinaryOp.OR -> throw IllegalStateException("unreachable")
        }
    }

    private fun pow(a: BigDecimal, b: BigDecimal): BigDecimal {
        val stripped = b.stripTrailingZeros()
        if (stripped.scale() > 0) throw FormulaError.Domain("Daraja butun son bo'lishi kerak")
        val n = try { stripped.intValueExact() } catch (ex: ArithmeticException) {
            throw FormulaError.Domain("Daraja juda katta")
        }
        if (n > 999 || n < -999) throw FormulaError.Domain("Daraja juda katta")
        if (n < 0) {
            if (a.signum() == 0) throw FormulaError.DivisionByZero
            return BigDecimal.ONE.divide(a.pow(-n, mc), mc)
        }
        return a.pow(n, mc)
    }

    private fun arity(name: String, args: List<Expr>, vararg allowed: Int) {
        if (args.size !in allowed) throw FormulaError.Arity(name, allowed.joinToString("/"), args.size)
    }

    private fun atLeast(name: String, args: List<Expr>, min: Int) {
        if (args.size < min) throw FormulaError.Arity(name, "≥$min", args.size)
    }

    private fun n(args: List<Expr>, i: Int) = num(eval(args[i]))

    private fun call(e: Expr.Call): Value {
        val a = e.args
        val hundred = BigDecimal(100)
        return when (e.name) {
            "IF", "AGAR" -> {
                arity(e.name, a, 3)
                if (bool(eval(a[0]))) eval(a[1]) else eval(a[2])
            }
            "ROUND", "YAXLITLA" -> {
                arity(e.name, a, 1, 2)
                Value.Num(n(a, 0).setScale(scaleArg(a), RoundingMode.HALF_UP))
            }
            "ROUNDUP" -> { arity(e.name, a, 1, 2); Value.Num(n(a, 0).setScale(scaleArg(a), RoundingMode.UP)) }
            "ROUNDDOWN" -> { arity(e.name, a, 1, 2); Value.Num(n(a, 0).setScale(scaleArg(a), RoundingMode.DOWN)) }
            "FLOOR" -> { arity(e.name, a, 1, 2); Value.Num(n(a, 0).setScale(scaleArg(a), RoundingMode.FLOOR)) }
            "CEIL", "CEILING" -> { arity(e.name, a, 1, 2); Value.Num(n(a, 0).setScale(scaleArg(a), RoundingMode.CEILING)) }
            "ABS" -> { arity(e.name, a, 1); Value.Num(n(a, 0).abs()) }
            "MIN" -> { atLeast(e.name, a, 1); Value.Num(a.indices.map { n(a, it) }.minWith(Comparator { x, y -> x.compareTo(y) })) }
            "MAX" -> { atLeast(e.name, a, 1); Value.Num(a.indices.map { n(a, it) }.maxWith(Comparator { x, y -> x.compareTo(y) })) }
            "SUM" -> { atLeast(e.name, a, 1); Value.Num(a.indices.fold(BigDecimal.ZERO) { acc, i -> acc.add(n(a, i), mc) }) }
            "AVG" -> {
                atLeast(e.name, a, 1)
                val s = a.indices.fold(BigDecimal.ZERO) { acc, i -> acc.add(n(a, i), mc) }
                Value.Num(s.divide(BigDecimal(a.size), mc))
            }
            "CLAMP" -> {
                arity(e.name, a, 3)
                val x = n(a, 0); val lo = n(a, 1); val hi = n(a, 2)
                Value.Num(if (x < lo) lo else if (x > hi) hi else x)
            }
            "SQRT" -> { arity(e.name, a, 1); Value.Num(sqrt(n(a, 0))) }
            // x ning p foizi
            "PCT" -> { arity(e.name, a, 2); Value.Num(n(a, 0).multiply(n(a, 1), mc).divide(hundred, mc)) }
            // tannarx + ustama foiz
            "MARKUP" -> {
                arity(e.name, a, 2)
                Value.Num(n(a, 0).multiply(BigDecimal.ONE.add(n(a, 1).divide(hundred, mc), mc), mc))
            }
            // marja % = (narx − tannarx) / narx × 100
            "MARGIN" -> {
                arity(e.name, a, 2)
                val price = n(a, 0)
                if (price.signum() == 0) throw FormulaError.DivisionByZero
                Value.Num(price.subtract(n(a, 1), mc).divide(price, mc).multiply(hundred, mc))
            }
            // chegirmadan keyingi narx
            "DISCOUNT" -> {
                arity(e.name, a, 2)
                Value.Num(n(a, 0).multiply(BigDecimal.ONE.subtract(n(a, 1).divide(hundred, mc), mc), mc))
            }
            // chegirmali narxdan asl narx
            "ORIG_PRICE" -> {
                arity(e.name, a, 2)
                val denom = hundred.subtract(n(a, 1), mc)
                if (denom.signum() == 0) throw FormulaError.DivisionByZero
                Value.Num(n(a, 0).multiply(hundred, mc).divide(denom, mc))
            }
            else -> {
                val values = a.map { eval(it) }
                context.callData(e.name, values) ?: throw FormulaError.UnknownFunction(e.name)
            }
        }
    }

    private fun scaleArg(a: List<Expr>): Int {
        if (a.size < 2) return 0
        val s = n(a, 1).stripTrailingZeros()
        if (s.scale() > 0) throw FormulaError.Domain("Xonalar soni butun bo'lishi kerak")
        val v = s.toInt()
        if (v < -18 || v > 18) throw FormulaError.Domain("Xonalar soni -18..18 oralig'ida bo'lsin")
        return v
    }

    /** Nyuton usuli (Android API < 33 da BigDecimal.sqrt yo'q). */
    private fun sqrt(x: BigDecimal): BigDecimal {
        if (x.signum() < 0) throw FormulaError.Domain("Manfiy sonning ildizi yo'q")
        if (x.signum() == 0) return BigDecimal.ZERO
        var guess = BigDecimal(Math.sqrt(x.toDouble().coerceAtMost(Double.MAX_VALUE)).toString()).let {
            if (it.signum() <= 0) BigDecimal.ONE else it
        }
        val two = BigDecimal(2)
        repeat(60) {
            val next = guess.add(x.divide(guess, mc), mc).divide(two, mc)
            if (next.compareTo(guess) == 0) return next
            guess = next
        }
        return guess.round(MathContext(30))
    }

    private fun num(v: Value): BigDecimal = when (v) {
        is Value.Num -> v.v
        is Value.Bool -> throw FormulaError.Type("Son kutilgan edi, mantiqiy qiymat berildi")
    }

    private fun bool(v: Value): Boolean = when (v) {
        is Value.Bool -> v.v
        is Value.Num -> throw FormulaError.Type("Mantiqiy qiymat kutilgan edi, son berildi")
    }
}

/** Qulay fasad. */
object Formulas {
    fun compile(src: String): Expr = FormulaParser.parse(src)

    fun evaluate(src: String, vars: Map<String, BigDecimal>, ctx: FormulaContext = FormulaContext.Empty): BigDecimal =
        FormulaEvaluator(vars, ctx).evalNumber(compile(src))

    /** Natijani kerakli kasrga yaxlitlash (faqat oxirgi bosqichda). */
    fun evaluateRounded(src: String, vars: Map<String, BigDecimal>, scale: Int, mode: RoundingMode = RoundingMode.HALF_UP): BigDecimal =
        evaluate(src, vars).setScale(scale, mode)
}
