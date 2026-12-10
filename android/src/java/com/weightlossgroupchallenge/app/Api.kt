package com.weightlossgroupchallenge.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * Data methods — one per web screen's queries, same tables/views/RPCs.
 * All calls are synchronous (run them on a background thread) and return
 * Res<T>. Query shapes mirror the web app so RLS behaves identically.
 */
class Api(val supa: Supa) {
    val uid: String get() = supa.userId ?: ""

    // ---- Profile ----

    fun getProfile(): Res<Profile> {
        return when (val r = supa.restObj("GET", "profiles", "select=*&id=${supa.eq(uid)}")) {
            is Res.Ok -> Res.Ok(Profile.fromJson(r.v))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun updateProfile(name: String, heightCm: Double?, goalKg: Double?, unitPref: String, glp1Medication: String? = null): Res<Unit> {
        val body = JSONObject()
            .put("display_name", name)
            .put("height_cm", if (heightCm == null) JSONObject.NULL else heightCm)
            .put("goal_weight_kg", if (goalKg == null) JSONObject.NULL else goalKg)
            .put("unit_pref", unitPref)
            .put("glp1_medication", if (glp1Medication == null) JSONObject.NULL else glp1Medication)
        return when (val r = supa.rest("PATCH", "profiles", "id=${supa.eq(uid)}", body.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun updateAvatarUrl(url: String?): Res<Unit> {
        val body = JSONObject()
            .put("avatar_url", if (url == null) JSONObject.NULL else url)
        return when (val r = supa.rest("PATCH", "profiles", "id=${supa.eq(uid)}", body.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    // ---- Follows (008): follow a profile without being in a group.
    // Accept-first — a follow is a request until the followed person
    // accepts. Discovery is by follow code, like group invite codes. ----

    /** Look up a profile by its 6-char follow code (null if none). */
    fun findProfileByFollowCode(code: String): Res<Profile?> {
        return when (val r = supa.restArr("GET", "profiles",
            "select=*&follow_code=${supa.eq(code.trim().uppercase())}&limit=1")) {
            is Res.Ok -> Res.Ok(if (r.v.length() == 0) null else Profile.fromJson(r.v.getJSONObject(0)))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Send a follow request (insert as pending). */
    fun sendFollowRequest(followingId: String): Res<Unit> {
        val body = JSONObject()
            .put("follower_id", uid)
            .put("following_id", followingId)
            .put("status", "pending")
        return when (val r = supa.rest("POST", "follows", "", body.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Exact check-in count for one user (no 1000-row cap). */
    fun checkInCount(userId: String): Res<Int> {
        return supa.countRows("profile_check_ins",
            "select=id&user_id=${supa.eq(userId)}")
    }

    /** Status of the follow row between two users (null if none). */
    fun followStatus(followerId: String, followingId: String): Res<String?> {
        return when (val r = supa.restArr("GET", "follows",
            "select=status&follower_id=${supa.eq(followerId)}&following_id=${supa.eq(followingId)}&limit=1")) {
            is Res.Ok -> Res.Ok(if (r.v.length() == 0) null else r.v.getJSONObject(0).optString("status", null))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** People I follow (accepted). */
    fun listFollowing(): Res<List<Follow>> {
        return when (val r = supa.restArr("GET", "follows",
            "select=*&follower_id=${supa.eq(uid)}&status=eq.accepted&order=created_at.asc")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { Follow.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Incoming follow requests (pending, I am the followed person). */
    fun listFollowRequests(): Res<List<Follow>> {
        return when (val r = supa.restArr("GET", "follows",
            "select=*&following_id=${supa.eq(uid)}&status=eq.pending&order=created_at.desc")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { Follow.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** People who follow me (accepted). */
    fun listFollowers(): Res<List<Follow>> {
        return when (val r = supa.restArr("GET", "follows",
            "select=*&following_id=${supa.eq(uid)}&status=eq.accepted&order=created_at.desc")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { Follow.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Accept a follow request (only the followed person can do this). */
    fun acceptFollow(followId: String): Res<Unit> {
        val body = JSONObject().put("status", "accepted")
        return when (val r = supa.rest("PATCH", "follows",
            "id=${supa.eq(followId)}&following_id=${supa.eq(uid)}", body.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Delete one follow row — decline a request, remove a follower, or unfollow. */
    fun deleteFollow(followId: String): Res<Unit> {
        return when (val r = supa.rest("DELETE", "follows", "id=${supa.eq(followId)}")) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Profiles for a list of user ids. */
    fun profilesFor(ids: List<String>): Res<List<Profile>> {
        if (ids.isEmpty()) return Res.Ok(emptyList())
        return when (val r = supa.restArr("GET", "profiles", "select=*&id=${supa.inList(ids)}")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { Profile.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** One person's solo weigh-ins, oldest first (first = start weight). */
    fun soloWeighInsFor(userId: String): Res<List<SoloWeighIn>> {
        return when (val r = supa.restArr("GET", "solo_weigh_ins",
            "select=*&user_id=${supa.eq(userId)}&order=weighed_on.asc")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { SoloWeighIn.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** One person's latest profile check-in (null if none). */
    fun latestCheckInFor(userId: String): Res<CheckInRow?> {
        return when (val r = supa.restArr("GET", "profile_check_ins",
            "select=id,user_id,checked_in_at,activity,gym_name,custom_label&user_id=${supa.eq(userId)}&order=checked_in_at.desc&limit=1")) {
            is Res.Ok -> Res.Ok(if (r.v.length() == 0) null else CheckInRow.fromJson(r.v.getJSONObject(0)))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** One person's open fast (null if not fasting). */
    fun openFastFor(userId: String): Res<FastRow?> {
        return when (val r = supa.restArr("GET", "fasts",
            "select=id,user_id,started_at,ended_at&user_id=${supa.eq(userId)}&ended_at=is.null&order=started_at.desc&limit=1")) {
            is Res.Ok -> Res.Ok(if (r.v.length() == 0) null else FastRow.fromJson(r.v.getJSONObject(0)))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    // ---- Groups ----

    fun listGroups(): Res<List<Group>> {
        return when (val r = supa.restArr("GET", "groups", "select=*&order=start_date.asc")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { Group.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun getGroup(groupId: String): Res<Group> {
        return when (val r = supa.restObj("GET", "groups", "select=*&id=${supa.eq(groupId)}")) {
            is Res.Ok -> Res.Ok(Group.fromJson(r.v))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun createGroup(
        name: String, kind: String, startDate: String, endDate: String?, cadence: String,
        rankingMetric: String, buyInCents: Int, chatLink: String, potNote: String, referralLink: String
    ): Res<Group> {
        // Create the group server-side (create_group RPC): the admin id
        // always comes from the login token, the creator is added as a
        // member in the same transaction, and the new id comes back — no
        // direct insert, no member insert, no read-back.
        val params = JSONObject()
            .put("p_name", name)
            .put("p_kind", kind)
            .put("p_start_date", startDate)
            .put("p_end_date", if (endDate == null) JSONObject.NULL else endDate)
            .put("p_cadence", cadence)
            .put("p_ranking_metric", rankingMetric)
            .put("p_buy_in_cents", buyInCents)
            .put("p_group_chat_link", chatLink)
            .put("p_pot_account_note", potNote)
            .put("p_referral_link", referralLink)
        return when (val r = supa.rpc("create_group", params)) {
            is Res.Ok -> try {
                val arr = JSONArray(r.v)
                val row = arr.optJSONObject(0)
                    ?: return Res.Err("Group was not created.")
                val id = row.optString("id")
                if (id.isBlank()) return Res.Err("Group was not created.")
                // Creator is already a member (done inside the RPC), so
                // the full re-read passes the member-read policy.
                getGroup(id)
            } catch (e: Exception) {
                Res.Err("Group was not created.")
            }
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun updateGroup(groupId: String, fields: JSONObject): Res<Unit> {
        return when (val r = supa.rest("PATCH", "groups", "id=${supa.eq(groupId)}", fields.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun joinByCode(code: String): Res<String> {
        return when (val r = supa.rpc("join_group_by_code", JSONObject().put("p_code", code.trim().uppercase()))) {
            is Res.Ok -> Res.Ok(r.v.trim().trim('"'))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun joinByToken(token: String): Res<String> {
        return when (val r = supa.rpc("join_group_by_token", JSONObject().put("p_token", token.trim()))) {
            is Res.Ok -> Res.Ok(r.v.trim().trim('"'))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun previewInvite(token: String): Res<Pair<String, Int>> {
        return when (val r = supa.rpcAnon("group_invite_preview", JSONObject().put("p_token", token.trim()))) {
            is Res.Ok -> try {
                val arr = JSONArray(r.v)
                if (arr.length() == 0) Res.Err("This invite link is invalid or has been revoked. Ask the admin for a new one.")
                else {
                    val row = arr.getJSONObject(0)
                    Res.Ok(Pair(row.optString("group_name"), row.optInt("member_count")))
                }
            } catch (e: Exception) {
                Res.Err("This invite link is invalid or has been revoked.")
            }
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun regenerateToken(groupId: String): Res<String> {
        return when (val r = supa.rpc("regenerate_group_invite_token", JSONObject().put("p_group_id", groupId))) {
            is Res.Ok -> Res.Ok(r.v.trim().trim('"'))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    // ---- Members / leaderboard / status ----

    fun listMembers(groupId: String): Res<List<Member>> {
        return when (val r = supa.restArr("GET", "group_members",
            "select=group_id,user_id,joined_at,profiles(display_name, avatar_url)&group_id=${supa.eq(groupId)}&order=joined_at.asc")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { Member.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun leaderboard(groupId: String): Res<List<LeaderboardEntry>> {
        return when (val r = supa.restArr("GET", "leaderboard_entries", "select=*&group_id=${supa.eq(groupId)}")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { LeaderboardEntry.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun myLeaderboardEntries(groupIds: List<String>): Res<List<LeaderboardEntry>> {
        if (groupIds.isEmpty()) return Res.Ok(emptyList())
        return when (val r = supa.restArr("GET", "leaderboard_entries",
            "select=*&user_id=${supa.eq(uid)}&group_id=${supa.inList(groupIds)}")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { LeaderboardEntry.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun memberStatus(groupId: String): Res<List<MemberStatus>> {
        return when (val r = supa.restArr("GET", "member_status", "select=*&group_id=${supa.eq(groupId)}")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { MemberStatus.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun removeMember(groupId: String, memberUserId: String): Res<Unit> {
        return when (val r = supa.rest("DELETE", "group_members",
            "group_id=${supa.eq(groupId)}&user_id=${supa.eq(memberUserId)}")) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Leave a group: delete my own membership row. The DB policy
     * ("members deletable by self or admin") already allows self-delete. */
    fun leaveGroup(groupId: String): Res<Unit> = removeMember(groupId, uid)

    /** Pass admin to another member (010 transfer_admin RPC). The caller
     * must be the current admin and the new admin must be a member. */
    fun transferAdmin(groupId: String, newAdminId: String): Res<Unit> {
        val params = JSONObject()
            .put("p_group_id", groupId)
            .put("p_new_admin_id", newAdminId)
        return when (val r = supa.rpc("transfer_admin", params)) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** User ids of every admin of a group — primary + co-admins (015
     * group_admins). Members can read this list (RLS policy). */
    fun getGroupAdmins(groupId: String): Res<List<String>> {
        return when (val r = supa.restArr("GET", "group_admins",
            "select=user_id&group_id=${supa.eq(groupId)}")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { r.v.getJSONObject(it).optString("user_id") })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Promote a member to co-admin (015 promote_admin RPC). Caller must
     * be an admin; the target must be a member. */
    fun promoteAdmin(groupId: String, userId: String): Res<Unit> {
        val params = JSONObject()
            .put("p_group_id", groupId)
            .put("p_user_id", userId)
        return when (val r = supa.rpc("promote_admin", params)) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Demote a co-admin (015 demote_admin RPC). Caller must be an admin;
     * the primary admin and the last admin cannot be demoted. */
    fun demoteAdmin(groupId: String, userId: String): Res<Unit> {
        val params = JSONObject()
            .put("p_group_id", groupId)
            .put("p_user_id", userId)
        return when (val r = supa.rpc("demote_admin", params)) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    // ---- Weigh-ins (007): weight lives on the profile (solo_weigh_ins,
    // one per day). One weigh-in counts in every group the member is in.
    // The old per-group weigh_ins table is superseded — do not use it. ----

    /** User ids of members with a profile weigh-in in [fromDate, toDate]. */
    fun weighedInUserIds(memberIds: List<String>, fromDate: String, toDate: String?): Res<Set<String>> {
        if (memberIds.isEmpty()) return Res.Ok(emptySet())
        var q = "select=user_id&user_id=${supa.inList(memberIds)}&weighed_on=gte.$fromDate"
        if (toDate != null) q += "&weighed_on=lte.$toDate"
        return when (val r = supa.restArr("GET", "solo_weigh_ins", q)) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { r.v.getJSONObject(it).optString("user_id") }.toSet())
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** My profile weigh-in in [fromDate, toDate], most recent first. */
    fun myWeighInThisPeriod(fromDate: String, toDate: String?): Res<SoloWeighIn?> {
        var q = "select=*&user_id=${supa.eq(uid)}&weighed_on=gte.$fromDate"
        if (toDate != null) q += "&weighed_on=lte.$toDate"
        q += "&order=weighed_on.desc&limit=1"
        return when (val r = supa.restArr("GET", "solo_weigh_ins", q)) {
            is Res.Ok -> Res.Ok(if (r.v.length() == 0) null else SoloWeighIn.fromJson(r.v.getJSONObject(0)))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** My most recent profile weigh-in overall. */
    fun lastWeighIn(): Res<SoloWeighIn?> {
        return when (val r = supa.restArr("GET", "solo_weigh_ins",
            "select=*&user_id=${supa.eq(uid)}&order=weighed_on.desc&limit=1")) {
            is Res.Ok -> Res.Ok(if (r.v.length() == 0) null else SoloWeighIn.fromJson(r.v.getJSONObject(0)))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Log today's weight on the profile (one per day, unique per user+day). */
    fun submitWeighIn(weightKg: Double): Res<SoloWeighIn> = submitSoloWeighIn(todayISO(), weightKg)

    fun profileWeighInsFeed(memberIds: List<String>, startDate: String, limit: Int = 30): Res<List<ProfileWeighIn>> {
        if (memberIds.isEmpty()) return Res.Ok(emptyList())
        return when (val r = supa.restArr("GET", "solo_weigh_ins",
            "select=id,user_id,weighed_on,weight_kg,recorded_at,profiles(display_name)&user_id=${supa.inList(memberIds)}&weighed_on=gte.$startDate&order=weighed_on.desc&limit=$limit")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { ProfileWeighIn.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    // -- Solo tracking (migration 006): no group needed. -------------------

    fun soloWeighIns(): Res<List<SoloWeighIn>> {
        return when (val r = supa.restArr("GET", "solo_weigh_ins",
            "select=*&user_id=${supa.eq(uid)}&order=weighed_on.desc&limit=20")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { SoloWeighIn.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Full journey for the profile chart: oldest first, up to 200. */
    fun soloWeighInsAll(): Res<List<SoloWeighIn>> {
        return when (val r = supa.restArr("GET", "solo_weigh_ins",
            "select=*&user_id=${supa.eq(uid)}&order=weighed_on.asc&limit=200")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { SoloWeighIn.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun submitSoloWeighIn(date: String, weightKg: Double): Res<SoloWeighIn> {
        val body = JSONObject()
            .put("user_id", uid)
            .put("weighed_on", date)
            .put("weight_kg", Math.round(weightKg * 100) / 100.0)
        return when (val r = supa.restObj("POST", "solo_weigh_ins", "select=*", body.toString(), "return=representation")) {
            is Res.Ok -> Res.Ok(SoloWeighIn.fromJson(r.v))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun deleteSoloWeighIn(id: String): Res<Unit> {
        return when (val r = supa.rest("DELETE", "solo_weigh_ins", "id=${supa.eq(id)}")) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun soloMeasurements(): Res<List<SoloMeasurement>> {
        return when (val r = supa.restArr("GET", "solo_measurements",
            "select=*&user_id=${supa.eq(uid)}&order=measured_on.desc&limit=20")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { SoloMeasurement.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Values in cm (converted at the call site). Nulls mean "not measured". */
    fun submitSoloMeasurements(date: String, cm: Map<String, Double?>): Res<SoloMeasurement> {
        val body = JSONObject().put("user_id", uid).put("measured_on", date)
        for ((k, v) in cm) {
            if (v != null) body.put(k, Math.round(v * 10) / 10.0) else body.put(k, JSONObject.NULL)
        }
        return when (val r = supa.restObj("POST", "solo_measurements", "select=*", body.toString(), "return=representation")) {
            is Res.Ok -> Res.Ok(SoloMeasurement.fromJson(r.v))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun deleteSoloMeasurement(id: String): Res<Unit> {
        return when (val r = supa.rest("DELETE", "solo_measurements", "id=${supa.eq(id)}")) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    // ---- Check-ins / props / fasts / feed ----
    // (007): check-ins live on the profile (profile_check_ins) — one
    // check-in shows in every group the member is in. The old per-group
    // check_ins table is superseded — do not use it.

    fun insertCheckIn(activity: String, gymName: String?, customLabel: String? = null): Res<Unit> {
        val body = JSONObject()
            .put("user_id", uid)
            .put("activity", activity)
            .put("gym_name", if (gymName.isNullOrBlank()) JSONObject.NULL else gymName)
            .put("custom_label", if (customLabel.isNullOrBlank()) JSONObject.NULL else customLabel)
        return when (val r = supa.rest("POST", "profile_check_ins", "", body.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun checkInsFeed(memberIds: List<String>, limit: Int = 30): Res<List<CheckInRow>> {
        if (memberIds.isEmpty()) return Res.Ok(emptyList())
        return when (val r = supa.restArr("GET", "profile_check_ins",
            "select=id,user_id,checked_in_at,activity,gym_name,custom_label,profiles!profile_check_ins_user_id_fkey(display_name)&user_id=${supa.inList(memberIds)}&order=checked_in_at.desc&limit=$limit")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { CheckInRow.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun fastsFor(userIds: List<String>, limit: Int = 30): Res<List<FastRow>> {
        if (userIds.isEmpty()) return Res.Ok(emptyList())
        return when (val r = supa.restArr("GET", "fasts",
            "select=id,user_id,started_at,ended_at,profiles(display_name)&user_id=${supa.inList(userIds)}&order=started_at.desc&limit=$limit")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { FastRow.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun propsFor(checkInIds: List<String>): Res<List<PropRow>> {
        if (checkInIds.isEmpty()) return Res.Ok(emptyList())
        return when (val r = supa.restArr("GET", "check_in_props",
            "select=check_in_id,user_id&check_in_id=${supa.inList(checkInIds)}")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map {
                PropRow(r.v.getJSONObject(it).optString("check_in_id"), r.v.getJSONObject(it).optString("user_id"))
            })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun giveProp(checkInId: String): Res<Unit> {
        val body = JSONObject().put("check_in_id", checkInId).put("user_id", uid)
        return when (val r = supa.rest("POST", "check_in_props", "", body.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun removeProp(checkInId: String): Res<Unit> {
        return when (val r = supa.rest("DELETE", "check_in_props",
            "check_in_id=${supa.eq(checkInId)}&user_id=${supa.eq(uid)}")) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun openFast(): Res<FastRow?> {
        return when (val r = supa.restArr("GET", "fasts",
            "select=id,user_id,started_at,ended_at&user_id=${supa.eq(uid)}&ended_at=is.null&order=started_at.desc&limit=1")) {
            is Res.Ok -> Res.Ok(if (r.v.length() == 0) null else FastRow.fromJson(r.v.getJSONObject(0)))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun startFast(): Res<FastRow> {
        val body = JSONObject().put("user_id", uid)
        return when (val r = supa.restObj("POST", "fasts", "select=*", body.toString(), "return=representation")) {
            is Res.Ok -> Res.Ok(FastRow.fromJson(r.v))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun stopFast(fastId: String, endedAtIso: String): Res<Unit> {
        val body = JSONObject().put("ended_at", endedAtIso)
        return when (val r = supa.rest("PATCH", "fasts", "id=${supa.eq(fastId)}&user_id=${supa.eq(uid)}", body.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    // ---- Measurements ----

    fun measurements(groupId: String): Res<List<Measurement>> {
        return when (val r = supa.restArr("GET", "measurements",
            "select=*&group_id=${supa.eq(groupId)}&user_id=${supa.eq(uid)}&order=recorded_at.desc&limit=20")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { Measurement.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun insertMeasurement(groupId: String, fields: Map<String, Double?>): Res<Unit> {
        val body = JSONObject().put("group_id", groupId).put("user_id", uid)
        for ((k, v) in fields) body.put(k, if (v == null) JSONObject.NULL else v)
        return when (val r = supa.rest("POST", "measurements", "", body.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }

    // ---- Pot ----

    fun potPayments(groupId: String): Res<List<PotPayment>> {
        return when (val r = supa.restArr("GET", "pot_payments", "select=*&group_id=${supa.eq(groupId)}")) {
            is Res.Ok -> Res.Ok((0 until r.v.length()).map { PotPayment.fromJson(r.v.getJSONObject(it)) })
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun markPaid(groupId: String, memberUserId: String, amountCents: Int, paid: Boolean): Res<PotPayment> {
        val body = JSONObject()
            .put("group_id", groupId)
            .put("user_id", memberUserId)
            .put("amount_cents", amountCents)
            .put("status", if (paid) "paid" else "unpaid")
            .put("marked_by", uid)
            .put("marked_at", java.time.Instant.now().toString())
        return when (val r = supa.restObj("POST", "pot_payments",
            "on_conflict=group_id,user_id&select=*", body.toString(), "resolution=merge-duplicates,return=representation")) {
            is Res.Ok -> Res.Ok(PotPayment.fromJson(r.v))
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun paidCount(groupId: String): Res<Int> {
        return when (val r = supa.restArr("GET", "pot_payments",
            "select=status&group_id=${supa.eq(groupId)}&status=eq.paid")) {
            is Res.Ok -> Res.Ok(r.v.length())
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** Reset the pot for a new competition: everyone unpaid (admin only). */
    fun resetPot(groupId: String): Res<Unit> {
        val body = JSONObject()
            .put("status", "unpaid")
            .put("marked_by", JSONObject.NULL)
            .put("marked_at", JSONObject.NULL)
        return when (val r = supa.rest("PATCH", "pot_payments", "group_id=${supa.eq(groupId)}", body.toString())) {
            is Res.Ok -> Res.Ok(Unit)
            is Res.Err -> Res.Err(r.msg)
        }
    }
}
