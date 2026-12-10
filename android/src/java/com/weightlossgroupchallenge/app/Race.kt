package com.weightlossgroupchallenge.app

import java.time.temporal.ChronoUnit

/**
 * Shared race math for the leaderboard (v1.0.25): lbs-back, buddy gaps,
 * and weekly result cards. Pure functions — mirrors web/src/lib/race.ts;
 * keep them in sync.
 */

fun sortLeaderboard(entries: List<LeaderboardEntry>, metric: String): List<LeaderboardEntry> {
    return entries.sortedWith(compareBy<LeaderboardEntry> {
        val v = if (metric == "percent") it.percentLost else it.lostKg
        if (v == null) 1 else 0
    }.thenByDescending {
        if (metric == "percent") it.percentLost else it.lostKg
    })
}

private fun hasWeighIn(e: LeaderboardEntry): Boolean =
    e.percentLost != null || e.lostKg != null

fun leaderEntry(sorted: List<LeaderboardEntry>): LeaderboardEntry? =
    sorted.firstOrNull { hasWeighIn(it) }

/**
 * Kg this member still needs to lose to match the leader's loss.
 * Percent board: match the leader's % lost from your own start weight.
 * Lbs board: match the leader's total lbs lost.
 * Returns null for the leader and for members with no weigh-in.
 */
fun lbsBackKg(entry: LeaderboardEntry, leader: LeaderboardEntry?, metric: String): Double? {
    if (leader == null || !hasWeighIn(entry) || entry.userId == leader.userId) return null
    if (entry.startWeightKg == null || entry.latestWeightKg == null) return null
    val targetKg = if (metric == "percent") {
        if (leader.percentLost == null) return null
        entry.startWeightKg * (1 - leader.percentLost / 100)
    } else {
        if (leader.lostKg == null) return null
        entry.startWeightKg - leader.lostKg
    }
    return maxOf(0.0, entry.latestWeightKg - targetKg)
}

fun formatLbsBack(entry: LeaderboardEntry, leader: LeaderboardEntry?, metric: String, unitPref: String): String? {
    if (!hasWeighIn(entry)) return null
    if (leader != null && entry.userId == leader.userId) return "Leading"
    val backKg = lbsBackKg(entry, leader, metric) ?: return null
    val back = backKg * (if (unitPref == "kg") 1.0 else LB_PER_KG)
    return "${String.format("%.1f", back)} $unitPref back"
}

/**
 * Kg the viewer must lose for their loss to TIE the person ahead.
 * Percent board: viewer must reach the ahead person's % lost.
 * Lbs board: viewer must reach the ahead person's total lost.
 */
fun tieKg(viewer: LeaderboardEntry, ahead: LeaderboardEntry, metric: String): Double? {
    if (!hasWeighIn(viewer) || !hasWeighIn(ahead)) return null
    if (metric == "percent") {
        if (viewer.startWeightKg == null || viewer.latestWeightKg == null || ahead.percentLost == null) return null
        val targetKg = viewer.startWeightKg * (1 - ahead.percentLost / 100)
        return maxOf(0.0, viewer.latestWeightKg - targetKg)
    }
    if (viewer.lostKg == null || ahead.lostKg == null) return null
    return maxOf(0.0, ahead.lostKg - viewer.lostKg)
}

/** One line of buddy text for the viewer, or null when there is nobody to chase. */
fun buddyText(entries: List<LeaderboardEntry>, userId: String, metric: String, unitPref: String): String? {
    val sorted = sortLeaderboard(entries, metric).filter { hasWeighIn(it) }
    if (sorted.size < 2) return null
    val viewerIdx = sorted.indexOfFirst { it.userId == userId }
    if (viewerIdx == -1) return "Log a weigh-in to see who you’re chasing."
    val fmt = { kg: Double -> String.format("%.1f", kg * (if (unitPref == "kg") 1.0 else LB_PER_KG)) }
    if (viewerIdx == 0) {
        val chaser = sorted[1]
        val gapKg = tieKg(chaser, sorted[0], metric)
        if (gapKg == null) return "You’re leading the group."
        return "You’re leading the group — ${chaser.displayName} is ${fmt(gapKg)} $unitPref behind you."
    }
    val ahead = sorted[viewerIdx - 1]
    val gapKg = tieKg(sorted[viewerIdx], ahead, metric) ?: return null
    val gap = fmt(gapKg)
    val pass = String.format("%.1f", gap.toDouble() + 0.1)
    return "$gap $unitPref behind ${ahead.displayName} — lose $pass $unitPref to pass ${ahead.displayName}."
}

// ---- Weekly result cards -------------------------------------------------

data class WeekResult(
    val week: Int,
    /** Timestamp the card sorts by in the feed: last weigh-in of the week. */
    val at: String,
    val current: Boolean,
    val biggestLine: String?,
    val lines: List<String>
)

/**
 * Weekly result cards, computed from profile weigh-ins — no new tables.
 * Week N is the 7-day block starting at the group start date. A member's
 * weekly change is (last weigh-in of the week − baseline) / baseline,
 * where the baseline is their latest weigh-in before the week (or their
 * first weigh-in of the week, when they have two or more in it). Only
 * weeks with at least one computable change produce a card; "biggest
 * loser" is named only when someone actually lost weight that week.
 */
fun computeWeekResults(
    weighIns: List<ProfileWeighIn>,
    startDate: String,
    unitPref: String
): List<WeekResult> {
    if (weighIns.isEmpty()) return emptyList()
    val sorted = weighIns.sortedBy { it.weighedOn }
    val startDay = parseISODate(startDate).toEpochDay()
    val todayDay = java.time.LocalDate.now().toEpochDay()
    val byUser = sorted.groupBy { it.userId }
    val weeks = sorted.groupBy {
        (ChronoUnit.DAYS.between(parseISODate(startDate), parseISODate(it.weighedOn)) / 7 + 1).toInt()
    }.filterKeys { it >= 1 }
    val results = ArrayList<WeekResult>()
    for ((n, rows) in weeks.entries.sortedBy { it.key }) {
        val weekStartDay = startDay + (n - 1) * 7
        val weekEndDay = weekStartDay + 6
        data class Line(val name: String, val pct: Double, val changeKg: Double)
        val lines = ArrayList<Line>()
        var lastAt = ""
        for (w in rows) if (w.recordedAt > lastAt) lastAt = w.recordedAt
        for ((_, list) in byUser) {
            val inWeek = list.filter {
                val d = parseISODate(it.weighedOn).toEpochDay()
                d in weekStartDay..weekEndDay
            }
            if (inWeek.isEmpty()) continue
            val before = list.filter { parseISODate(it.weighedOn).toEpochDay() < weekStartDay }
            val baseline = when {
                before.isNotEmpty() -> before.last()
                inWeek.size >= 2 -> inWeek.first()
                else -> null
            } ?: continue
            val end = inWeek.last()
            val pct = (end.weightKg - baseline.weightKg) / baseline.weightKg * 100
            lines.add(Line(inWeek.first().displayName ?: "Member", pct, end.weightKg - baseline.weightKg))
        }
        if (lines.isEmpty()) continue
        val losers = lines.filter { it.pct < 0 }
        val biggest = if (losers.isNotEmpty()) losers.minByOrNull { it.pct } else null
        fun fmtChange(kg: Double): String {
            val v = kg * (if (unitPref == "kg") 1.0 else LB_PER_KG)
            val sign = if (v > 0) "+" else if (v < 0) "−" else ""
            return "$sign${String.format("%.1f", kotlin.math.abs(v))} $unitPref"
        }
        fun fmtPct(pct: Double): String {
            val sign = if (pct > 0) "+" else if (pct < 0) "−" else ""
            return "$sign${String.format("%.1f", kotlin.math.abs(pct))}%"
        }
        results.add(
            WeekResult(
                week = n,
                at = if (lastAt.isNotEmpty()) lastAt else "${rows.last().weighedOn}T12:00:00",
                current = todayDay in weekStartDay..weekEndDay,
                biggestLine = biggest?.let { "Biggest loser: ${it.name}, ${fmtPct(it.pct)} this week" },
                lines = lines.map { "${it.name} ${fmtPct(it.pct)} (${fmtChange(it.changeKg)})" }
            )
        )
    }
    return results
}
