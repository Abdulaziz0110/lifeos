package uz.lifeos.engine.formula

import java.math.BigDecimal

/** Formula AST tugunlari. @see REQ-FRM-01 */
sealed interface Expr {
    data class Num(val value: BigDecimal) : Expr
    data class Bool(val value: Boolean) : Expr
    data class Var(val name: String) : Expr
    data class Unary(val op: UnaryOp, val operand: Expr) : Expr
    data class Binary(val op: BinaryOp, val left: Expr, val right: Expr) : Expr
    data class Call(val name: String, val args: List<Expr>) : Expr
}

enum class UnaryOp { NEG, NOT }

enum class BinaryOp(val symbol: String) {
    ADD("+"), SUB("-"), MUL("*"), DIV("/"), POW("^"), MOD("%"),
    LT("<"), LE("<="), GT(">"), GE(">="), EQ("=="), NE("!="),
    AND("AND"), OR("OR"),
}

/** Formula qiymati: son yoki mantiqiy. */
sealed interface Value {
    data class Num(val v: BigDecimal) : Value
    data class Bool(val v: Boolean) : Value
}

/** Foydalanuvchiga ko'rsatiladigan formula xatolari (crash emas). @see REQ-FRM-03 */
sealed class FormulaError(message: String) : Exception(message) {
    class Syntax(message: String, val position: Int) : FormulaError(message)
    class UnknownVariable(val name: String) : FormulaError("Noma'lum o'zgaruvchi: $name")
    class UnknownFunction(val name: String) : FormulaError("Noma'lum funksiya: $name")
    class Arity(val name: String, val expected: String, val actual: Int) :
        FormulaError("$name: $expected ta argument kerak, $actual ta berildi")
    class Type(message: String) : FormulaError(message)
    object DivisionByZero : FormulaError("Nolga bo'lish")
    class TooComplex(message: String) : FormulaError(message)
    class Domain(message: String) : FormulaError(message)
}

/** AST statistikasi va o'zgaruvchilar ro'yxati. */
object AstTools {
    fun depth(e: Expr): Int = when (e) {
        is Expr.Num, is Expr.Bool, is Expr.Var -> 1
        is Expr.Unary -> 1 + depth(e.operand)
        is Expr.Binary -> 1 + maxOf(depth(e.left), depth(e.right))
        is Expr.Call -> 1 + (e.args.maxOfOrNull { depth(it) } ?: 0)
    }

    fun nodeCount(e: Expr): Int = when (e) {
        is Expr.Num, is Expr.Bool, is Expr.Var -> 1
        is Expr.Unary -> 1 + nodeCount(e.operand)
        is Expr.Binary -> 1 + nodeCount(e.left) + nodeCount(e.right)
        is Expr.Call -> 1 + e.args.sumOf { nodeCount(it) }
    }

    /** Formuladagi o'zgaruvchilar — paydo bo'lish tartibida, takrorsiz. */
    fun variables(e: Expr): List<String> {
        val out = LinkedHashSet<String>()
        fun walk(x: Expr) {
            when (x) {
                is Expr.Var -> out.add(x.name)
                is Expr.Unary -> walk(x.operand)
                is Expr.Binary -> { walk(x.left); walk(x.right) }
                is Expr.Call -> x.args.forEach(::walk)
                is Expr.Num, is Expr.Bool -> Unit
            }
        }
        walk(e)
        return out.toList()
    }
}
