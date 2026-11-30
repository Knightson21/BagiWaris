package com.luthfikarim.bagiwaris.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/**
 * Exact rational fraction backed by [BigInteger] to guarantee zero floating-point drift
 * in Islamic inheritance (Ilmu Faraid) calculations.
 */
data class Fraction(
    val numerator: BigInteger,
    val denominator: BigInteger
) : Comparable<Fraction> {

    init {
        require(denominator != BigInteger.ZERO) { "Denominator cannot be zero" }
    }

    val isZero: Boolean get() = numerator == BigInteger.ZERO
    val isPositive: Boolean get() = numerator > BigInteger.ZERO

    operator fun plus(other: Fraction): Fraction =
        of(
            numerator * other.denominator + other.numerator * denominator,
            denominator * other.denominator
        )

    operator fun minus(other: Fraction): Fraction =
        of(
            numerator * other.denominator - other.numerator * denominator,
            denominator * other.denominator
        )

    operator fun times(other: Fraction): Fraction =
        of(numerator * other.numerator, denominator * other.denominator)

    operator fun times(scalar: Int): Fraction =
        of(numerator * BigInteger.valueOf(scalar.toLong()), denominator)

    operator fun div(other: Fraction): Fraction {
        require(!other.isZero) { "Cannot divide by zero fraction" }
        return of(numerator * other.denominator, denominator * other.numerator)
    }

    operator fun div(scalar: Int): Fraction {
        require(scalar != 0) { "Cannot divide by zero" }
        return of(numerator, denominator * BigInteger.valueOf(scalar.toLong()))
    }

    override fun compareTo(other: Fraction): Int =
        (numerator * other.denominator).compareTo(other.numerator * denominator)

    fun toDouble(): Double {
        if (isZero) return 0.0
        val bdNum = BigDecimal(numerator)
        val bdDen = BigDecimal(denominator)
        return bdNum.divide(bdDen, MathContext.DECIMAL128).toDouble()
    }

    fun toPercentage(): Double = toDouble() * 100.0

    fun multiplyAmount(totalAmount: Double): Double {
        if (isZero || totalAmount == 0.0) return 0.0
        val amount = BigDecimal.valueOf(totalAmount)
        return amount
            .multiply(BigDecimal(numerator))
            .divide(BigDecimal(denominator), 6, RoundingMode.HALF_UP)
            .toDouble()
    }

    fun toDisplayString(): String {
        if (isZero) return "0"
        if (denominator == BigInteger.ONE) return numerator.toString()
        return "$numerator/$denominator"
    }

    override fun toString(): String = toDisplayString()

    companion object {
        val ZERO = Fraction(BigInteger.ZERO, BigInteger.ONE)
        val ONE = Fraction(BigInteger.ONE, BigInteger.ONE)
        val HALF = of(1, 2)
        val THIRD = of(1, 3)
        val TWO_THIRDS = of(2, 3)
        val QUARTER = of(1, 4)
        val SIXTH = of(1, 6)
        val EIGHTH = of(1, 8)

        fun of(num: Long, den: Long = 1L): Fraction =
            of(BigInteger.valueOf(num), BigInteger.valueOf(den))

        fun of(num: Int, den: Int = 1): Fraction =
            of(BigInteger.valueOf(num.toLong()), BigInteger.valueOf(den.toLong()))

        fun of(num: BigInteger, den: BigInteger): Fraction {
            require(den != BigInteger.ZERO) { "Denominator cannot be zero" }
            if (num == BigInteger.ZERO) return ZERO
            val sign = if (den < BigInteger.ZERO) BigInteger.valueOf(-1) else BigInteger.ONE
            val n = num * sign
            val d = den * sign
            val g = n.abs().gcd(d)
            return Fraction(n / g, d / g)
        }

        fun lcm(a: BigInteger, b: BigInteger): BigInteger {
            if (a == BigInteger.ZERO || b == BigInteger.ZERO) return BigInteger.ONE
            val absA = a.abs()
            val absB = b.abs()
            return (absA / absA.gcd(absB)) * absB
        }

        fun lcmOfDenominators(fractions: Collection<Fraction>): Int {
            if (fractions.isEmpty()) return 1
            var result = BigInteger.ONE
            for (f in fractions) {
                if (!f.isZero) {
                    result = lcm(result, f.denominator)
                }
            }
            return result.toInt()
        }
    }
}
