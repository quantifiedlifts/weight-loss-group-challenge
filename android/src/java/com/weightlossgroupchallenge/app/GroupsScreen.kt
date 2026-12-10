package com.weightlossgroupchallenge.app

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * My Groups — every group the user is a member of, each with its own
 * rank and next weigh-in due. Join by invite code or invite link, or
 * create a group. One profile, many groups.
 */
class GroupsScreen(private val act: MainActivity) : Screen {
    private var root: View? = null
    private lateinit var groupsTitle: TextView
    private lateinit var listCol: LinearLayout
    private lateinit var err: TextView
    private lateinit var loading: TextView
    private lateinit var followingCol: LinearLayout
    private lateinit var followingErr: TextView
    private lateinit var followingLoading: TextView
    // Weigh-in box (v1.0.25): today's weight, above the group list.
    private lateinit var weighInState: TextView
    private lateinit var weighInInput: android.widget.EditText
    private lateinit var weighInBtn: android.widget.Button
    private lateinit var weighInErr: TextView

    override fun view(): View {
        if (root != null) return root!!
        val col = act.column()

        // Weigh-in box (v1.0.25, FatMasters pattern): the daily action is
        // the first thing on the home screen, above the group list. It logs
        // through the exact same solo weigh-in path as the profile (one per
        // day, same table) — there is no second weigh-in store. The group
        // list order below is unchanged: My groups first.
        val weighInCard = act.card()
        weighInCard.addView(act.title("Today's weigh-in", 18f))
        weighInState = act.sub("Loading…")
        weighInCard.addView(weighInState)
        val wRow = act.row()
        weighInInput = act.input("Weight", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL)
        weighInInput.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        wRow.addView(weighInInput)
        weighInBtn = act.primaryBtn("Log weight") {}
        // primaryBtn() is MATCH_PARENT width — inside this row it took the
        // whole row and squeezed the input to nothing (v1.0.25 regression,
        // same as the v1.0.22 gear bug). Force wrap-content, as in the
        // v1.0.24 gear fix.
        weighInBtn.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 0, 0) }
        weighInBtn.minimumWidth = 0
        wRow.addView(weighInBtn)
        weighInCard.addView(wRow)
        weighInErr = act.errorBox()
        weighInCard.addView(weighInErr)
        col.addView(weighInCard)

        weighInBtn.setOnClickListener {
            val n = weighInInput.text.toString().trim().toDoubleOrNull()
            if (n == null || n <= 0) {
                weighInErr.showError("Enter a weight above 0.")
                return@setOnClickListener
            }
            weighInErr.hideBox()
            weighInBtn.isEnabled = false
            bg {
                val unitPref = act.profile?.unitPref ?: "lbs"
                when (val r = act.api.submitWeighIn(displayToKg(n, unitPref))) {
                    is Res.Ok -> ui {
                        weighInBtn.isEnabled = true
                        weighInInput.setText("")
                        loadWeighInBox()
                    }
                    is Res.Err -> ui {
                        weighInBtn.isEnabled = true
                        weighInErr.showError(if (r.msg.contains("duplicate", ignoreCase = true)) "Already logged today." else r.msg)
                    }
                }
            }
        }

        // My groups first — the groups you're in are what you open most.
        groupsTitle = act.title("My groups", 18f)
        col.addView(groupsTitle)
        loading = act.sub("Loading your groups…")
        col.addView(loading)
        err = act.errorBox()
        col.addView(err)
        listCol = LinearLayout(act)
        listCol.orientation = LinearLayout.VERTICAL
        col.addView(listCol)

        // Join by invite code card
        val joinCard = act.card()
        joinCard.addView(act.title("Join a group", 18f))
        joinCard.addView(act.sub("Got an invite code from a friend? Enter it to join their group."))
        val joinErr = act.errorBox()
        val joinNotice = act.noticeBox()
        joinCard.addView(joinErr)
        joinCard.addView(joinNotice)
        joinCard.addView(act.label("Invite code"))
        val codeInput = act.input("e.g. K7X2PQ")
        joinCard.addView(codeInput)
        val joinBtn = act.primaryBtn("Join group") {}
        joinCard.addView(joinBtn)
        joinCard.addView(act.label("Invite link"))
        val linkInput = act.input("Paste a group invite link")
        joinCard.addView(linkInput)
        val linkBtn = act.secondaryBtn("Join with link") {}
        joinCard.addView(linkBtn)
        col.addView(joinCard)

        joinBtn.setOnClickListener {
            val code = codeInput.text.toString().trim()
            if (code.isBlank()) {
                joinErr.showError("Enter an invite code.")
                return@setOnClickListener
            }
            joinErr.hideBox()
            joinNotice.hideBox()
            joinBtn.isEnabled = false
            bg {
                // A pasted full invite link lands in this field too:
                // extract the token after the last "/" and join by token.
                val byToken = code.contains("/")
                val token = if (byToken) code.substringAfterLast("/").substringBefore("?").trim() else ""
                val r = if (byToken && token.isNotBlank()) act.api.joinByToken(token) else act.api.joinByCode(code)
                when (r) {
                    is Res.Ok -> ui {
                        joinBtn.isEnabled = true
                        codeInput.setText("")
                        joinNotice.showNotice("Joined. The group is in your list above.")
                        load()
                    }
                    is Res.Err -> ui { joinBtn.isEnabled = true; joinErr.showError(r.msg) }
                }
            }
        }

        linkBtn.setOnClickListener {
            val raw = linkInput.text.toString().trim()
            val token = raw.substringAfterLast("/").substringBefore("?").trim()
            if (token.isBlank() || token == raw) {
                joinErr.showError("Paste a full invite link, e.g. weightlossgroupchallenge.com/join/…")
                return@setOnClickListener
            }
            act.push(JoinScreen(act, token))
        }

        val createBtn = act.primaryBtn("Create a group") { act.push(CreateGroupScreen(act)) }
        col.addView(createBtn)

        // Follow someone — no group needed (008). Enter a friend's follow
        // code to send a request; they accept before you see anything.
        val followCard = act.card()
        followCard.addView(act.title("Follow someone", 18f))
        followCard.addView(act.sub("Got a friend's follow code? Enter it to send them a follow request. No group needed — you'll see how they're doing once they accept."))
        val followErr = act.errorBox()
        val followNotice = act.noticeBox()
        followCard.addView(followErr)
        followCard.addView(followNotice)
        followCard.addView(act.label("Follow code"))
        val followCodeInput = act.input("e.g. K7X2PQ")
        followCard.addView(followCodeInput)
        val followBtn = act.primaryBtn("Send follow request") {}
        followCard.addView(followBtn)
        col.addView(followCard)

        followBtn.setOnClickListener {
            val code = followCodeInput.text.toString().trim()
            if (code.isBlank()) {
                followErr.showError("Enter a follow code.")
                return@setOnClickListener
            }
            followErr.hideBox()
            followNotice.hideBox()
            followBtn.isEnabled = false
            bg {
                when (val r = act.api.findProfileByFollowCode(code)) {
                    is Res.Err -> ui { followBtn.isEnabled = true; followErr.showError(r.msg) }
                    is Res.Ok -> {
                        val target = r.v
                        when {
                            target == null -> ui { followBtn.isEnabled = true; followErr.showError("No one has that follow code. Check it and try again.") }
                            target.id == act.api.uid -> ui { followBtn.isEnabled = true; followErr.showError("That's your own follow code — share it with a friend instead.") }
                            else -> when (val s = act.api.sendFollowRequest(target.id)) {
                                is Res.Ok -> ui {
                                    followBtn.isEnabled = true
                                    followCodeInput.setText("")
                                    followNotice.showNotice("Request sent to ${target.displayName}. They'll need to accept before you can see their progress.")
                                }
                                is Res.Err -> ui {
                                    followBtn.isEnabled = true
                                    // Unique (follower, following): a request or follow already exists.
                                    if (s.msg.contains("duplicate", ignoreCase = true)) {
                                        bg {
                                            val st = act.api.followStatus(act.api.uid, target.id)
                                            ui {
                                                if (st is Res.Ok && st.v == "accepted") {
                                                    followErr.showError("You're already following ${target.displayName}.")
                                                } else {
                                                    followErr.showError("Request already sent to ${target.displayName} — waiting for them to accept.")
                                                }
                                            }
                                        }
                                    } else {
                                        followErr.showError(s.msg)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        col.addView(act.title("People I follow", 18f))
        followingLoading = act.sub("Loading people you follow…")
        col.addView(followingLoading)
        followingErr = act.errorBox()
        col.addView(followingErr)
        followingCol = LinearLayout(act)
        followingCol.orientation = LinearLayout.VERTICAL
        col.addView(followingCol)

        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    override fun onShow() {
        load()
        loadFollowing()
        loadWeighInBox()
    }

    /** Weigh-in box state: today's weight if logged, else the log form. */
    private fun loadWeighInBox() {
        if (!::weighInState.isInitialized) return
        bg {
            val unitPref = act.profile?.unitPref ?: "lbs"
            val today = todayISO()
            val ws = act.api.soloWeighIns()
            val todays = if (ws is Res.Ok) ws.v.firstOrNull { it.weighedOn == today } else null
            ui {
                weighInInput.hint = "Weight ($unitPref)"
                if (todays != null) {
                    weighInState.text = "${formatWeight(todays.weightKg, unitPref)} ✓ — logged in your solo log, counts in every group you're in."
                    weighInInput.visibility = View.GONE
                    weighInBtn.visibility = View.GONE
                } else {
                    weighInState.text = "Log today's weight — it counts in every group you're in."
                    weighInInput.visibility = View.VISIBLE
                    weighInBtn.visibility = View.VISIBLE
                }
            }
        }
    }

    override fun refreshDisplay() {
        root = null
    }

    /** People I follow (008): leaderboard-style rows, no group needed.
     * One person's solo weigh-ins give start (first) and latest weight;
     * latest check-in + open fast give the live badges. Small N, so the
     * per-person queries run one after another. */
    private fun loadFollowing() {
        if (!::followingCol.isInitialized) return
        followingLoading.visibility = View.VISIBLE
        followingErr.hideBox()
        followingCol.removeAllViews()
        bg {
            val followsRes = act.api.listFollowing()
            if (followsRes is Res.Err) {
                ui { followingLoading.visibility = View.GONE; followingErr.showError(followsRes.msg) }
                return@bg
            }
            val follows = (followsRes as Res.Ok).v
            if (follows.isEmpty()) {
                ui {
                    followingLoading.visibility = View.GONE
                    val empty = act.card()
                    empty.addView(act.sub("You're not following anyone yet. Ask a friend for their follow code above."))
                    followingCol.addView(empty)
                }
                return@bg
            }
            val profsRes = act.api.profilesFor(follows.map { it.followingId })
            val profs = if (profsRes is Res.Ok) profsRes.v.associateBy { it.id } else emptyMap()
            data class Row(
                val follow: Follow,
                val profile: Profile,
                val first: SoloWeighIn?,
                val latest: SoloWeighIn?,
                val checkIn: CheckInRow?,
                val fast: FastRow?
            )
            val rows = ArrayList<Row>()
            for (f in follows) {
                val p = profs[f.followingId] ?: continue
                val wRes = act.api.soloWeighInsFor(p.id)
                val ws = if (wRes is Res.Ok) wRes.v else emptyList()
                val ciRes = act.api.latestCheckInFor(p.id)
                val ci = if (ciRes is Res.Ok) ciRes.v else null
                val fastRes = act.api.openFastFor(p.id)
                val fast = if (fastRes is Res.Ok) fastRes.v else null
                rows.add(Row(f, p, ws.firstOrNull(), ws.lastOrNull(), ci, fast))
            }
            ui {
                followingLoading.visibility = View.GONE
                val unitPref = act.profile?.unitPref ?: "lbs"
                for (row in rows) {
                    val p = row.profile
                    val card = act.card()
                    val nameRow = act.row()
                    nameRow.addView(act.avatarView(p.displayName, p.avatarUrl, 40))
                    nameRow.addView(act.body(p.displayName, 16f, true))
                    card.addView(nameRow)
                    if (row.first != null && row.latest != null) {
                        val pct = (row.first.weightKg - row.latest.weightKg) / row.first.weightKg * 100
                        val totalKg = row.first.weightKg - row.latest.weightKg
                        val total = totalKg * (if (unitPref == "kg") 1.0 else LB_PER_KG)
                        val pctSign = if (pct > 0) "−" else if (pct < 0) "+" else ""
                        val totalSign = if (total > 0) "−" else if (total < 0) "+" else ""
                        card.addView(act.sub(
                            "$pctSign${String.format("%.1f", kotlin.math.abs(pct))}% · $totalSign${String.format("%.1f", kotlin.math.abs(total))} $unitPref total · now ${formatWeight(row.latest.weightKg, unitPref)}" +
                            if (p.goalWeightKg != null) " · goal −${String.format("%.1f", (row.first.weightKg - p.goalWeightKg) / row.first.weightKg * 100)}%" else ""
                        ))
                        card.addView(act.sub("Start ${formatWeight(row.first.weightKg, unitPref)} · Last weigh-in ${formatDate(row.latest.weighedOn)}"))
                    } else {
                        card.addView(act.sub("No weigh-in yet"))
                    }
                    if (p.glp1Medication != null) card.addView(act.sub("On ${p.glp1Medication}"))
                    val badges = ArrayList<String>()
                    if (row.checkIn != null && isLiveCheckIn(row.checkIn.checkedInAt)) {
                        badges.add("${activityEmoji(row.checkIn.activity)} ${activityText(row.checkIn.activity, row.checkIn.customLabel)} · ${timeAgo(row.checkIn.checkedInAt)}")
                    }
                    if (row.fast != null) {
                        badges.add("⏱️ Fasting ${formatElapsedShort(row.fast.startedAt)}")
                    }
                    if (badges.isNotEmpty()) {
                        val badgeRow = act.row()
                        for (b in badges) badgeRow.addView(act.badge(b, true))
                        card.addView(badgeRow)
                    }
                    card.addView(act.linkBtn("Unfollow") {
                        bg {
                            when (val r = act.api.deleteFollow(row.follow.id)) {
                                is Res.Ok -> ui { loadFollowing() }
                                is Res.Err -> ui { followingErr.showError(r.msg) }
                            }
                        }
                    })
                    followingCol.addView(card)
                }
            }
        }
    }

    private fun load() {
        if (!::listCol.isInitialized) return
        loading.visibility = View.VISIBLE
        err.hideBox()
        listCol.removeAllViews()
        bg {
            val groupsRes = act.api.listGroups()
            if (groupsRes is Res.Err) {
                ui { loading.visibility = View.GONE; err.showError(groupsRes.msg) }
                return@bg
            }
            val groups = (groupsRes as Res.Ok).v
            val ranksRes = act.api.myLeaderboardEntries(groups.map { it.id })
            val ranks = if (ranksRes is Res.Ok) ranksRes.v.associateBy { it.groupId } else emptyMap()
            ui {
                loading.visibility = View.GONE
                groupsTitle.text = "My groups (${groups.size})"
                if (groups.isEmpty()) {
                    val empty = act.card()
                    empty.addView(act.body("You are not in any group yet."))
                    empty.addView(act.sub("Create one below, or join with an invite code."))
                    listCol.addView(empty)
                    return@ui
                }
                for (g in groups) {
                    val card = act.card()
                    val headRow = act.row()
                    headRow.addView(act.avatarView(g.name, g.avatarUrl, 48))
                    val titleTv = act.title(g.name, 17f)
                    titleTv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    headRow.addView(titleTv)
                    card.addView(headRow)
                    card.addView(act.sub(
                        if (g.kind == "support") "Started ${formatDate(g.startDate)} · No end date"
                        else "${formatDate(g.startDate)} – ${if (g.endDate != null) formatDate(g.endDate!!) else "no end date"}"
                    ))
                    val badges = act.row()
                    badges.addView(act.badge(g.status))
                    badges.addView(act.badge(if (g.kind == "support") "Support group" else "Competition"))
                    if (g.kind != "support") badges.addView(act.badge(cadenceLabel(g.cadence)))
                    badges.addView(act.badge(rankingLabel(g.rankingMetric)))
                    if (g.kind == "competition" && g.buyInCents > 0) badges.addView(act.badge("$${Math.round(g.buyInCents / 100.0)} buy-in"))
                    card.addView(badges)
                    val entry = ranks[g.id]
                    val rankText = when {
                        entry == null || (entry.percentLost == null && entry.lostKg == null) -> "No weigh-in yet"
                        g.rankingMetric == "percent" && entry.percentLost != null ->
                            "#${entry.rankPercent} · ${String.format("%.1f", entry.percentLost)}% lost"
                        g.rankingMetric == "lbs" && entry.lostKg != null ->
                            "#${entry.rankLbs} · ${String.format("%.1f", entry.lostKg * LB_PER_KG)} lbs lost"
                        else -> "#${if (g.rankingMetric == "percent") entry.rankPercent else entry.rankLbs}"
                    }
                    val dueText = when {
                        g.status == "closed" -> "Closed"
                        g.kind == "support" || g.status == "finished" -> "Support mode — weigh in whenever"
                        else -> "Next weigh-in due ${formatDate(nextWeighInDue(g.startDate, g.endDate ?: g.startDate, g.cadence))}"
                    }
                    card.addView(act.body(rankText, 15f, true))
                    card.addView(act.sub(dueText))
                    card.addView(act.secondaryBtn("Go to group") { act.push(GroupDetailScreen(act, g.id)) })
                    card.setOnClickListener { act.push(GroupDetailScreen(act, g.id)) }
                    listCol.addView(card)
                }
            }
        }
    }
}
