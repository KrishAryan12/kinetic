package dev.kinetic.analytics

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Small, dependency-free statistics used by Explore. Every function is deterministic and unit-tested. */
object Stats {
    fun mean(xs: List<Double>) = if (xs.isEmpty()) Double.NaN else xs.sum() / xs.size

    fun sd(xs: List<Double>): Double {
        if (xs.size < 2) return Double.NaN
        val m = mean(xs); return sqrt(xs.sumOf { (it - m) * (it - m) } / (xs.size - 1))
    }

    /** Ranks 1..n, ties get their average rank. */
    fun ranks(xs: List<Double>): DoubleArray {
        val idx = xs.indices.sortedBy { xs[it] }
        val r = DoubleArray(xs.size)
        var i = 0
        while (i < idx.size) {
            var j = i
            while (j + 1 < idx.size && xs[idx[j + 1]] == xs[idx[i]]) j++
            val avg = (i + j) / 2.0 + 1
            for (k in i..j) r[idx[k]] = avg
            i = j + 1
        }
        return r
    }

    fun pearson(x: DoubleArray, y: DoubleArray): Double {
        val n = x.size; if (n < 3) return Double.NaN
        val mx = x.average(); val my = y.average()
        var sxy = 0.0; var sxx = 0.0; var syy = 0.0
        for (i in 0 until n) { val a = x[i] - mx; val b = y[i] - my; sxy += a * b; sxx += a * a; syy += b * b }
        return if (sxx == 0.0 || syy == 0.0) Double.NaN else sxy / sqrt(sxx * syy)
    }

    /** Spearman's ρ (Pearson on average ranks). NaN if either side is constant. */
    fun spearman(x: List<Double>, y: List<Double>): Double = pearson(ranks(x), ranks(y))

    /** Two-sided p for a correlation r with n pairs (t = r·√((n−2)/(1−r²)), Student t with n−2 df). */
    fun corrP(r: Double, n: Int): Double {
        if (r.isNaN() || n < 4) return 1.0
        if (abs(r) >= 1.0) return 0.0
        val df = n - 2.0
        val t = r * sqrt(df / (1 - r * r))
        return studentP(t, df)
    }

    /** Two-sided p-value of Student's t. */
    fun studentP(t: Double, df: Double): Double = betai(df / 2, 0.5, df / (df + t * t)).coerceIn(0.0, 1.0)

    /** Welch's t-test, two-sided p. */
    fun welchP(a: List<Double>, b: List<Double>): Double {
        if (a.size < 2 || b.size < 2) return 1.0
        val va = sd(a).let { it * it } / a.size; val vb = sd(b).let { it * it } / b.size
        if (va + vb == 0.0) return if (mean(a) == mean(b)) 1.0 else 0.0
        val t = (mean(a) - mean(b)) / sqrt(va + vb)
        val df = (va + vb) * (va + vb) / (va * va / (a.size - 1) + vb * vb / (b.size - 1))
        return studentP(t, df)
    }

    /** Benjamini–Hochberg q-values, same order as [ps]. */
    fun bh(ps: List<Double>): List<Double> {
        val m = ps.size; if (m == 0) return emptyList()
        val order = ps.indices.sortedBy { ps[it] }
        val q = DoubleArray(m)
        var running = 1.0
        for (k in m - 1 downTo 0) {
            val i = order[k]
            running = min(running, ps[i] * m / (k + 1))
            q[i] = running
        }
        return q.toList()
    }

    /** Theil–Sen slope (median of pairwise slopes): robust to outliers. */
    fun theilSen(x: List<Double>, y: List<Double>): Double? {
        val s = ArrayList<Double>()
        for (i in x.indices) for (j in i + 1 until x.size) if (x[j] != x[i]) s += (y[j] - y[i]) / (x[j] - x[i])
        return if (s.isEmpty()) null else Baseline.median(s)
    }

    // --- Regularised incomplete beta (Numerical Recipes, 3rd ed., §6.4) ---
    fun betai(a: Double, b: Double, x: Double): Double {
        if (x <= 0) return 0.0
        if (x >= 1) return 1.0
        val bt = exp(lgamma(a + b) - lgamma(a) - lgamma(b) + a * ln(x) + b * ln(1 - x))
        return if (x < (a + 1) / (a + b + 2)) bt * betacf(a, b, x) / a else 1 - bt * betacf(b, a, 1 - x) / b
    }

    private fun betacf(a: Double, b: Double, x: Double): Double {
        val fpmin = 1e-300
        val qab = a + b; val qap = a + 1; val qam = a - 1
        var c = 1.0; var d = 1 - qab * x / qap
        if (abs(d) < fpmin) d = fpmin
        d = 1 / d; var h = d
        for (m in 1..300) {
            val m2 = 2 * m
            var aa = m * (b - m) * x / ((qam + m2) * (a + m2))
            d = 1 + aa * d; if (abs(d) < fpmin) d = fpmin
            c = 1 + aa / c; if (abs(c) < fpmin) c = fpmin
            d = 1 / d; h *= d * c
            aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
            d = 1 + aa * d; if (abs(d) < fpmin) d = fpmin
            c = 1 + aa / c; if (abs(c) < fpmin) c = fpmin
            d = 1 / d; val del = d * c; h *= del
            if (abs(del - 1) < 1e-12) break
        }
        return h
    }

    /** ln Γ(x), Lanczos approximation (g = 7, n = 9). */
    fun lgamma(x: Double): Double {
        if (x < 0.5) return ln(Math.PI / abs(kotlin.math.sin(Math.PI * x))) - lgamma(1 - x)
        val g = 7.0
        val c = doubleArrayOf(0.99999999999980993, 676.5203681218851, -1259.1392167224028, 771.32342877765313,
            -176.61502916214059, 12.507343278686905, -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7)
        val xx = x - 1
        var a = c[0]
        val t = xx + g + 0.5
        for (i in 1 until 9) a += c[i] / (xx + i)
        return 0.5 * ln(2 * Math.PI) + (xx + 0.5) * ln(t) - t + ln(a)
    }

    fun clamp01(x: Double) = max(0.0, min(1.0, x))
}
