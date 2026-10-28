package uz.lifeos.engine.stats

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Mustahkam statistika: median, MAD, robust z-score, EWMA. Butun sonlar (minor) ustida, BigDecimal bilan.
 * @see F08 @see N08
 */
object RobustStats {
    private val mc = MathContext.DECIMAL64

    fun median(values: List<Long>): BigDecimal? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        val n = s.size
        return if (n % 2 == 1) BigDecimal.valueOf(s[n / 2])
        else BigDecimal.valueOf(s[n / 2 - 1]).add(BigDecimal.valueOf(s[n / 2])).divide(BigDecimal(2), mc)
    }

    /** Median absolute deviation. */
    fun mad(values: List<Long>): BigDecimal? {
        val m = median(values) ?: return null
        val devs = values.map { BigDecimal.valueOf(it).subtract(m).abs() }.sorted()
        val n = devs.size
        return if (n % 2 == 1) devs[n / 2] else devs[n / 2 - 1].add(devs[n / 2]).divide(BigDecimal(2), mc)
    }

    /** Robust z = 0.6745 × (x − median) / MAD. MAD = 0 bo'lsa null. */
    fun robustZ(x: Long, history: List<Long>): BigDecimal? {
        val m = median(history) ?: return null
        val d = mad(history) ?: return null
        if (d.signum() == 0) return null
        return BigDecimal("0.6745").multiply(BigDecimal.valueOf(x).subtract(m), mc).divide(d, mc)
    }

    fun ewma(values: List<Long>, alpha: BigDecimal = BigDecimal("0.3")): BigDecimal? {
        if (values.isEmpty()) return null
        var acc = BigDecimal.valueOf(values.first())
        val beta = BigDecimal.ONE.subtract(alpha)
        for (v in values.drop(1)) acc = alpha.multiply(BigDecimal.valueOf(v), mc).add(beta.multiply(acc, mc), mc)
        return acc
    }

    fun percentile(values: List<Long>, p: Int): Long? {
        if (values.isEmpty()) return null
        require(p in 0..100)
        val s = values.sorted()
        val idx = ((p / 100.0) * (s.size - 1)).let { Math.round(it).toInt() }
        return s[idx.coerceIn(0, s.size - 1)]
    }
}

data class Anomaly(
    val current: Long,
    val median: BigDecimal,
    /** Medianadan farq foizi (masalan 38 = +38%). */
    val deltaPercent: BigDecimal,
    val z: BigDecimal,
)

/** Kategoriya bo'yicha oylik anomaliya: kamida [minHistory] davr tarixi kerak. */
object AnomalyDetector {
    fun detect(current: Long, history: List<Long>, minHistory: Int = 3, threshold: BigDecimal = BigDecimal("3.5")): Anomaly? {
        if (history.size < minHistory) return null
        val m = RobustStats.median(history) ?: return null
        if (m.signum() <= 0) return null
        val z = RobustStats.robustZ(current, history)
        val delta = BigDecimal.valueOf(current).subtract(m).multiply(BigDecimal(100)).divide(m, 1, RoundingMode.HALF_UP)
        val isAnomaly = if (z != null) z.abs() >= threshold else delta.abs() >= BigDecimal(25)
        return if (isAnomaly) Anomaly(current, m, delta, z ?: BigDecimal.ZERO) else null
    }
}
