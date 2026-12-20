package com.ultron.ai.brain

import java.util.Locale

object Calc {
    fun normalize(s: String): String = s.lowercase(Locale.ROOT)
        .replace("multiplied by", "*").replace("divided by", "/").replace("times", "*")
        .replace("plus", "+").replace("minus", "-").replace("into", "*")
        .replace("×", "*").replace("÷", "/").replace(Regex("(?<=[\\d)])\\s*x\\s*(?=[\\d(])"), "*")
        .replace(",", "").replace("?", "").trim()

    fun eval(src: String): Double {
        val p = P(normalize(src))
        val v = p.expr()
        p.ws()
        if (p.i < p.s.length) throw IllegalArgumentException("bad expression")
        return v
    }

    fun format(d: Double): String =
        if (d == Math.floor(d) && Math.abs(d) < 1e15) d.toLong().toString()
        else String.format(Locale.US, "%.6f", d).trimEnd('0').trimEnd('.')

    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i] == ' ') i++ }
        fun expr(): Double {
            var v = term()
            while (true) {
                ws()
                if (i < s.length && (s[i] == '+' || s[i] == '-')) {
                    val op = s[i++]; val r = term(); v = if (op == '+') v + r else v - r
                } else return v
            }
        }
        fun term(): Double {
            var v = power()
            while (true) {
                ws()
                if (i < s.length && (s[i] == '*' || s[i] == '/')) {
                    val op = s[i++]; val r = power()
                    if (op == '/' && r == 0.0) throw ArithmeticException("zero se divide nahi hota")
                    v = if (op == '*') v * r else v / r
                } else return v
            }
        }
        fun power(): Double {
            val b = unary(); ws()
            if (i < s.length && s[i] == '^') { i++; return Math.pow(b, power()) }
            return b
        }
        fun unary(): Double {
            ws()
            if (i < s.length && s[i] == '-') { i++; return -unary() }
            if (i < s.length && s[i] == '+') { i++; return unary() }
            return postfix()
        }
        fun postfix(): Double {
            var v = atom(); ws()
            while (i < s.length && s[i] == '%') { i++; v /= 100.0; ws() }
            return v
        }
        fun atom(): Double {
            ws()
            if (i >= s.length) throw IllegalArgumentException("unexpected end")
            if (s[i] == '(') {
                i++; val v = expr(); ws()
                if (i >= s.length || s[i] != ')') throw IllegalArgumentException("missing )")
                i++; return v
            }
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (st == i) throw IllegalArgumentException("number expected")
            return s.substring(st, i).toDouble()
        }
    }
}
