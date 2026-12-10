package com.weightlossgroupchallenge.app

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Date helpers — mirror web/src/lib/dates.ts exactly. All dates are YYYY-MM-DD. */

fun toISODate(d: LocalDate): String = d.format(DateTimeFormatter.ISO_LOCAL_DATE)

fun parseISODate(s: String): LocalDate = LocalDate.parse(s, DateTimeFormatter.ISO_LOCAL_DATE)

fun addDays(iso: String, days: Long): String = toISODate(parseISODate(iso).plusDays(days))

fun todayISO(): String = toISODate(LocalDate.now())

/** Default start for a new competition: Jan 2 of next year. */
fun nextJan2(): String {
    val now = LocalDate.now()
    val year = if (now.monthValue == 1 && now.dayOfMonth <= 2) now.year else now.year + 1
    return "$year-01-02"
}

fun formatDate(iso: String): String {
    return try {
        val d = parseISODate(iso)
        val months = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        "${months[d.monthValue - 1]} ${d.dayOfMonth}, ${d.year}"
    } catch (e: Exception) {
        iso
    }
}

fun cadenceDays(cadence: String): Long = when (cadence) {
    "daily" -> 1
    "weekly" -> 7
    "biweekly" -> 14
    "monthly" -> 30
    else -> 7
}

fun nextWeighInDue(startDate: String, endDate: String, cadence: String): String {
    val step = cadenceDays(cadence)
    val today = todayISO()
    if (today < startDate) return addDays(startDate, step - 1)
    if (today > endDate) return endDate
    var periodStart = startDate
    while (addDays(periodStart, step) <= today) periodStart = addDays(periodStart, step)
    val due = addDays(periodStart, step - 1)
    return if (due > endDate) endDate else due
}

fun currentPeriodStart(startDate: String, cadence: String): String {
    val step = cadenceDays(cadence)
    val today = todayISO()
    if (today <= startDate) return startDate
    var periodStart = startDate
    while (addDays(periodStart, step) <= today) periodStart = addDays(periodStart, step)
    return periodStart
}

fun periodNumber(startDate: String, cadence: String): Long {
    val step = cadenceDays(cadence)
    val today = todayISO()
    if (today <= startDate) return 1
    val diffDays = ChronoUnit.DAYS.between(parseISODate(startDate), parseISODate(today))
    return diffDays / step + 1
}

fun periodLabel(startDate: String, cadence: String): String {
    val n = periodNumber(startDate, cadence)
    return when (cadence) {
        "daily" -> "Day $n"
        "weekly" -> "Week $n"
        "monthly" -> "Month $n"
        else -> "Period $n"
    }
}

fun cadenceLabel(cadence: String): String = when (cadence) {
    "daily" -> "Daily"
    "weekly" -> "Weekly"
    "biweekly" -> "Bi-weekly"
    "monthly" -> "Monthly"
    else -> cadence
}

fun rankingLabel(metric: String): String = if (metric == "lbs") "lbs lost" else "% lost"

fun activityLabel(a: String): String = when (a) {
    "gym" -> "At the gym"
    "walk" -> "Out for a walk"
    "run" -> "Out for a run"
    "swim" -> "Out for a swim"
    "bike" -> "Out for a bike ride"
    "hike" -> "Out for a hike"
    "yoga" -> "Did yoga"
    "custom" -> "Something else"
    else -> a
}

fun activityEmoji(a: String): String = when (a) {
    "gym" -> "🏋️"
    "walk" -> "🚶"
    "run" -> "🏃"
    "swim" -> "🏊"
    "bike" -> "🚴"
    "hike" -> "🥾"
    "yoga" -> "🧘"
    "custom" -> "✨"
    else -> "•"
}

/** Feed/badge text for a check-in: custom check-ins show the user's own
 * words, exactly as typed; fixed activities show their label. */
fun activityText(a: String, customLabel: String?): String =
    if (a == "custom" && !customLabel.isNullOrBlank()) customLabel else activityLabel(a)

/** Height in feet + decimal inches (audit D2). Decimal inches so
 * 6 ft 3 in = 190.5 cm round-trips exactly (integer inches drift 0.5 cm). */
fun cmToFtIn(cm: Double): Pair<Int, Double> {
    val totalIn = cm / 2.54
    var ft = kotlin.math.floor(totalIn / 12).toInt()
    var inches = Math.round((totalIn - ft * 12) * 10) / 10.0
    if (inches >= 12.0) {
        ft += 1
        inches = 0.0
    }
    return ft to inches
}

fun ftInToCm(ft: Double, inches: Double): Double =
    Math.round((ft * 12 + inches) * 2.54 * 10) / 10.0

fun formatInches(v: Double): String =
    if (v == kotlin.math.floor(v)) v.toInt().toString() else String.format("%.1f", v)

/** Unit conversion + elapsed-time formatting — mirror web/src/lib/units.ts. */

const val LB_PER_KG = 2.20462
const val KG_PER_LB = 0.45359237

fun kgToDisplay(kg: Double, unitPref: String): Double =
    if (unitPref == "kg") kg else kg * LB_PER_KG

fun displayToKg(value: Double, unitPref: String): Double =
    if (unitPref == "kg") value else value * KG_PER_LB

fun formatWeight(kg: Double, unitPref: String): String =
    String.format(Locale.US, "%.1f %s", kgToDisplay(kg, unitPref), unitPref)

fun formatMoney(cents: Int): String = String.format(Locale.US, "$%.2f", cents / 100.0)

fun formatElapsed(startIso: String, nowMs: Long = System.currentTimeMillis()): String {
    val secs = maxOf(0L, (nowMs - parseInstantMs(startIso)) / 1000)
    val h = secs / 3600
    val m = (secs % 3600) / 60
    val s = secs % 60
    return if (h > 0) String.format(Locale.US, "%dh %02dm %02ds", h, m, s)
    else String.format(Locale.US, "%dm %02ds", m, s)
}

fun formatElapsedShort(startIso: String, nowMs: Long = System.currentTimeMillis()): String {
    val secs = maxOf(0L, (nowMs - parseInstantMs(startIso)) / 1000)
    val h = secs / 3600
    val m = (secs % 3600) / 60
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m"
        else -> "${secs}s"
    }
}

fun timeAgo(iso: String): String {
    val diffMs = System.currentTimeMillis() - parseInstantMs(iso)
    if (diffMs < 0) return "just now"
    val mins = diffMs / 60000
    if (mins < 1) return "just now"
    if (mins < 60) return "${mins}m ago"
    val hours = mins / 60
    if (hours < 24) return "${hours}h ago"
    val days = hours / 24
    if (days < 7) return "${days}d ago"
    return formatDate(iso.substring(0, 10))
}

const val LIVE_CHECK_IN_MS = 4L * 60 * 60 * 1000

fun isLiveCheckIn(checkedInAt: String?): Boolean {
    if (checkedInAt == null) return false
    return System.currentTimeMillis() - parseInstantMs(checkedInAt) <= LIVE_CHECK_IN_MS
}

/** Parse an ISO-8601 timestamp (with Z or offset) to epoch millis. */
fun parseInstantMs(iso: String): Long {
    return try {
        java.time.Instant.parse(iso).toEpochMilli()
    } catch (e: Exception) {
        try {
            java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli()
        } catch (e2: Exception) {
            0L
        }
    }
}
