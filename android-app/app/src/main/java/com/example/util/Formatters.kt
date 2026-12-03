package com.example.util

import com.example.data.local.ExpiryStatus
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object Formatters {
    private val numberFormat: NumberFormat = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }

    // Working screens show money in WHOLE rupees only (Asif's rule: the
    // business never deals in paisas). Documents (invoice PDF, printed
    // receipts) do NOT use this formatter: InvoicePdfGenerator keeps its
    // own 2-decimal document formatting.
    private val wholeNumberFormat: NumberFormat = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 0
    }

    private val shortDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
    private val monthYearFormat = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
    private val shortMonthFormat = SimpleDateFormat("MMM", Locale.ENGLISH)
    private val dateTimeFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
    private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun formatPkr(amount: Double, currencySymbol: String = "Rs."): String {
        val sym = currencySymbol.trim().ifBlank { "Rs." }
        val prefix = if (amount < 0) "-$sym " else "$sym "
        return prefix + wholeNumberFormat.format(abs(amount))
    }

    /**
     * DOCUMENT money format (invoice views, printed receipt previews):
     * keeps the pre-whole-rupee rendering, up to 2 fraction digits.
     * Working screens must use formatPkr/formatWhole instead.
     */
    fun formatDocPkr(amount: Double, currencySymbol: String = "Rs."): String {
        val sym = currencySymbol.trim().ifBlank { "Rs." }
        val prefix = if (amount < 0) "-$sym " else "$sym "
        return prefix + numberFormat.format(abs(amount))
    }

    /** Whole rupees, grouped, no currency symbol (money text on working screens). */
    fun formatWhole(amount: Double): String {
        val sign = if (amount < 0) "-" else ""
        return sign + wholeNumberFormat.format(abs(amount))
    }

    /** Whole rupees as a plain ungrouped number, for pre-filling money input fields. */
    fun formatWholePlain(amount: Double): String {
        return kotlin.math.round(amount).toLong().toString()
    }

    /**
     * Rounds to 1 decimal place (e.g. Rs. 56,160.0) for compact sales rows and receipt totals.
     */
    fun formatPkrOneDecimal(amount: Double, currencySymbol: String = "Rs."): String {
        val sym = currencySymbol.trim().ifBlank { "Rs." }
        val prefix = if (amount < 0) "-$sym " else "$sym "
        return prefix + String.format(Locale.US, "%,.1f", abs(amount))
    }

    fun formatDecimal(amount: Double): String {
        val sign = if (amount < 0) "-" else ""
        return sign + numberFormat.format(abs(amount))
    }

    /**
     * Clean compact currency format with 2 decimals for millions (e.g. Rs. 1.25M)
     * and readable K notation for large thousands.
     */
    fun formatCompactPkr(amount: Double, currencySymbol: String = "Rs."): String {
        val sym = currencySymbol.trim().ifBlank { "Rs." }
        val absVal = abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            absVal >= 1_000_000 -> "${sign}$sym ${String.format(Locale.US, "%.2fM", absVal / 1_000_000.0)}"
            absVal >= 100_000 -> "${sign}$sym ${formatTrimmedDecimals(absVal / 1_000.0, 1)}K"
            else -> formatPkr(amount, sym)
        }
    }

    /**
     * Compact K / M currency format starting from 1,000 (e.g. Rs. 1K, Rs. 56.2K, Rs. 1.25M)
     * used in Dashboard hero sub-metrics and Reports KPI cards so values stay concise and readable.
     */
    fun formatShortPkr(amount: Double, currencySymbol: String = "Rs."): String {
        val sym = currencySymbol.trim().ifBlank { "Rs." }
        val absVal = abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            absVal >= 1_000_000 -> "${sign}$sym ${String.format(Locale.US, "%.2fM", absVal / 1_000_000.0)}"
            absVal >= 1_000 -> "${sign}$sym ${formatTrimmedDecimals(absVal / 1_000.0, 1)}K"
            else -> formatPkr(amount, sym)
        }
    }

    /**
     * High-precision 2-decimal compact currency format for Stock Bought & Stock Asset Value
     * (e.g. Rs. 1.25M, Rs. 142.50K) so remainder amounts remain clearly visible.
     */
    fun formatStockCompactPkr(amount: Double, currencySymbol: String = "Rs."): String {
        val sym = currencySymbol.trim().ifBlank { "Rs." }
        val absVal = abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            absVal >= 1_000_000 -> "${sign}$sym ${String.format(Locale.US, "%.2fM", absVal / 1_000_000.0)}"
            absVal >= 100_000 -> "${sign}$sym ${String.format(Locale.US, "%.2fK", absVal / 1_000.0)}"
            else -> formatPkr(amount, sym)
        }
    }

    private fun formatTrimmedDecimals(value: Double, maxDecimals: Int): String {
        val formatted = String.format(Locale.US, "%.${maxDecimals}f", value)
        return if (formatted.contains(".")) {
            formatted.trimEnd('0').trimEnd('.')
        } else {
            formatted
        }
    }

    fun formatDate(millis: Long): String = shortDateFormat.format(Date(millis))

    fun formatDateTime(millis: Long): String = dateTimeFormat.format(Date(millis))

    fun formatIsoDate(millis: Long): String = isoDateFormat.format(Date(millis))

    fun formatMonthYear(year: Int, monthZeroBased: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return monthYearFormat.format(cal.time)
    }

    fun formatShortMonth(yearMonthKey: String): String {
        val parts = yearMonthKey.split("-")
        if (parts.size != 2) return yearMonthKey
        val y = parts[0].toIntOrNull() ?: return yearMonthKey
        val m = (parts[1].toIntOrNull() ?: 1) - 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m.coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return shortMonthFormat.format(cal.time)
    }

    fun lastSixYearMonths(anchorYear: Int, anchorMonthZeroBased: Int): List<String> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, anchorYear)
            set(Calendar.MONTH, anchorMonthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, -5)
        }
        return List(6) {
            val ym = String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
            cal.add(Calendar.MONTH, 1)
            ym
        }
    }

    fun sixMonthsAgoMillis(): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -11)
        }
        return cal.timeInMillis
    }

    fun monthBoundsMillis(year: Int, monthZeroBased: Int): Pair<Long, Long> {
        val start = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as Calendar).apply {
            add(Calendar.MONTH, 1)
        }
        return start.timeInMillis to end.timeInMillis
    }

    fun todayStartMillis(): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun daysUntilExpiry(expiryMillis: Long, nowMillis: Long = System.currentTimeMillis()): Long {
        return TimeUnit.MILLISECONDS.toDays(expiryMillis - nowMillis)
    }

    fun expiryStatus(expiryMillis: Long, nowMillis: Long = System.currentTimeMillis()): ExpiryStatus {
        val days = daysUntilExpiry(expiryMillis, nowMillis)
        return when {
            expiryMillis < nowMillis -> ExpiryStatus.EXPIRED
            days <= 30 -> ExpiryStatus.EXPIRING_SOON
            days <= 90 -> ExpiryStatus.WATCH
            else -> ExpiryStatus.SAFE
        }
    }

    fun expiryLabel(expiryMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val days = daysUntilExpiry(expiryMillis, nowMillis)
        return when {
            expiryMillis < nowMillis -> "Expired (${abs(days)}d ago)"
            days == 0L -> "Expires Today"
            days <= 30 -> "Expires in ${days}d"
            days <= 90 -> "${days}d left"
            else -> formatDate(expiryMillis)
        }
    }

    fun csvEscape(value: String): String {
        val needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\n")
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }
}
