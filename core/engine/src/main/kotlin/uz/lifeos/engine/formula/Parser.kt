package uz.lifeos.engine.formula

import java.math.BigDecimal

internal enum class TokType { NUM, IDENT, OP, LPAREN, RPAREN, COMMA, EOF }

internal data class Token(val type: TokType, val text: String, val pos: Int)

internal object Lexer {
    private val twoCharOps = setOf("<=", ">=", "==", "!=", "&&", "||")
    private const val singleOps = "+-*/^%<>!="

    fun tokenize(src: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        while (i < src.length) {
            val c = src[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || (c == '.' && i + 1 < src.length && src[i + 1].isDigit()) -> {
                    val start = i
                    var seenDot = false
                    while (i < src.length && (src[i].isDigit() || (src[i] == '.' && !seenDot))) {
                        if (src[i] == '.') seenDot = true
                        i++
                    }
                    out.add(Token(TokType.NUM, src.substring(start, i), start))
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < src.length && (src[i].isLetterOrDigit() || src[i] == '_' || src[i] == '.')) i++
                    out.add(Token(TokType.IDENT, src.substring(start, i), start))
                }
                c == '(' -> { out.add(Token(TokType.LPAREN, "(", i)); i++ }
                c == ')' -> { out.add(Token(TokType.RPAREN, ")", i)); i++ }
                c == ',' || c == ';' -> { out.add(Token(TokType.COMMA, ",", i)); i++ }
                else -> {
                    val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
                    if (two in twoCharOps) {
                        out.add(Token(TokType.OP, two, i)); i += 2
                    } else if (singleOps.indexOf(c) >= 0) {
                        out.add(Token(TokType.OP, c.toString(), i)); i++
                    } else if (c == '×') {
                        out.add(Token(TokType.OP, "*", i)); i++
                    } else if (c == '÷') {
                        out.add(Token(TokType.OP, "/", i)); i++
                    } else if (c == '−') {
                        out.add(Token(TokType.OP, "-", i)); i++
                    } else {
                        throw FormulaError.Syntax("Kutilmagan belgi '$c'", i)
                    }
                }
            }
        }
        out.add(Token(TokType.EOF, "", src.length))
        return out
    }
}

/**
 * Rekursiv tushish parseri. Ustuvorlik (pastdan yuqoriga):
 * OR < AND < NOT < taqqoslash < +,- < *,/,% < unar minus < ^ (o'ngdan) < asosiy.
 * Chegaralar: chuqurlik ≤ 64, tugunlar ≤ 500.
 * @see REQ-FRM-01
 */
object FormulaParser {
    const val MAX_DEPTH = 64
    const val MAX_NODES = 500

    fun parse(src: String): Expr {
        if (src.isBlank()) throw FormulaError.Syntax("Formula bo'sh", 0)
        val p = P(Lexer.tokenize(src))
        val e = p.parseOr(0)
        if (p.peek().type != TokType.EOF) throw FormulaError.Syntax("Ortiqcha belgi '${p.peek().text}'", p.peek().pos)
        if (AstTools.depth(e) > MAX_DEPTH) throw FormulaError.TooComplex("Formula juda chuqur")
        if (AstTools.nodeCount(e) > MAX_NODES) throw FormulaError.TooComplex("Formula juda katta")
        return e
    }

    private class P(val toks: List<Token>) {
        var i = 0
        fun peek() = toks[i]
        fun next() = toks[i++]

        private fun guard(depth: Int) {
            if (depth > MAX_DEPTH * 2) throw FormulaError.TooComplex("Formula juda chuqur")
        }

        private fun isKeyword(t: Token, vararg kw: String) =
            t.type == TokType.IDENT && kw.any { it.equals(t.text, ignoreCase = true) }

        fun parseOr(d: Int): Expr {
            guard(d)
            var left = parseAnd(d + 1)
            while (isKeyword(peek(), "OR") || (peek().type == TokType.OP && peek().text == "||")) {
                next()
                left = Expr.Binary(BinaryOp.OR, left, parseAnd(d + 1))
            }
            return left
        }

        fun parseAnd(d: Int): Expr {
            guard(d)
            var left = parseNot(d + 1)
            while (isKeyword(peek(), "AND") || (peek().type == TokType.OP && peek().text == "&&")) {
                next()
                left = Expr.Binary(BinaryOp.AND, left, parseNot(d + 1))
            }
            return left
        }

        fun parseNot(d: Int): Expr {
            guard(d)
            if (isKeyword(peek(), "NOT") || (peek().type == TokType.OP && peek().text == "!")) {
                next()
                return Expr.Unary(UnaryOp.NOT, parseNot(d + 1))
            }
            return parseCompare(d + 1)
        }

        fun parseCompare(d: Int): Expr {
            guard(d)
            val left = parseAdd(d + 1)
            val t = peek()
            if (t.type == TokType.OP) {
                val op = when (t.text) {
                    "<" -> BinaryOp.LT; "<=" -> BinaryOp.LE; ">" -> BinaryOp.GT; ">=" -> BinaryOp.GE
                    "==", "=" -> BinaryOp.EQ; "!=" -> BinaryOp.NE
                    else -> null
                }
                if (op != null) {
                    next()
                    return Expr.Binary(op, left, parseAdd(d + 1))
                }
            }
            return left
        }

        fun parseAdd(d: Int): Expr {
            guard(d)
            var left = parseMul(d + 1)
            while (peek().type == TokType.OP && (peek().text == "+" || peek().text == "-")) {
                val op = if (next().text == "+") BinaryOp.ADD else BinaryOp.SUB
                left = Expr.Binary(op, left, parseMul(d + 1))
            }
            return left
        }

        fun parseMul(d: Int): Expr {
            guard(d)
            var left = parseUnary(d + 1)
            while (peek().type == TokType.OP && peek().text in setOf("*", "/", "%")) {
                val op = when (next().text) { "*" -> BinaryOp.MUL; "/" -> BinaryOp.DIV; else -> BinaryOp.MOD }
                left = Expr.Binary(op, left, parseUnary(d + 1))
            }
            return left
        }

        fun parseUnary(d: Int): Expr {
            guard(d)
            if (peek().type == TokType.OP && peek().text == "-") {
                next(); return Expr.Unary(UnaryOp.NEG, parseUnary(d + 1))
            }
            if (peek().type == TokType.OP && peek().text == "+") {
                next(); return parseUnary(d + 1)
            }
            return parsePow(d + 1)
        }

        fun parsePow(d: Int): Expr {
            guard(d)
            val base = parsePrimary(d + 1)
            if (peek().type == TokType.OP && peek().text == "^") {
                next()
                return Expr.Binary(BinaryOp.POW, base, parseUnary(d + 1))
            }
            return base
        }

        fun parsePrimary(d: Int): Expr {
            guard(d)
            val t = next()
            return when (t.type) {
                TokType.NUM -> Expr.Num(BigDecimal(t.text))
                TokType.LPAREN -> {
                    val e = parseOr(d + 1)
                    expect(TokType.RPAREN, ")")
                    e
                }
                TokType.IDENT -> when {
                    t.text.equals("true", true) || t.text.equals("rost", true) -> Expr.Bool(true)
                    t.text.equals("false", true) || t.text.equals("yolgon", true) -> Expr.Bool(false)
                    peek().type == TokType.LPAREN -> {
                        next()
                        val args = ArrayList<Expr>()
                        if (peek().type != TokType.RPAREN) {
                            args.add(parseOr(d + 1))
                            while (peek().type == TokType.COMMA) { next(); args.add(parseOr(d + 1)) }
                        }
                        expect(TokType.RPAREN, ")")
                        Expr.Call(t.text.uppercase(), args)
                    }
                    else -> Expr.Var(t.text)
                }
                TokType.EOF -> throw FormulaError.Syntax("Formula kutilmaganda tugadi", t.pos)
                else -> throw FormulaError.Syntax("Kutilmagan '${t.text}'", t.pos)
            }
        }

        private fun expect(type: TokType, text: String) {
            val t = next()
            if (t.type != type) throw FormulaError.Syntax("'$text' kutilgan edi", t.pos)
        }
    }
}
