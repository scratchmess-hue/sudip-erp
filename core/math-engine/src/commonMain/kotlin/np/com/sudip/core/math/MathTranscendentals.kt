package np.com.sudip.core.math

import kotlin.math.pow

/**
 * Marks pure scientific/transcendental helper functions (ln, exp, sqrt, chi-squared)
 * where IEEE-754 floating point is used solely for non-currency mathematical convergence.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.FILE)
@Retention(AnnotationRetention.SOURCE)
annotation class NonCurrencyMath

@NonCurrencyMath
object MathTranscendentals {
    fun pow(base: Double, exp: Double): Double = base.pow(exp)
    fun ln(x: Double): Double = kotlin.math.ln(x)
    fun exp(x: Double): Double = kotlin.math.exp(x)
    fun sqrt(x: Double): Double = kotlin.math.sqrt(x)
    fun abs(x: Double): Double = kotlin.math.abs(x)
    fun log10(x: Double): Double = kotlin.math.log10(x)

    fun solveIrrNewtonRaphson(
        flows: DoubleArray,
        initialGuess: Double,
        maxIterations: Int,
        epsilon: Double,
    ): Long {
        var r = initialGuess
        for (iter in 0 until maxIterations) {
            var f = 0.0
            var df = 0.0
            val base = 1.0 + r
            if (base <= 1e-6) {
                r = 0.01
                continue
            }
            for (t in flows.indices) {
                val denom = pow(base, t.toDouble())
                f += flows[t] / denom
                if (t > 0) {
                    df -= t * flows[t] / (denom * base)
                }
            }
            if (abs(f) < epsilon) {
                return kotlin.math.round(r * 100.0 * 10000.0).toLong()
            }
            if (abs(df) < 1e-12) break
            val nextR = r - f / df
            r = if (nextR <= -0.999 || nextR > 100.0) {
                (r + nextR.coerceIn(-0.99, 10.0)) / 2.0
            } else {
                nextR
            }
        }
        return kotlin.math.round(r * 100.0 * 10000.0).toLong()
    }
}
