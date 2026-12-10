package com.weightlossgroupchallenge.app

import org.json.JSONObject

/** DB row types — exact contract from supabase/migrations/001–006. */

data class Profile(
    val id: String,
    val displayName: String,
    val avatarUrl: String?,
    val heightCm: Double?,
    val goalWeightKg: Double?,
    val unitPref: String,
    val followCode: String?,
    /** GLP-1 / fat-loss peptide label (011). Null = not on one. Label only. */
    val glp1Medication: String?,
    val createdAt: String
) {
    companion object {
        fun fromJson(j: JSONObject) = Profile(
            j.optString("id"),
            j.optString("display_name"),
            j.optString("avatar_url", null),
            if (j.isNull("height_cm")) null else j.optDouble("height_cm"),
            if (j.isNull("goal_weight_kg")) null else j.optDouble("goal_weight_kg"),
            j.optString("unit_pref", "lbs"),
            if (j.isNull("follow_code")) null else j.optString("follow_code"),
            if (j.isNull("glp1_medication")) null else j.optString("glp1_medication"),
            j.optString("created_at", "")
        )
    }
}

/** One follow row (008): accept-first — pending until the followed
 * person accepts. */
data class Follow(
    val id: String,
    val followerId: String,
    val followingId: String,
    val status: String,
    val createdAt: String
) {
    companion object {
        fun fromJson(j: JSONObject) = Follow(
            j.optString("id"),
            j.optString("follower_id"),
            j.optString("following_id"),
            j.optString("status", "pending"),
            j.optString("created_at")
        )
    }
}

data class Group(
    val id: String,
    val name: String,
    val adminId: String,
    val inviteCode: String,
    val inviteToken: String,
    val kind: String,
    val status: String,
    val startDate: String,
    val endDate: String?,
    val cadence: String,
    val rankingMetric: String,
    val buyInCents: Int,
    val groupChatLink: String,
    val potAccountNote: String,
    val referralLink: String,
    val avatarUrl: String?,
    val winnerId: String?
) {
    companion object {
        fun fromJson(j: JSONObject) = Group(
            j.optString("id"),
            j.optString("name"),
            j.optString("admin_id"),
            j.optString("invite_code"),
            j.optString("invite_token"),
            j.optString("kind", "competition"),
            j.optString("status", "upcoming"),
            j.optString("start_date"),
            if (j.isNull("end_date")) null else j.optString("end_date"),
            j.optString("cadence", "weekly"),
            j.optString("ranking_metric", "percent"),
            j.optInt("buy_in_cents", 0),
            j.optString("group_chat_link", ""),
            j.optString("pot_account_note", ""),
            j.optString("referral_link", ""),
            if (j.isNull("avatar_url")) null else j.optString("avatar_url"),
            if (j.isNull("winner_id")) null else j.optString("winner_id")
        )
    }
}

data class Member(
    val groupId: String,
    val userId: String,
    val joinedAt: String,
    val displayName: String,
    val avatarUrl: String?
) {
    companion object {
        fun fromJson(j: JSONObject): Member {
            val p = j.optJSONObject("profiles")
            return Member(
                j.optString("group_id"),
                j.optString("user_id"),
                j.optString("joined_at"),
                p?.optString("display_name") ?: "Member",
                p?.optString("avatar_url", null)
            )
        }
    }
}

data class LeaderboardEntry(
    val groupId: String,
    val userId: String,
    val displayName: String,
    val avatarUrl: String?,
    val glp1Medication: String?,
    val startWeightKg: Double?,
    val latestWeightKg: Double?,
    val lostKg: Double?,
    val percentLost: Double?,
    val goalPercent: Double?,
    val progressToGoal: Double?,
    val latestRecordedAt: String?,
    val rankPercent: Long?,
    val rankLbs: Long?
) {
    companion object {
        fun fromJson(j: JSONObject) = LeaderboardEntry(
            j.optString("group_id"),
            j.optString("user_id"),
            j.optString("display_name"),
            j.optString("avatar_url", null),
            if (j.isNull("glp1_medication")) null else j.optString("glp1_medication"),
            if (j.isNull("start_weight_kg")) null else j.optDouble("start_weight_kg"),
            if (j.isNull("latest_weight_kg")) null else j.optDouble("latest_weight_kg"),
            if (j.isNull("lost_kg")) null else j.optDouble("lost_kg"),
            if (j.isNull("percent_lost")) null else j.optDouble("percent_lost"),
            if (j.isNull("goal_percent")) null else j.optDouble("goal_percent"),
            if (j.isNull("progress_to_goal")) null else j.optDouble("progress_to_goal"),
            if (j.isNull("latest_recorded_at")) null else j.optString("latest_recorded_at"),
            if (j.isNull("rank_percent")) null else j.optLong("rank_percent"),
            if (j.isNull("rank_lbs")) null else j.optLong("rank_lbs")
        )
    }
}

fun leaderboardEntryFromJson(j: JSONObject): LeaderboardEntry = LeaderboardEntry.fromJson(j)

data class MemberStatus(
    val groupId: String,
    val userId: String,
    val lastCheckInActivity: String?,
    val lastCheckInAt: String?,
    val fastingSince: String?,
    val lastCheckInCustomLabel: String?
) {
    companion object {
        fun fromJson(j: JSONObject) = MemberStatus(
            j.optString("group_id"),
            j.optString("user_id"),
            if (j.isNull("last_check_in_activity")) null else j.optString("last_check_in_activity"),
            if (j.isNull("last_check_in_at")) null else j.optString("last_check_in_at"),
            if (j.isNull("fasting_since")) null else j.optString("fasting_since"),
            if (j.isNull("last_check_in_custom_label")) null else j.optString("last_check_in_custom_label")
        )
    }
}

/** One profile weigh-in (solo_weigh_ins, 007): the single source of truth
 * for a member's weight — group leaderboards read it. displayName is
 * filled in by feed queries (profiles join). */
data class ProfileWeighIn(
    val id: String,
    val userId: String,
    val weighedOn: String,
    val weightKg: Double,
    val recordedAt: String,
    val displayName: String? = null
) {
    companion object {
        fun fromJson(j: JSONObject): ProfileWeighIn {
            val p = j.optJSONObject("profiles")
            return ProfileWeighIn(
                j.optString("id"),
                j.optString("user_id"),
                j.optString("weighed_on"),
                j.optDouble("weight_kg"),
                j.optString("recorded_at"),
                p?.optString("display_name")
            )
        }
    }
}

data class WeighIn(
    val id: String,
    val groupId: String,
    val userId: String,
    val periodStart: String,
    val weightKg: Double,
    val recordedAt: String,
    val displayName: String? = null
) {
    companion object {
        fun fromJson(j: JSONObject): WeighIn {
            val p = j.optJSONObject("profiles")
            return WeighIn(
                j.optString("id"),
                j.optString("group_id"),
                j.optString("user_id"),
                j.optString("period_start"),
                j.optDouble("weight_kg"),
                j.optString("recorded_at"),
                p?.optString("display_name")
            )
        }
    }
}

data class Measurement(
    val id: String,
    val recordedAt: String,
    val waistCm: Double?,
    val chestCm: Double?,
    val hipsCm: Double?,
    val armCm: Double?,
    val thighCm: Double?,
    val neckCm: Double?
) {
    companion object {
        fun fromJson(j: JSONObject) = Measurement(
            j.optString("id"),
            j.optString("recorded_at"),
            if (j.isNull("waist_cm")) null else j.optDouble("waist_cm"),
            if (j.isNull("chest_cm")) null else j.optDouble("chest_cm"),
            if (j.isNull("hips_cm")) null else j.optDouble("hips_cm"),
            if (j.isNull("arm_cm")) null else j.optDouble("arm_cm"),
            if (j.isNull("thigh_cm")) null else j.optDouble("thigh_cm"),
            if (j.isNull("neck_cm")) null else j.optDouble("neck_cm")
        )
    }

    fun summary(): String {
        val parts = ArrayList<String>()
        if (waistCm != null) parts.add("Waist $waistCm cm")
        if (chestCm != null) parts.add("Chest $chestCm cm")
        if (hipsCm != null) parts.add("Hips $hipsCm cm")
        if (armCm != null) parts.add("Arm $armCm cm")
        if (thighCm != null) parts.add("Thigh $thighCm cm")
        if (neckCm != null) parts.add("Neck $neckCm cm")
        return if (parts.isEmpty()) "No values" else parts.joinToString(" · ")
    }
}

data class CheckInRow(
    val id: String,
    val userId: String,
    val activity: String,
    val gymName: String?,
    val customLabel: String?,
    val checkedInAt: String,
    val displayName: String
) {
    companion object {
        fun fromJson(j: JSONObject): CheckInRow {
            val p = j.optJSONObject("profiles")
            return CheckInRow(
                j.optString("id"),
                j.optString("user_id"),
                j.optString("activity"),
                if (j.isNull("gym_name")) null else j.optString("gym_name"),
                if (j.isNull("custom_label")) null else j.optString("custom_label"),
                j.optString("checked_in_at"),
                p?.optString("display_name") ?: "Member"
            )
        }
    }
}

data class FastRow(
    val id: String,
    val userId: String,
    val startedAt: String,
    val endedAt: String?,
    val displayName: String
) {
    companion object {
        fun fromJson(j: JSONObject): FastRow {
            val p = j.optJSONObject("profiles")
            return FastRow(
                j.optString("id"),
                j.optString("user_id"),
                j.optString("started_at"),
                if (j.isNull("ended_at")) null else j.optString("ended_at"),
                p?.optString("display_name") ?: "Member"
            )
        }
    }
}

data class PotPayment(
    val id: String,
    val userId: String,
    val amountCents: Int,
    val status: String
) {
    companion object {
        fun fromJson(j: JSONObject) = PotPayment(
            j.optString("id"),
            j.optString("user_id"),
            j.optInt("amount_cents", 0),
            j.optString("status", "unpaid")
        )
    }
}

data class PropRow(val checkInId: String, val userId: String)

/** Solo tracking (migration 006): weight + measurements without a group. */
data class SoloWeighIn(
    val id: String,
    val weighedOn: String,
    val weightKg: Double,
    val recordedAt: String
) {
    companion object {
        fun fromJson(j: JSONObject) = SoloWeighIn(
            j.optString("id"),
            j.optString("weighed_on"),
            j.optDouble("weight_kg"),
            j.optString("recorded_at")
        )
    }
}

data class SoloMeasurement(
    val id: String,
    val measuredOn: String,
    val waistCm: Double?,
    val chestCm: Double?,
    val hipsCm: Double?,
    val armCm: Double?,
    val thighCm: Double?,
    val neckCm: Double?
) {
    companion object {
        fun fromJson(j: JSONObject) = SoloMeasurement(
            j.optString("id"),
            j.optString("measured_on"),
            if (j.isNull("waist_cm")) null else j.optDouble("waist_cm"),
            if (j.isNull("chest_cm")) null else j.optDouble("chest_cm"),
            if (j.isNull("hips_cm")) null else j.optDouble("hips_cm"),
            if (j.isNull("arm_cm")) null else j.optDouble("arm_cm"),
            if (j.isNull("thigh_cm")) null else j.optDouble("thigh_cm"),
            if (j.isNull("neck_cm")) null else j.optDouble("neck_cm")
        )
    }

    /** Sum of the fields provided, in cm. */
    fun totalCm(): Double {
        var t = 0.0
        for (v in listOf(waistCm, chestCm, hipsCm, armCm, thighCm, neckCm)) {
            if (v != null) t += v
        }
        return t
    }
}

/** Inches lost: fields present in BOTH first and latest, (first − latest), summed. */
fun soloInchesDown(first: SoloMeasurement, latest: SoloMeasurement): Double {
    var downCm = 0.0
    val pairs = listOf(
        first.waistCm to latest.waistCm,
        first.chestCm to latest.chestCm,
        first.hipsCm to latest.hipsCm,
        first.armCm to latest.armCm,
        first.thighCm to latest.thighCm,
        first.neckCm to latest.neckCm
    )
    for ((a, b) in pairs) {
        if (a != null && b != null) downCm += a - b
    }
    return downCm / 2.54
}
