package uz.lifeos.app.core.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import uz.lifeos.app.R
import java.time.LocalDate
import java.time.YearMonth

/** Sanalar odamcha yoziladi: «Bugun», «Kecha», «5-yanvar», boshqa yil bo'lsa «5-yanvar 2026». */
object DateText {
    /** Sinovda almashtiriladi. */
    var today: () -> LocalDate = { LocalDate.now() }

    private fun month(ctx: Context, m: Int) = ctx.getString(R.string.months).split(',')[m - 1]

    fun day(ctx: Context, d: LocalDate, today: LocalDate = this.today()): String = when (d) {
        today -> ctx.getString(R.string.today)
        today.minusDays(1) -> ctx.getString(R.string.yesterday)
        today.plusDays(1) -> ctx.getString(R.string.tomorrow)
        else -> exact(ctx, d, today)
    }

    fun exact(ctx: Context, d: LocalDate, today: LocalDate = this.today()): String {
        val base = ctx.getString(R.string.date_day_month, d.dayOfMonth, month(ctx, d.monthValue))
        return if (d.year == today.year) base else "$base ${d.year}"
    }

    fun month(ctx: Context, m: YearMonth, today: LocalDate = this.today()): String {
        val name = ctx.getString(R.string.months_title).split(',')[m.monthValue - 1]
        return if (m.year == today.year) name else "$name ${m.year}"
    }

    fun day(ctx: Context, iso: String): String = day(ctx, LocalDate.parse(iso))
}

@Composable
fun dayText(d: LocalDate): String = DateText.day(LocalContext.current, d)
