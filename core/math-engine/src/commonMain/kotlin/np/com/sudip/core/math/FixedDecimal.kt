package np.com.sudip.core.math

import kotlinx.serialization.Serializable

/**
 * Explicit rounding modes for statutory and accounting calculations.
 */
enum class RoundingMode {
    HALF_UP,
    HALF_EVEN,
    DOWN,
    UP,
}

/**
 * Overflow-checked exact integer minor-unit currency representation (1/100th base unit, e.g. paisa).
 * Zero Float or Double is ever used.
 */
@Serializable
data class Money(
    val paisa: Long,
    val currency: String = "NPR",
) : Comparable<Money> {

    operator fun plus(other: Money): Money {
        require(currency == other.currency) { "Currency mismatch: $currency vs ${other.currency}" }
        return Money(safeAdd(paisa, other.paisa), currency)
    }

    operator fun minus(other: Money): Money {
        require(currency == other.currency) { "Currency mismatch: $currency vs ${other.currency}" }
        return Money(safeSubtract(paisa, other.paisa), currency)
    }

    operator fun unaryMinus(): Money = Money(safeNegate(paisa), currency)

    operator fun times(quantity: Long): Money = Money(safeMultiply(paisa, quantity), currency)

    /**
     * Multiplies this Money by a FixedDecimal factor and rounds to nearest paisa.
     */
    fun timesDecimal(factor: FixedDecimal, rounding: RoundingMode = RoundingMode.HALF_UP): Money {
        val scaledPaisa = FixedDecimal.fromScaled(paisa, 0) * factor
        return Money(scaledPaisa.roundToLong(0, rounding), currency)
    }

    /**
     * Computes percentage where [percentDecimal] is e.g. FixedDecimal.parse("13") for 13%.
     */
    fun percent(percentDecimal: FixedDecimal, rounding: RoundingMode = RoundingMode.HALF_UP): Money {
        val ratio = percentDecimal.divide(FixedDecimal.fromLong(100), scale = 12, rounding = rounding)
        return timesDecimal(ratio, rounding)
    }

    /**
     * Divides this Money into [divisor] parts, returning rounded quotient.
     */
    fun divRound(divisor: Long, rounding: RoundingMode = RoundingMode.HALF_UP): Money {
        require(divisor != 0L) { "Division by zero" }
        val q = FixedDecimal.fromScaled(paisa, 0).divide(FixedDecimal.fromLong(divisor), 0, rounding)
        return Money(q.roundToLong(0, rounding), currency)
    }

    /**
     * Pro-rata allocation across weights guaranteeing sum(allocated) == this.paisa (0 paisa drift).
     */
    fun allocateProRata(weights: List<Long>): List<Money> {
        require(weights.isNotEmpty()) { "Weights must not be empty" }
        val totalWeight = weights.fold(0L) { acc, w ->
            require(w >= 0L) { "Weight must be non-negative: $w" }
            safeAdd(acc, w)
        }
        require(totalWeight > 0L) { "Total weight must be positive" }

        val shares = MutableList(weights.size) { 0L }
        var allocated = 0L
        for (i in weights.indices) {
            val share = FixedDecimal.fromScaled(paisa, 0)
                .times(FixedDecimal.fromLong(weights[i]))
                .divide(FixedDecimal.fromLong(totalWeight), 0, RoundingMode.DOWN)
                .roundToLong(0, RoundingMode.DOWN)
            shares[i] = share
            allocated = safeAdd(allocated, share)
        }
        var remainder = safeSubtract(paisa, allocated)
        val step = if (remainder >= 0L) 1L else -1L
        var idx = 0
        while (remainder != 0L) {
            if (weights[idx] > 0L) {
                shares[idx] = safeAdd(shares[idx], step)
                remainder -= step
            }
            idx = (idx + 1) % weights.size
        }
        return shares.map { Money(it, currency) }
    }

    fun abs(): Money = Money(if (paisa < 0) safeNegate(paisa) else paisa, currency)

    fun isZero(): Boolean = paisa == 0L
    fun isPositive(): Boolean = paisa > 0L
    fun isNegative(): Boolean = paisa < 0L

    fun toMajorString(): String {
        val sign = if (paisa < 0) "-" else ""
        val absVal = if (paisa == Long.MIN_VALUE) {
            throw ArithmeticException("Overflow converting Long.MIN_VALUE")
        } else if (paisa < 0) -paisa else paisa
        val major = absVal / 100L
        val minor = (absVal % 100L).toString().padStart(2, '0')
        return "$sign$major.$minor"
    }

    override fun compareTo(other: Money): Int {
        require(currency == other.currency) { "Currency mismatch: $currency vs ${other.currency}" }
        return paisa.compareTo(other.paisa)
    }

    companion object {
        val ZERO_NPR = Money(0L, "NPR")

        fun npr(rupees: Long, paisa: Int = 0): Money {
            require(paisa in -99..99) { "Paisa must be in -99..99" }
            val total = safeAdd(safeMultiply(rupees, 100L), paisa.toLong())
            return Money(total, "NPR")
        }

        fun of(major: Long, minor: Int = 0, currency: String = "NPR"): Money {
            require(minor in -99..99) { "Minor unit must be in -99..99" }
            val total = safeAdd(safeMultiply(major, 100L), minor.toLong())
            return Money(total, currency)
        }

        fun parse(text: String, currency: String = "NPR"): Money {
            val dec = FixedDecimal.parse(text).rescale(2, RoundingMode.HALF_UP)
            return Money(dec.rawDigits.toLong(), currency)
        }

        fun sum(items: Iterable<Money>, currency: String = "NPR"): Money {
            var total = 0L
            for (item in items) {
                require(item.currency == currency) { "Currency mismatch: ${item.currency} vs $currency" }
                total = safeAdd(total, item.paisa)
            }
            return Money(total, currency)
        }

        fun safeAdd(a: Long, b: Long): Long {
            val r = a + b
            if (((a xor r) and (b xor r)) < 0L) {
                throw ArithmeticException("Money overflow in $a + $b")
            }
            return r
        }

        fun safeSubtract(a: Long, b: Long): Long {
            val r = a - b
            if (((a xor b) and (a xor r)) < 0L) {
                throw ArithmeticException("Money overflow in $a - $b")
            }
            return r
        }

        fun safeNegate(a: Long): Long {
            if (a == Long.MIN_VALUE) throw ArithmeticException("Money overflow negating Long.MIN_VALUE")
            return -a
        }

        fun safeMultiply(a: Long, b: Long): Long {
            if (a == 0L || b == 0L) return 0L
            val r = a * b
            if (r / b != a || (a == Long.MIN_VALUE && b == -1L) || (b == Long.MIN_VALUE && a == -1L)) {
                throw ArithmeticException("Money overflow in $a * $b")
            }
            return r
        }
    }
}

/**
 * Pure Kotlin Multiplatform arbitrary-precision signed decimal.
 * Backed by an exact base-10^9 BigInt representation so there is zero Float/Double usage.
 */
@Serializable
data class FixedDecimal(
    val unscaled: BigInt,
    val scale: Int,
) : Comparable<FixedDecimal> {

    init {
        require(scale >= 0) { "Scale must be >= 0, got $scale" }
    }

    operator fun plus(other: FixedDecimal): FixedDecimal {
        val targetScale = maxOf(scale, other.scale)
        val a = unscaled * BigInt.pow10(targetScale - scale)
        val b = other.unscaled * BigInt.pow10(targetScale - other.scale)
        return FixedDecimal(a + b, targetScale)
    }

    operator fun minus(other: FixedDecimal): FixedDecimal {
        val targetScale = maxOf(scale, other.scale)
        val a = unscaled * BigInt.pow10(targetScale - scale)
        val b = other.unscaled * BigInt.pow10(targetScale - other.scale)
        return FixedDecimal(a - b, targetScale)
    }

    operator fun unaryMinus(): FixedDecimal = FixedDecimal(-unscaled, scale)

    operator fun times(other: FixedDecimal): FixedDecimal =
        FixedDecimal(unscaled * other.unscaled, scale + other.scale)

    fun divide(
        other: FixedDecimal,
        scale: Int = 12,
        rounding: RoundingMode = RoundingMode.HALF_UP,
    ): FixedDecimal {
        require(!other.unscaled.isZero()) { "Division by zero" }
        require(scale >= 0) { "Scale must be >= 0" }
        val shift = scale + other.scale - this.scale
        val (num, den) = if (shift >= 0) {
            (this.unscaled * BigInt.pow10(shift)) to other.unscaled
        } else {
            this.unscaled to (other.unscaled * BigInt.pow10(-shift))
        }
        val q = BigInt.divideWithRounding(num, den, rounding)
        return FixedDecimal(q, scale)
    }

    fun rescale(newScale: Int, rounding: RoundingMode = RoundingMode.HALF_UP): FixedDecimal {
        require(newScale >= 0) { "Scale must be >= 0" }
        return when {
            newScale == scale -> this
            newScale > scale -> FixedDecimal(unscaled * BigInt.pow10(newScale - scale), newScale)
            else -> {
                val factor = BigInt.pow10(scale - newScale)
                FixedDecimal(BigInt.divideWithRounding(unscaled, factor, rounding), newScale)
            }
        }
    }

    fun pow(exponent: Int, scale: Int = 16, rounding: RoundingMode = RoundingMode.HALF_UP): FixedDecimal {
        require(exponent >= 0) { "Exponent must be >= 0" }
        var result = ONE
        var base = this
        var exp = exponent
        while (exp > 0) {
            if ((exp and 1) == 1) {
                result = (result * base).rescaleIfNeeded(scale + 8, rounding)
            }
            exp = exp shr 1
            if (exp > 0) {
                base = (base * base).rescaleIfNeeded(scale + 8, rounding)
            }
        }
        return result.rescale(scale, rounding)
    }

    private fun rescaleIfNeeded(maxScale: Int, rounding: RoundingMode): FixedDecimal =
        if (scale > maxScale) rescale(maxScale, rounding) else this

    fun roundToLong(targetScale: Int = 0, rounding: RoundingMode = RoundingMode.HALF_UP): Long =
        rescale(targetScale, rounding).unscaled.toLong()

    val rawDigits: BigInt get() = unscaled

    fun isZero(): Boolean = unscaled.isZero()
    fun isPositive(): Boolean = unscaled.sign > 0
    fun isNegative(): Boolean = unscaled.sign < 0
    fun abs(): FixedDecimal = if (unscaled.sign < 0) FixedDecimal(-unscaled, scale) else this

    fun toPlainString(): String {
        if (unscaled.isZero()) {
            return if (scale == 0) "0" else "0." + "0".repeat(scale)
        }
        val sign = if (unscaled.sign < 0) "-" else ""
        val digits = unscaled.abs().toString()
        if (scale == 0) return "$sign$digits"
        return if (digits.length <= scale) {
            val padded = "0".repeat(scale - digits.length) + digits
            "$sign" + "0.$padded"
        } else {
            val split = digits.length - scale
            "$sign${digits.substring(0, split)}.${digits.substring(split)}"
        }
    }

    override fun compareTo(other: FixedDecimal): Int {
        val targetScale = maxOf(scale, other.scale)
        val a = unscaled * BigInt.pow10(targetScale - scale)
        val b = other.unscaled * BigInt.pow10(targetScale - other.scale)
        return a.compareTo(b)
    }

    companion object {
        val ZERO = FixedDecimal(BigInt.ZERO, 0)
        val ONE = FixedDecimal(BigInt.ONE, 0)

        fun fromLong(value: Long): FixedDecimal = FixedDecimal(BigInt.fromLong(value), 0)

        fun fromScaled(value: Long, scale: Int): FixedDecimal = FixedDecimal(BigInt.fromLong(value), scale)

        fun fromMoney(money: Money): FixedDecimal = FixedDecimal(BigInt.fromLong(money.paisa), 2)

        fun parse(text: String): FixedDecimal {
            val trimmed = text.trim()
            require(trimmed.isNotEmpty()) { "Empty decimal string" }
            val negative = trimmed.startsWith("-")
            val unsigned = if (negative || trimmed.startsWith("+")) trimmed.substring(1) else trimmed
            val parts = unsigned.split(".")
            require(parts.size <= 2) { "Invalid decimal: $text" }
            val intPart = parts[0].ifEmpty { "0" }
            val fracPart = if (parts.size == 2) parts[1] else ""
            require(intPart.all { it.isDigit() } && fracPart.all { it.isDigit() }) { "Invalid decimal: $text" }
            val combined = (intPart + fracPart).trimStart('0').ifEmpty { "0" }
            val big = BigInt.parse(if (negative && combined != "0") "-$combined" else combined)
            return FixedDecimal(big, fracPart.length)
        }
    }
}

/**
 * Pure KMP arbitrary-precision signed integer in base 10^9 limbs.
 */
@Serializable
data class BigInt(
    val sign: Int, // -1, 0, +1
    val limbs: IntArray, // little-endian base 1_000_000_000
) : Comparable<BigInt> {

    fun isZero(): Boolean = sign == 0

    fun abs(): BigInt = if (sign < 0) BigInt(1, limbs) else this

    operator fun unaryMinus(): BigInt = if (sign == 0) this else BigInt(-sign, limbs)

    operator fun plus(other: BigInt): BigInt {
        if (this.sign == 0) return other
        if (other.sign == 0) return this
        if (this.sign == other.sign) {
            return BigInt(this.sign, addMag(this.limbs, other.limbs))
        }
        val cmp = compareMag(this.limbs, other.limbs)
        return when {
            cmp == 0 -> ZERO
            cmp > 0 -> BigInt(this.sign, subMag(this.limbs, other.limbs))
            else -> BigInt(other.sign, subMag(other.limbs, this.limbs))
        }
    }

    operator fun minus(other: BigInt): BigInt = this + (-other)

    operator fun times(other: BigInt): BigInt {
        if (this.sign == 0 || other.sign == 0) return ZERO
        val res = IntArray(this.limbs.size + other.limbs.size)
        for (i in this.limbs.indices) {
            var carry = 0L
            val a = this.limbs[i].toLong()
            for (j in other.limbs.indices) {
                val prod = a * other.limbs[j].toLong() + res[i + j].toLong() + carry
                res[i + j] = (prod % BASE).toInt()
                carry = prod / BASE
            }
            if (carry > 0L) {
                res[i + other.limbs.size] += carry.toInt()
            }
        }
        return normalize(this.sign * other.sign, res)
    }

    operator fun div(other: BigInt): BigInt = divRem(other).first

    operator fun rem(other: BigInt): BigInt = divRem(other).second

    fun divRem(other: BigInt): Pair<BigInt, BigInt> {
        require(other.sign != 0) { "Division by zero" }
        if (this.sign == 0) return ZERO to ZERO
        val cmp = compareMag(this.limbs, other.limbs)
        if (cmp < 0) return ZERO to this
        if (cmp == 0) return fromLong((this.sign * other.sign).toLong()) to ZERO

        // Long division in decimal digits for rock-solid correctness across arbitrary sizes
        val aStr = this.abs().toString()
        val divisor = other.abs()
        val qDigits = StringBuilder()
        var current = ZERO
        for (ch in aStr) {
            current = current * TEN + fromLong((ch - '0').toLong())
            // Binary search digit 0..9
            var lo = 0
            var hi = 9
            var best = 0
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val prod = divisor * fromLong(mid.toLong())
                if (prod <= current) {
                    best = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            qDigits.append(('0'.code + best).toChar())
            current -= divisor * fromLong(best.toLong())
        }
        val qAbs = parse(qDigits.toString())
        val q = if (this.sign * other.sign < 0 && !qAbs.isZero()) -qAbs else qAbs
        val r = if (this.sign < 0 && !current.isZero()) -current else current
        return q to r
    }

    fun toLong(): Long {
        if (sign == 0) return 0L
        var acc = 0L
        for (i in limbs.indices.reversed()) {
            acc = Money.safeAdd(Money.safeMultiply(acc, BASE), limbs[i].toLong())
        }
        return if (sign < 0) Money.safeNegate(acc) else acc
    }

    override fun toString(): String {
        if (sign == 0) return "0"
        val sb = StringBuilder()
        if (sign < 0) sb.append('-')
        sb.append(limbs.last())
        for (i in limbs.size - 2 downTo 0) {
            sb.append(limbs[i].toString().padStart(9, '0'))
        }
        return sb.toString()
    }

    override fun compareTo(other: BigInt): Int {
        if (this.sign != other.sign) return this.sign.compareTo(other.sign)
        if (this.sign == 0) return 0
        return this.sign * compareMag(this.limbs, other.limbs)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BigInt) return false
        return sign == other.sign && limbs.contentEquals(other.limbs)
    }

    override fun hashCode(): Int = 31 * sign + limbs.contentHashCode()

    companion object {
        private const val BASE = 1_000_000_000L
        val ZERO = BigInt(0, IntArray(0))
        val ONE = BigInt(1, intArrayOf(1))
        val TWO = BigInt(1, intArrayOf(2))
        val TEN = BigInt(1, intArrayOf(10))

        fun fromLong(value: Long): BigInt {
            if (value == 0L) return ZERO
            if (value == Long.MIN_VALUE) return parse("-9223372036854775808")
            val sign = if (value < 0) -1 else 1
            var v = if (value < 0) -value else value
            val list = mutableListOf<Int>()
            while (v > 0L) {
                list.add((v % BASE).toInt())
                v /= BASE
            }
            return BigInt(sign, list.toIntArray())
        }

        fun parse(text: String): BigInt {
            val s = text.trim()
            if (s == "0" || s == "-0" || s == "+0") return ZERO
            val sign = if (s.startsWith("-")) -1 else 1
            val digits = (if (s.startsWith("-") || s.startsWith("+")) s.substring(1) else s)
                .trimStart('0')
            if (digits.isEmpty()) return ZERO
            val limbs = mutableListOf<Int>()
            var end = digits.length
            while (end > 0) {
                val start = maxOf(0, end - 9)
                limbs.add(digits.substring(start, end).toInt())
                end = start
            }
            return normalize(sign, limbs.toIntArray())
        }

        fun pow10(n: Int): BigInt {
            require(n >= 0) { "Negative exponent: $n" }
            if (n == 0) return ONE
            val zeroLimbs = n / 9
            val rem = n % 9
            var top = 1
            repeat(rem) { top *= 10 }
            val arr = IntArray(zeroLimbs + 1)
            arr[zeroLimbs] = top
            return BigInt(1, arr)
        }

        fun divideWithRounding(num: BigInt, den: BigInt, rounding: RoundingMode): BigInt {
            val (q, r) = num.divRem(den)
            if (r.isZero()) return q
            val resultSign = num.sign * den.sign
            val absR2 = r.abs() * TWO
            val absDen = den.abs()
            val cmp = absR2.compareTo(absDen)
            val increment = when (rounding) {
                RoundingMode.DOWN -> false
                RoundingMode.UP -> true
                RoundingMode.HALF_UP -> cmp >= 0
                RoundingMode.HALF_EVEN -> {
                    if (cmp > 0) true
                    else if (cmp < 0) false
                    else (q.limbs.firstOrNull() ?: 0) % 2 != 0
                }
            }
            return if (increment) {
                if (resultSign >= 0) q + ONE else q - ONE
            } else {
                q
            }
        }

        private fun normalize(sign: Int, raw: IntArray): BigInt {
            var last = raw.size - 1
            while (last >= 0 && raw[last] == 0) last--
            return if (last < 0) ZERO else BigInt(sign, raw.copyOf(last + 1))
        }

        private fun compareMag(a: IntArray, b: IntArray): Int {
            if (a.size != b.size) return a.size.compareTo(b.size)
            for (i in a.indices.reversed()) {
                if (a[i] != b[i]) return a[i].compareTo(b[i])
            }
            return 0
        }

        private fun addMag(a: IntArray, b: IntArray): IntArray {
            val max = maxOf(a.size, b.size)
            val res = IntArray(max + 1)
            var carry = 0L
            for (i in 0 until max) {
                val sum = (if (i < a.size) a[i].toLong() else 0L) +
                    (if (i < b.size) b[i].toLong() else 0L) + carry
                res[i] = (sum % BASE).toInt()
                carry = sum / BASE
            }
            if (carry > 0L) res[max] = carry.toInt()
            var last = res.size - 1
            while (last >= 0 && res[last] == 0) last--
            return if (last < 0) IntArray(0) else res.copyOf(last + 1)
        }

        private fun subMag(a: IntArray, b: IntArray): IntArray {
            val res = IntArray(a.size)
            var borrow = 0L
            for (i in a.indices) {
                var diff = a[i].toLong() - (if (i < b.size) b[i].toLong() else 0L) - borrow
                if (diff < 0L) {
                    diff += BASE
                    borrow = 1L
                } else {
                    borrow = 0L
                }
                res[i] = diff.toInt()
            }
            var last = res.size - 1
            while (last >= 0 && res[last] == 0) last--
            return if (last < 0) IntArray(0) else res.copyOf(last + 1)
        }
    }
}
