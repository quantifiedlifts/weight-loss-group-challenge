package com.weightlossgroupchallenge.app

import android.graphics.Color
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Group detail — tabbed shell (plan §8). Tabs: Home, Weigh In, Feed,
 * Measure, Pot, Members, Settings (Settings is admin-only, 015).
 * Each tab fetches its own data on open, so switching tabs always shows fresh data.
 */
class GroupDetailScreen(private val act: MainActivity, private val groupId: String) : Screen {
    private var root: View? = null
    private lateinit var col: LinearLayout
    private lateinit var tabRow: LinearLayout
    private var tabScroll: HorizontalScrollView? = null
    private lateinit var contentCol: LinearLayout
    private lateinit var loading: TextView
    private lateinit var err: TextView

    private var group: Group? = null
    private var members: List<Member> = emptyList()
    private var adminIds: List<String> = emptyList()
    private var tab = "home"
    private var pendingNotice: String? = null

    private val tabs = listOf(
        "home" to "Home",
        "weighin" to "Weigh In",
        "feed" to "Feed",
        "measure" to "Measure",
        "pot" to "Pot",
        "members" to "Members",
        "settings" to "Settings"
    )

    override fun view(): View {
        if (root != null) return root!!
        col = act.column()
        loading = act.sub("Loading group…")
        col.addView(loading)
        err = act.errorBox()
        col.addView(err)
        newTabRow()
        contentCol = LinearLayout(act)
        contentCol.orientation = LinearLayout.VERTICAL
        col.addView(contentCol)
        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    override fun onShow() = load()

    override fun refreshDisplay() {
        root = null
    }

    // Admin = in group_admins (primary or co-admin, 015).
    // groups.admin_id is only the primary admin now.
    private fun isAdmin(): Boolean = adminIds.contains(act.supa.userId)
    private fun isPrimaryAdmin(): Boolean = group?.adminId == act.supa.userId

    private fun load() {
        if (!::col.isInitialized) return
        loading.visibility = View.VISIBLE
        err.hideBox()
        bg {
            val gRes = act.api.getGroup(groupId)
            if (gRes is Res.Err) {
                ui {
                    loading.visibility = View.GONE
                    err.showError(gRes.msg)
                    col.addView(act.secondaryBtn("Back to My Groups") { act.pop() })
                }
                return@bg
            }
            val g = (gRes as Res.Ok).v
            val mRes = act.api.listMembers(groupId)
            val m = if (mRes is Res.Ok) mRes.v else emptyList()
            val aRes = act.api.getGroupAdmins(groupId)
            val a = if (aRes is Res.Ok) aRes.v else emptyList()
            ui {
                loading.visibility = View.GONE
                group = g
                members = m
                adminIds = a
                renderHeader()
                renderTabs()
                renderTab()
                val notice = pendingNotice
                if (notice != null) {
                    pendingNotice = null
                    val n = act.noticeBox()
                    n.text = notice
                    n.visibility = View.VISIBLE
                    contentCol.addView(n, 0)
                }
            }
        }
    }

    private fun renderHeader() {
        val g = group ?: return
        // Remove previous header (everything before tabRow is header/loading).
        // Simplest: rebuild the whole column header area by clearing col and re-adding.
        col.removeAllViews()
        col.addView(err)
        val back = act.linkBtn("← My Groups") { act.pop() }
        col.addView(back)
        // Header: group picture + name + a gear that opens Settings —
        // the Settings tab is 7th and off-screen on a phone.
        val headRow = act.row()
        headRow.addView(act.avatarView(g.name, g.avatarUrl, 56))
        val headMain = act.column()
        headMain.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        headMain.addView(act.title(g.name, 28f))
        headRow.addView(headMain)
        // Gear is admin-only (015): non-admins get no Settings at all.
        // The button itself stays the small wrap-content square from
        // the v1.0.24 fix — never full-width again.
        if (isAdmin()) {
            val gearBtn = act.secondaryBtn("⚙️") {}
            // secondaryBtn() is MATCH_PARENT width (full-width button) — inside
            // this header row it took the whole row and squeezed the title to
            // nothing (v1.0.22 bug). Force wrap-content so it's a small square
            // button sized to its icon, sitting next to the title.
            gearBtn.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 0) }
            gearBtn.minimumWidth = 0
            gearBtn.setOnClickListener { tab = "settings"; renderTabs(); renderTab() }
            headRow.addView(gearBtn)
        }
        col.addView(headRow)
        val badges = act.row()
        badges.addView(act.badge(g.status))
        badges.addView(act.badge(if (g.kind == "support") "Support group" else "Competition"))
        if (isPrimaryAdmin()) badges.addView(act.badge("You are the admin", true))
        else if (isAdmin()) badges.addView(act.badge("You are a co-admin", true))
        if (g.winnerId != null) badges.addView(act.badge("Finished", true))
        col.addView(badges)
        if (g.kind == "support") {
            col.addView(act.body("Started ${formatDate(g.startDate)} · No end date", 15f, true))
            col.addView(act.sub("Weigh in whenever · Ranked by ${rankingLabel(g.rankingMetric)}"))
        } else {
            col.addView(act.body("${formatDate(g.startDate)} – ${if (g.endDate != null) formatDate(g.endDate!!) else "no end date"}", 15f, true))
            col.addView(act.sub("${cadenceLabel(g.cadence)} · Ranked by ${rankingLabel(g.rankingMetric)} · Buy-in ${formatMoney(g.buyInCents)}"))
        }
        if (g.groupChatLink.isNotBlank()) {
            col.addView(act.linkBtn("Open group chat") { act.openUrl(g.groupChatLink) })
        }
        if (g.status == "closed") {
            col.addView(act.sub("This group is closed. Members keep their profiles and history, but nothing new can be added."))
        }
        newTabRow()
        contentCol = LinearLayout(act)
        contentCol.orientation = LinearLayout.VERTICAL
        col.addView(contentCol)
        renderTabs()
    }

    // v1.0.29: the tab row is wider than a phone screen (7 tabs), and as a
    // plain LinearLayout the overflow tabs (Pot, Members, Settings) were
    // clipped off the edge with no way to reach them — swiping did nothing.
    // Wrap it in a HorizontalScrollView. The row must be WRAP_CONTENT wide
    // inside the scroll view, or it sizes to the screen and stays clipped.
    private fun newTabRow() {
        tabRow = act.row()
        tabRow.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        val scroll = HorizontalScrollView(act)
        scroll.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        scroll.isHorizontalScrollBarEnabled = false
        scroll.addView(tabRow)
        tabScroll = scroll
        col.addView(scroll)
    }

    private fun renderTabs() {
        tabRow.removeAllViews()
        val g = group ?: return
        // Closed groups are read-only: leaderboard + members only.
        // Support groups have no pot.
        val visible = tabs.filter {
            !(g.status == "closed" && it.first != "home" && it.first != "members") &&
                !(g.kind == "support" && it.first == "pot") &&
                !(it.first == "settings" && !isAdmin())
        }
        if (visible.none { it.first == tab }) tab = "home"
        var selectedBtn: Button? = null
        for ((id, label) in visible) {
            val b = Button(act)
            b.text = label
            b.isAllCaps = false
            b.setTextSize(Display.sp(14f))
            val bgd = android.graphics.drawable.GradientDrawable()
            if (id == tab) {
                bgd.setColor(Theme.accent)
                b.setTextColor(Color.WHITE)
            } else {
                bgd.setColor(Theme.surface)
                b.setTextColor(Theme.text)
            }
            bgd.setStroke(act.dp(1), Theme.accent)
            bgd.cornerRadius = act.dp(8).toFloat()
            b.background = bgd
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 0, act.dp(6), act.dp(8))
            b.layoutParams = lp
            b.setOnClickListener { tab = id; renderTabs(); renderTab() }
            if (id == tab) selectedBtn = b
            tabRow.addView(b)
        }
        // Keep the selected tab visible: jumping to Pot via the Home
        // "Mark who paid" button switches content, but without this the
        // highlighted tab itself stays scrolled off-screen.
        selectedBtn?.let { sel ->
            sel.post { tabScroll?.smoothScrollTo(maxOf(0, sel.left - act.dp(16)), 0) }
        }
    }

    private fun renderTab() {
        contentCol.removeAllViews()
        val g = group ?: return
        when (tab) {
            "home" -> renderHome(g)
            "weighin" -> renderWeighIn(g)
            "feed" -> renderFeed(g)
            "measure" -> renderMeasure(g)
            "pot" -> renderPot(g)
            "members" -> renderMembers(g)
            "settings" -> renderSettings(g)
        }
    }

    // ---- shared leaderboard helpers ----

    private fun formatLost(entry: LeaderboardEntry, metric: String, unitPref: String): String {
        if (metric == "percent") {
            if (entry.percentLost == null) return "—"
            val sign = if (entry.percentLost > 0) "−" else if (entry.percentLost < 0) "+" else ""
            return "$sign${String.format("%.1f", kotlin.math.abs(entry.percentLost))}%"
        }
        if (entry.lostKg == null) return "—"
        val lostDisplay = entry.lostKg * (if (unitPref == "kg") 1.0 else LB_PER_KG)
        val sign = if (lostDisplay > 0) "−" else if (lostDisplay < 0) "+" else ""
        return "$sign${String.format("%.1f", kotlin.math.abs(lostDisplay))} $unitPref"
    }

    private fun statusBadges(status: MemberStatus?): LinearLayout? {
        if (status == null) return null
        val badges = ArrayList<String>()
        if (status.lastCheckInActivity != null && isLiveCheckIn(status.lastCheckInAt)) {
            badges.add("${activityEmoji(status.lastCheckInActivity)} ${activityText(status.lastCheckInActivity, status.lastCheckInCustomLabel)} · ${timeAgo(status.lastCheckInAt!!)}")
        }
        if (status.fastingSince != null) {
            badges.add("⏱️ Fasting ${formatElapsedShort(status.fastingSince)}")
        }
        if (badges.isEmpty()) return null
        val row = act.row()
        for (b in badges) row.addView(act.badge(b, true))
        return row
    }

    private fun leaderboardRows(
        parent: LinearLayout, g: Group, entries: List<LeaderboardEntry>,
        statusByUser: Map<String, MemberStatus>, weighedIn: Set<String>, unitPref: String
    ) {
        val metric = g.rankingMetric
        val sorted = sortLeaderboard(entries, metric)
        val leader = leaderEntry(sorted)
        if (sorted.isEmpty()) {
            parent.addView(act.sub("No members yet."))
            return
        }
        for (entry in sorted) {
            val hasWeighIn = entry.percentLost != null || entry.lostKg != null
            val rank = if (hasWeighIn) (if (metric == "percent") entry.rankPercent else entry.rankLbs) else null
            val missed = hasWeighIn && !weighedIn.contains(entry.userId) && g.status != "finished"
            val row = act.row()
            val rankTv = act.body(if (rank != null) "$rank" else "—", 16f, true)
            rankTv.gravity = android.view.Gravity.CENTER
            rankTv.setTextColor(Theme.accentText)
            rankTv.background = roundedBg(Theme.accentSoft, act.dp(18))
            rankTv.layoutParams = LinearLayout.LayoutParams(act.dp(36), act.dp(36))
            row.addView(rankTv)
            row.addView(act.avatarView(entry.displayName, entry.avatarUrl, 40))
            val main = LinearLayout(act)
            main.orientation = LinearLayout.VERTICAL
            main.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            val nameLine = act.body(
                entry.displayName + (if (entry.userId == act.supa.userId) " (you)" else ""), 16f, true
            )
            main.addView(nameLine)
            val sub1 = StringBuilder(formatLost(entry, metric, unitPref))
            // Total lost, next to the % when the board ranks by %
            // (when it ranks by lbs, the main number already is the total).
            if (metric == "percent" && entry.lostKg != null) {
                val total = entry.lostKg * (if (unitPref == "kg") 1.0 else LB_PER_KG)
                val sign = if (total > 0) "−" else if (total < 0) "+" else ""
                sub1.append(" · $sign${String.format("%.1f", kotlin.math.abs(total))} $unitPref total")
            }
            if (entry.latestWeightKg != null) sub1.append(" · now ${formatWeight(entry.latestWeightKg, unitPref)}")
            formatLbsBack(entry, leader, metric, unitPref)?.let { sub1.append(" · $it") }
            if (entry.goalPercent != null) {
                sub1.append(" · goal −${String.format("%.1f", entry.goalPercent)}%")
                if (entry.progressToGoal != null && entry.percentLost != null) {
                    sub1.append(" · ${Math.round(entry.progressToGoal * 100)}% there")
                }
            }
            if (entry.glp1Medication != null) sub1.append(" · On ${entry.glp1Medication}")
            main.addView(act.sub(sub1.toString(), 14f))
            val sub2 = StringBuilder(
                if (entry.startWeightKg != null) {
                    "Start ${formatWeight(entry.startWeightKg, unitPref)}" +
                        if (entry.latestRecordedAt != null) " · Last weigh-in ${formatDate(entry.latestRecordedAt.substring(0, 10))}" else ""
                } else "No weigh-in yet"
            )
            if (missed) sub2.append(" · missed this period")
            main.addView(act.sub(sub2.toString(), 13f))
            statusBadges(statusByUser[entry.userId])?.let { main.addView(it) }
            // Race to the finish line: progress from start weight toward
            // goal weight, with a FINISH marker at the goal end. The rank
            // list stays — this is the same board read as a race.
            if (entry.goalPercent != null && entry.progressToGoal != null && entry.startWeightKg != null) {
                val goalKg = entry.startWeightKg * (1 - entry.goalPercent / 100)
                val raceLabel = act.row()
                val startTv = act.sub("Start ${formatWeight(entry.startWeightKg, unitPref)}", 13f)
                startTv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                raceLabel.addView(startTv)
                raceLabel.addView(act.sub("🏁 FINISH ${formatWeight(goalKg, unitPref)}", 13f))
                main.addView(raceLabel)
                main.addView(act.progressBar(entry.progressToGoal.toFloat(), 10))
            }
            row.addView(main)
            if (g.winnerId == entry.userId) row.addView(act.badge("Winner", true))
            parent.addView(row)
            parent.addView(act.vspace(8))
        }
    }

    // ---- Home tab ----

    private fun renderHome(g: Group) {
        val unitPref = act.profile?.unitPref ?: "lbs"
        // Support groups and finished competitions: weigh in whenever,
        // one a day. Competition groups: one weigh-in per cadence period.
        val isSupportMode = g.kind == "support" || g.status == "finished"
        val today = todayISO()
        val periodStart = currentPeriodStart(g.startDate, g.cadence)
        val due = if (g.endDate != null) nextWeighInDue(g.startDate, g.endDate!!, g.cadence) else today
        val loadingTv = act.sub("Loading leaderboard…")
        contentCol.addView(loadingTv)
        bg {
            val entriesRes = act.api.leaderboard(g.id)
            if (entriesRes is Res.Err) {
                ui { contentCol.removeAllViews(); val e = act.errorBox(); e.showError(entriesRes.msg); contentCol.addView(e) }
                return@bg
            }
            val entries = (entriesRes as Res.Ok).v
            val statusRes = act.api.memberStatus(g.id)
            val statusByUser = if (statusRes is Res.Ok) statusRes.v.associateBy { it.userId } else emptyMap()
            // Weighed in this period? Profile weigh-ins (solo_weigh_ins).
            val memberIds = entries.map { it.userId }
            val weighedRes = act.api.weighedInUserIds(memberIds, if (isSupportMode) today else periodStart, if (isSupportMode) null else due)
            val weighedIn = if (weighedRes is Res.Ok) weighedRes.v else emptySet()
            val potRes = act.api.potPayments(g.id)
            val paidCount = if (potRes is Res.Ok) potRes.v.count { it.status == "paid" && entries.any { e -> e.userId == it.userId } } else 0
            ui {
                contentCol.removeAllViews()
                val iWeighedIn = weighedIn.contains(act.supa.userId)
                val banner = act.noticeBox()
                if (isSupportMode) {
                    banner.text = "Support mode — weigh in whenever you like, once a day." +
                        if (iWeighedIn) " You weighed in today ✓" else ""
                } else {
                    banner.text = "${periodLabel(g.startDate, g.cadence)} · next weigh-in due ${formatDate(due)}" +
                        if (iWeighedIn) " — you weighed in this period ✓" else " — you haven’t weighed in yet this period"
                }
                banner.visibility = View.VISIBLE
                if (!iWeighedIn && !isSupportMode) {
                    banner.setBackgroundColor(Theme.bannerBg)
                    banner.setTextColor(Theme.bannerText)
                }
                contentCol.addView(banner)

                val myEntry = entries.find { it.userId == act.supa.userId }
                val myRank = myEntry?.let { if (g.rankingMetric == "percent") it.rankPercent else it.rankLbs }
                if (myEntry != null && myRank != null && (myEntry.percentLost != null || myEntry.lostKg != null)) {
                    val rankCard = act.card()
                    rankCard.addView(act.title("Your rank", 17f))
                    val rankRow = act.row()
                    val rankBig = TextView(act)
                    rankBig.text = "#$myRank"
                    rankBig.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Display.sp(34f))
                    rankBig.setTypeface(null, android.graphics.Typeface.BOLD)
                    rankBig.setTextColor(Theme.accent)
                    rankRow.addView(rankBig)
                    val line = StringBuilder("of ${entries.size}")
                    if (g.rankingMetric == "percent" && myEntry.percentLost != null) {
                        line.append(" · −${String.format("%.1f", myEntry.percentLost)}% lost")
                    }
                    if (g.rankingMetric == "lbs" && myEntry.lostKg != null) {
                        line.append(" · −${String.format("%.1f", myEntry.lostKg * (if (unitPref == "kg") 1.0 else LB_PER_KG))} $unitPref lost")
                    }
                    if (myEntry.goalPercent != null && myEntry.progressToGoal != null) {
                        line.append(" · ${Math.round(myEntry.progressToGoal * 100)}% of your −${String.format("%.1f", myEntry.goalPercent)}% goal")
                    }
                    val rankSub = act.body(line.toString(), 15f)
                    val rankSubLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    rankSubLp.setMargins(act.dp(10), 0, 0, 0)
                    rankSub.layoutParams = rankSubLp
                    rankRow.addView(rankSub)
                    rankCard.addView(rankRow)
                    contentCol.addView(rankCard)
                }

                act.supa.userId?.let { uid ->
                    buddyText(entries, uid, g.rankingMetric, unitPref)?.let { buddy ->
                        val buddyCard = act.card()
                        buddyCard.addView(act.title("Your buddy", 17f))
                        buddyCard.addView(act.body(buddy, 15f))
                        contentCol.addView(buddyCard)
                    }
                }

                val lbCard = act.card()
                lbCard.addView(act.title("Leaderboard", 17f))
                leaderboardRows(lbCard, g, entries, statusByUser, weighedIn, unitPref)
                contentCol.addView(lbCard)

                if (g.kind != "support") {
                    val potCard = act.card()
                    potCard.addView(act.title("Pot", 17f))
                    potCard.addView(act.body(formatMoney(g.buyInCents * paidCount), 24f, true))
                    potCard.addView(act.sub("in the pot · $paidCount of ${entries.size} paid"))
                    // v1.0.29: admin shortcut to the Mark paid list. The Pot
                    // tab sits off the right edge of the tab row, and this
                    // card itself had no way to reach it. Full-width button
                    // on its own line in the vertical card — same pattern as
                    // the Leave group button — so it cannot squeeze the total.
                    if (isAdmin()) {
                        val markBtn = act.secondaryBtn("Mark who paid") { tab = "pot"; renderTabs(); renderTab() }
                        potCard.addView(markBtn)
                    }
                    potCard.addView(act.sub("The app only tracks who paid — money moves to the admin's account outside the app."))
                    contentCol.addView(potCard)
                }

                val checkCard = act.card()
                checkCard.addView(act.title("Check in", 17f))
                renderCheckInButtons(checkCard, g)
                contentCol.addView(checkCard)

                // Leave group (015): Settings is admin-only, so
                // non-admins leave from here, at the bottom of Home.
                if (!isAdmin()) {
                    val leaveCard = act.card()
                    leaveCard.addView(act.title("Leave group", 17f))
                    leaveCard.addView(act.sub("You’ll stop appearing in this group. Your profile, weigh-ins and check-ins stay on your profile."))
                    val leaveErr = act.errorBox()
                    leaveCard.addView(leaveErr)
                    val leaveBtn = act.secondaryBtn("Leave group") {}
                    leaveCard.addView(leaveBtn)
                    leaveBtn.setOnClickListener {
                        act.confirm("Leave ${g.name}?", "You’ll stop appearing in this group. Your profile, weigh-ins and check-ins stay on your profile.") {
                            leaveBtn.isEnabled = false
                            bg {
                                when (val r = act.api.leaveGroup(g.id)) {
                                    is Res.Ok -> ui { act.pop() }
                                    is Res.Err -> ui { leaveBtn.isEnabled = true; leaveErr.showError(r.msg) }
                                }
                            }
                        }
                    }
                    contentCol.addView(leaveCard)
                }
            }
        }
    }

    private fun renderCheckInButtons(parent: LinearLayout, g: Group) {
        val err = act.errorBox()
        val notice = act.noticeBox()
        parent.addView(err)
        parent.addView(notice)
        val gymNameLabel = act.label("Gym name (optional)")
        val gymNameInput = act.input("e.g. Planet Fitness Maple Ridge")
        val gymHint = act.sub("Type the gym, then tap Check in at the gym.", 13f)
        gymNameLabel.visibility = View.GONE
        gymNameInput.visibility = View.GONE
        gymHint.visibility = View.GONE
        var gymArmed = false
        var customArmed = false
        val gymBtn = act.primaryBtn("🏋️ At the gym") {}
        val walkBtn = act.primaryBtn("🚶 Out for a walk") {}
        val runBtn = act.primaryBtn("🏃 Out for a run") {}
        val swimBtn = act.primaryBtn("🏊 Out for a swim") {}
        val bikeBtn = act.primaryBtn("🚴 Out for a bike ride") {}
        val hikeBtn = act.primaryBtn("🥾 Out for a hike") {}
        val yogaBtn = act.primaryBtn("🧘 Did yoga") {}
        val customBtn = act.primaryBtn("✨ Something else") {}
        val gymConfirm = act.primaryBtn("Check in at the gym") {}
        gymConfirm.visibility = View.GONE
        val gymCancel = act.secondaryBtn("Cancel") {}
        gymCancel.visibility = View.GONE
        val customActLabel = act.label("What did you do?")
        val customActInput = act.input("e.g. playing water polo")
        val customHint = act.sub("Type what you did, then tap Log activity.", 13f)
        val customLog = act.primaryBtn("Log activity") {}
        val customCancel = act.secondaryBtn("Cancel") {}
        customActLabel.visibility = View.GONE
        customActInput.visibility = View.GONE
        customHint.visibility = View.GONE
        customLog.visibility = View.GONE
        customCancel.visibility = View.GONE
        // Gym block sits right under the gym button, not below all 8
        // activities — otherwise the confirm is below the fold.
        parent.addView(gymBtn)
        parent.addView(gymNameLabel)
        parent.addView(gymNameInput)
        parent.addView(gymHint)
        parent.addView(gymConfirm)
        parent.addView(gymCancel)
        parent.addView(walkBtn)
        parent.addView(runBtn)
        parent.addView(swimBtn)
        parent.addView(bikeBtn)
        parent.addView(hikeBtn)
        parent.addView(yogaBtn)
        parent.addView(customBtn)
        parent.addView(customActLabel)
        parent.addView(customActInput)
        parent.addView(customHint)
        parent.addView(customLog)
        parent.addView(customCancel)
        val allCheckInBtns = listOf(gymBtn, walkBtn, runBtn, swimBtn, bikeBtn, hikeBtn, yogaBtn, customBtn, gymConfirm, customLog)
        var checkInBusy = false
        fun setCheckInBusy(busy: Boolean) {
            checkInBusy = busy
            for (b in allCheckInBtns) b.isEnabled = !busy
        }

        fun doCheckIn(activity: String, gymName: String? = null, customLabel: String? = null) {
            if (checkInBusy) return
            err.hideBox()
            notice.hideBox()
            setCheckInBusy(true)
            bg {
                when (val r = act.api.insertCheckIn(activity, gymName, customLabel)) {
                    is Res.Ok -> ui {
                        notice.showNotice(if (activity == "custom") "Checked in — ${customLabel ?: ""}." else "Checked in — ${activityLabel(activity).lowercase()}.")
                        gymArmed = false
                        customArmed = false
                        gymNameInput.setText("")
                        gymNameLabel.visibility = View.GONE
                        gymNameInput.visibility = View.GONE
                        gymHint.visibility = View.GONE
                        gymConfirm.visibility = View.GONE
                        gymCancel.visibility = View.GONE
                        customActInput.setText("")
                        customActLabel.visibility = View.GONE
                        customActInput.visibility = View.GONE
                        customHint.visibility = View.GONE
                        customLog.visibility = View.GONE
                        customCancel.visibility = View.GONE
                        renderTab()
                    }
                    is Res.Err -> ui { setCheckInBusy(false); err.showError(r.msg) }
                }
            }
        }
        gymCancel.setOnClickListener {
            gymArmed = false
            gymNameInput.setText("")
            gymNameLabel.visibility = View.GONE
            gymNameInput.visibility = View.GONE
            gymHint.visibility = View.GONE
            gymConfirm.visibility = View.GONE
            gymCancel.visibility = View.GONE
        }
        gymBtn.setOnClickListener {
            if (checkInBusy) return@setOnClickListener
            if (!gymArmed) {
                gymArmed = true
                gymNameLabel.visibility = View.VISIBLE
                gymNameInput.visibility = View.VISIBLE
                gymHint.visibility = View.VISIBLE
                gymConfirm.visibility = View.VISIBLE
                gymCancel.visibility = View.VISIBLE
            } else {
                doCheckIn("gym", gymNameInput.text.toString().trim().ifBlank { null })
            }
        }
        gymConfirm.setOnClickListener { doCheckIn("gym", gymNameInput.text.toString().trim().ifBlank { null }) }
        walkBtn.setOnClickListener { doCheckIn("walk", null) }
        runBtn.setOnClickListener { doCheckIn("run", null) }
        swimBtn.setOnClickListener { doCheckIn("swim", null) }
        bikeBtn.setOnClickListener { doCheckIn("bike", null) }
        hikeBtn.setOnClickListener { doCheckIn("hike", null) }
        yogaBtn.setOnClickListener { doCheckIn("yoga") }
        customCancel.setOnClickListener {
            customArmed = false
            customActInput.setText("")
            customActLabel.visibility = View.GONE
            customActInput.visibility = View.GONE
            customHint.visibility = View.GONE
            customLog.visibility = View.GONE
            customCancel.visibility = View.GONE
        }
        customBtn.setOnClickListener {
            if (checkInBusy) return@setOnClickListener
            if (!customArmed) {
                customArmed = true
                customActLabel.visibility = View.VISIBLE
                customActInput.visibility = View.VISIBLE
                customHint.visibility = View.VISIBLE
                customLog.visibility = View.VISIBLE
                customCancel.visibility = View.VISIBLE
            } else {
                val label = customActInput.text.toString().trim()
                if (label.isNotBlank()) doCheckIn("custom", customLabel = label)
            }
        }
        customLog.setOnClickListener {
            val label = customActInput.text.toString().trim()
            if (label.isNotBlank()) doCheckIn("custom", customLabel = label)
        }
    }

    // ---- Weigh In tab ----
    // (007): weight lives on the profile (solo_weigh_ins, one per day) —
    // one weigh-in counts in every group the member is in. Competition
    // groups: one per cadence period. Support groups and finished
    // competitions: weigh in whenever, one per day max. Closed: read-only.

    private fun renderWeighIn(g: Group) {
        val unitPref = act.profile?.unitPref ?: "lbs"
        val today = todayISO()
        val isSupportMode = g.kind == "support" || g.status == "finished"
        val isClosed = g.status == "closed"
        val periodStart = currentPeriodStart(g.startDate, g.cadence)
        val due = if (g.endDate != null) nextWeighInDue(g.startDate, g.endDate!!, g.cadence) else today
        val loadingTv = act.sub("Loading weigh-in…")
        contentCol.addView(loadingTv)
        bg {
            val mineRes = act.api.myWeighInThisPeriod(if (isSupportMode) today else periodStart, if (isSupportMode) null else due)
            val lastRes = act.api.lastWeighIn()
            ui {
                contentCol.removeAllViews()
                val card = act.card()
                card.addView(act.title("Weigh in", 17f))
                if (isClosed) {
                    card.addView(act.sub("This group is closed."))
                    contentCol.addView(card)
                    return@ui
                }
                card.addView(act.sub(
                    if (isSupportMode) "Support mode — weigh in whenever you like, once a day."
                    else "${periodLabel(g.startDate, g.cadence)} · due by ${formatDate(due)}"
                ))
                if (lastRes is Res.Ok && lastRes.v != null) {
                    card.addView(act.sub("Last weight: ${formatWeight(lastRes.v.weightKg, unitPref)} (${formatDate(lastRes.v.weighedOn)})"))
                }
                val err = act.errorBox()
                card.addView(err)
                val submitted = if (mineRes is Res.Ok) mineRes.v else null
                if (submitted != null) {
                    val notice = act.noticeBox()
                    notice.text = "Weighed in: ${formatWeight(submitted.weightKg, unitPref)}." +
                        if (isSupportMode) " You can weigh in again tomorrow." else " You can weigh in again next period."
                    notice.visibility = View.VISIBLE
                    card.addView(notice)
                    card.addView(act.title("Post your proof", 16f))
                    card.addView(act.sub("Post a photo of the scale — or a video of you stepping on it — in the group chat so everyone can see it."))
                    if (g.groupChatLink.isNotBlank()) {
                        card.addView(act.primaryBtn("Open group chat to post proof") { act.openUrl(g.groupChatLink) })
                    } else {
                        card.addView(act.sub("No group chat link set yet — ask the admin to add one in Group Settings."))
                    }
                } else {
                    card.addView(act.label("Your weight ($unitPref)"))
                    val weightInput = act.input(if (lastRes is Res.Ok && lastRes.v != null) formatWeight(lastRes.v.weightKg, unitPref) else if (unitPref == "lbs") "e.g. 210" else "e.g. 95", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
                    card.addView(weightInput)
                    val submit = act.primaryBtn("Submit weigh-in") {}
                    card.addView(submit)
                    submit.setOnClickListener {
                        val v = weightInput.text.toString().toDoubleOrNull()
                        if (v == null || v <= 0) {
                            err.showError("Enter a weight above zero.")
                            return@setOnClickListener
                        }
                        if (!isSupportMode && today < g.startDate) {
                            err.showError("This group starts ${formatDate(g.startDate)}.")
                            return@setOnClickListener
                        }
                        err.hideBox()
                        submit.isEnabled = false
                        bg {
                            when (val r = act.api.submitWeighIn(displayToKg(v, unitPref))) {
                                is Res.Ok -> ui { renderTab() }
                                is Res.Err -> ui {
                                    submit.isEnabled = true
                                    // Unique-violation = already weighed in today
                                    // (e.g. logged from another group or the solo tracker).
                                    if (r.msg.contains("duplicate") || r.msg.contains("23505")) renderTab()
                                    else err.showError(r.msg)
                                }
                            }
                        }
                    }
                }
                contentCol.addView(card)
            }
        }
    }

    // ---- Feed tab ----

    private data class FeedItem(
        val kind: String, val id: String, val at: String, val name: String,
        val weightKg: Double? = null, val activity: String? = null,
        val gymName: String? = null, val customLabel: String? = null,
        val checkInId: String? = null,
        val weekResult: WeekResult? = null
    )

    private fun renderFeed(g: Group) {
        val unitPref = act.profile?.unitPref ?: "lbs"
        val loadingTv = act.sub("Loading feed…")
        contentCol.addView(loadingTv)
        bg {
            // Members first — weigh-ins and check-ins both live on the
            // profile (007), so the feed shows profile activity of this
            // group's members.
            val membersRes = act.api.listMembers(g.id)
            val memberIds = if (membersRes is Res.Ok) membersRes.v.map { it.userId } else emptyList()
            // Feed rule (v1.0.31): an entry only shows if it happened at or
            // after that member joined THIS group — a new group's feed starts
            // fresh, and a late joiner's old history never floods the feed.
            // Joined entries stay: their timestamp IS joined_at. Timestamps
            // are ISO-8601 from PostgREST, so plain string comparison works
            // (the feed already sorts by the same strings).
            val joinedAt = if (membersRes is Res.Ok) membersRes.v.associate { it.userId to it.joinedAt } else emptyMap()
            fun inGroup(userId: String, at: String): Boolean {
                val j = joinedAt[userId] ?: return true
                return at >= j
            }
            val merged = ArrayList<FeedItem>()
            var feedErr: String? = null
            when (val r = act.api.profileWeighInsFeed(memberIds, g.startDate)) {
                is Res.Ok -> for (w in r.v) if (inGroup(w.userId, w.recordedAt)) merged.add(FeedItem("weigh-in", "w-${w.id}", w.recordedAt, w.displayName ?: "Member", weightKg = w.weightKg))
                is Res.Err -> feedErr = r.msg
            }
            when (val r = act.api.checkInsFeed(memberIds)) {
                is Res.Ok -> for (c in r.v) if (inGroup(c.userId, c.checkedInAt)) merged.add(FeedItem("check-in", "c-${c.id}", c.checkedInAt, c.displayName, activity = c.activity, gymName = c.gymName, customLabel = c.customLabel, checkInId = c.id))
                is Res.Err -> if (feedErr == null) feedErr = r.msg
            }
            when (val r = act.api.fastsFor(memberIds)) {
                is Res.Ok -> for (f in r.v) {
                    if (inGroup(f.userId, f.startedAt)) merged.add(FeedItem("fast-start", "fs-${f.id}", f.startedAt, f.displayName))
                    if (f.endedAt != null && inGroup(f.userId, f.endedAt)) merged.add(FeedItem("fast-end", "fe-${f.id}", f.endedAt, f.displayName))
                }
                is Res.Err -> {}
            }
            if (membersRes is Res.Ok) {
                for (m in membersRes.v) merged.add(FeedItem("joined", "j-${m.userId}", m.joinedAt, m.displayName))
            }
            // Weekly result cards (v1.0.25, Competish pattern): computed
            // from profile weigh-ins on render — no new tables. Only weeks
            // with actual weigh-ins (and a computable change) get a card.
            when (val r = act.api.profileWeighInsFeed(memberIds, g.startDate, 500)) {
                is Res.Ok -> for (wr in computeWeekResults(r.v.filter { inGroup(it.userId, it.recordedAt) }, g.startDate, unitPref)) {
                    merged.add(FeedItem("week-result", "wr-${wr.week}", wr.at, "Week ${wr.week} results${if (wr.current) " so far" else ""}", weekResult = wr))
                }
                is Res.Err -> {}
            }
            merged.sortByDescending { it.at }
            val top = merged.take(30)
            val checkInIds = top.filter { it.kind == "check-in" }.mapNotNull { it.checkInId }
            val propsRes = act.api.propsFor(checkInIds)
            val counts = HashMap<String, Int>()
            val mine = HashSet<String>()
            if (propsRes is Res.Ok) {
                for (p in propsRes.v) {
                    counts[p.checkInId] = (counts[p.checkInId] ?: 0) + 1
                    if (p.userId == act.supa.userId) mine.add(p.checkInId)
                }
            }
            ui {
                contentCol.removeAllViews()
                if (feedErr != null) {
                    val e = act.errorBox(); e.showError(feedErr!!); contentCol.addView(e)
                    return@ui
                }
                val card = act.card()
                card.addView(act.title("Activity", 17f))
                if (top.isEmpty()) {
                    card.addView(act.sub("Nothing yet — be the first to check in or weigh in."))
                }
                for (item in top) {
                    val row = act.row()
                    val main = LinearLayout(act)
                    main.orientation = LinearLayout.VERTICAL
                    main.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    val text = when (item.kind) {
                        "weigh-in" -> "⚖️ ${item.name} weighed in — ${formatWeight(item.weightKg ?: 0.0, unitPref)}"
                        // Custom check-ins show the user's own words, exactly as typed.
                        "check-in" -> if (item.activity == "custom" && !item.customLabel.isNullOrBlank()) "${activityEmoji(item.activity ?: "")} ${item.name} ${item.customLabel}" else "${activityEmoji(item.activity ?: "")} ${item.name} ${activityLabel(item.activity ?: "").lowercase()}${if (!item.gymName.isNullOrBlank()) " at ${item.gymName}" else ""}"
                        "fast-start" -> "⏱️ ${item.name} started a fast"
                        "fast-end" -> "⏱️ ${item.name} ended a fast"
                        "joined" -> "👋 ${item.name} joined the group"
                        "week-result" -> null
                        else -> item.name
                    }
                    if (item.kind == "week-result" && item.weekResult != null) {
                        val wr = item.weekResult
                        main.addView(act.body("🏆 ${item.name}", 15f, true))
                        if (wr.biggestLine != null) main.addView(act.body(wr.biggestLine, 14f))
                        for (line in wr.lines) main.addView(act.sub(line, 13f))
                    } else if (text != null) {
                        main.addView(act.body(text, 15f))
                    }
                    main.addView(act.sub(timeAgo(item.at), 13f))
                    row.addView(main)
                    if (item.kind == "check-in" && item.checkInId != null) {
                        val cid = item.checkInId
                        val propBtn = act.secondaryBtn("💪 ${counts[cid] ?: 0}") {}
                        propBtn.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        fun stylePropBtn() {
                            propBtn.text = "💪 ${counts[cid] ?: 0}"
                            val bgd = android.graphics.drawable.GradientDrawable()
                            if (mine.contains(cid)) {
                                bgd.setColor(Theme.accentSoft)
                                bgd.setStroke(act.dp(1), Theme.accent)
                                propBtn.setTypeface(null, android.graphics.Typeface.BOLD)
                            } else {
                                bgd.setColor(Theme.surface)
                                bgd.setStroke(act.dp(1), Theme.accent)
                                propBtn.setTypeface(null, android.graphics.Typeface.NORMAL)
                            }
                            bgd.cornerRadius = act.dp(10).toFloat()
                            propBtn.background = bgd
                        }
                        stylePropBtn()
                        propBtn.setOnClickListener {
                            propBtn.isEnabled = false
                            bg {
                                if (mine.contains(cid)) {
                                    when (act.api.removeProp(cid)) {
                                        is Res.Ok -> { mine.remove(cid); counts[cid] = maxOf(0, (counts[cid] ?: 1) - 1) }
                                        is Res.Err -> {}
                                    }
                                } else {
                                    when (act.api.giveProp(cid)) {
                                        is Res.Ok -> { mine.add(cid); counts[cid] = (counts[cid] ?: 0) + 1 }
                                        is Res.Err -> {}
                                    }
                                }
                                ui { stylePropBtn(); propBtn.isEnabled = true }
                            }
                        }
                        row.addView(propBtn)
                    }
                    card.addView(row)
                    card.addView(act.vspace(8))
                }
                contentCol.addView(card)
            }
        }
    }

    // ---- Measure tab ----

    private fun renderMeasure(g: Group) {
        val fields = listOf(
            "waist_cm" to "Waist (cm)", "chest_cm" to "Chest (cm)", "hips_cm" to "Hips (cm)",
            "arm_cm" to "Arm (cm)", "thigh_cm" to "Thigh (cm)", "neck_cm" to "Neck (cm)"
        )
        val card = act.card()
        card.addView(act.title("Log measurements", 17f))
        card.addView(act.sub("All optional — log only what you measure."))
        val err = act.errorBox()
        val notice = act.noticeBox()
        card.addView(err)
        card.addView(notice)
        val inputs = HashMap<String, android.widget.EditText>()
        for ((key, label) in fields) {
            card.addView(act.label(label))
            val inp = act.input("—", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            inputs[key] = inp
            card.addView(inp)
        }
        val submit = act.primaryBtn("Log measurements") {}
        card.addView(submit)
        contentCol.addView(card)

        val histCard = act.card()
        histCard.addView(act.title("History", 17f))
        val histLoading = act.sub("Loading…")
        histCard.addView(histLoading)
        contentCol.addView(histCard)

        fun loadHistory() {
            bg {
                when (val r = act.api.measurements(g.id)) {
                    is Res.Ok -> ui {
                        histCard.removeView(histLoading)
                        while (histCard.childCount > 1) histCard.removeViewAt(1)
                        if (r.v.isEmpty()) histCard.addView(act.sub("No measurements logged yet."))
                        for (m in r.v) {
                            val row = act.row()
                            val main = LinearLayout(act)
                            main.orientation = LinearLayout.VERTICAL
                            main.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            main.addView(act.body(m.summary(), 15f))
                            main.addView(act.sub(formatDate(m.recordedAt.substring(0, 10)), 13f))
                            row.addView(main)
                            histCard.addView(row)
                        }
                    }
                    is Res.Err -> ui { histLoading.text = r.msg }
                }
            }
        }
        loadHistory()

        submit.setOnClickListener {
            val row = HashMap<String, Double?>()
            var any = false
            for ((key, label) in fields) {
                val raw = inputs[key]?.text.toString().trim()
                val n = raw.toDoubleOrNull()
                if (raw.isNotEmpty() && (n == null || n <= 0)) {
                    err.showError("$label must be a number above zero.")
                    return@setOnClickListener
                }
                if (n != null) {
                    row[key] = Math.round(n * 10) / 10.0
                    any = true
                } else row[key] = null
            }
            if (!any) {
                err.showError("Enter at least one measurement.")
                return@setOnClickListener
            }
            err.hideBox()
            notice.hideBox()
            submit.isEnabled = false
            bg {
                when (val r = act.api.insertMeasurement(g.id, row)) {
                    is Res.Ok -> ui {
                        submit.isEnabled = true
                        for (inp in inputs.values) inp.setText("")
                        notice.showNotice("Measurements logged.")
                        loadHistory()
                    }
                    is Res.Err -> ui { submit.isEnabled = true; err.showError(r.msg) }
                }
            }
        }
    }

    // ---- Pot tab ----

    private fun renderPot(g: Group) {
        val loadingTv = act.sub("Loading pot…")
        contentCol.addView(loadingTv)
        bg {
            val payRes = act.api.potPayments(g.id)
            ui {
                contentCol.removeAllViews()
                if (payRes is Res.Err) {
                    val e = act.errorBox(); e.showError(payRes.msg); contentCol.addView(e)
                    return@ui
                }
                val payments = (payRes as Res.Ok).v.associateBy { it.userId }
                val paidCount = members.count { payments[it.userId]?.status == "paid" }
                val totalCard = act.card()
                totalCard.addView(act.title("Pot", 17f))
                totalCard.addView(act.body(formatMoney(g.buyInCents * paidCount), 24f, true))
                totalCard.addView(act.sub("${formatMoney(g.buyInCents)} buy-in × $paidCount paid · ${members.size - paidCount} unpaid"))
                contentCol.addView(totalCard)

                val whoCard = act.card()
                whoCard.addView(act.title("Who paid", 17f))
                val err = act.errorBox()
                whoCard.addView(err)
                for (m in members) {
                    val paid = payments[m.userId]?.status == "paid"
                    val row = act.row()
                    val main = LinearLayout(act)
                    main.orientation = LinearLayout.VERTICAL
                    main.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    main.addView(act.body(m.displayName + (if (m.userId == act.supa.userId) " (you)" else ""), 15f, true))
                    main.addView(act.sub(if (paid) "Paid" else "Not paid yet", 13f))
                    row.addView(main)
                    row.addView(act.badge(if (paid) "Paid" else "Unpaid", paid))
                    if (isAdmin()) {
                        val markBtn = act.linkBtn(if (paid) "Mark unpaid" else "Mark paid") {}
                        markBtn.setOnClickListener {
                            bg {
                                when (val r = act.api.markPaid(g.id, m.userId, g.buyInCents, !paid)) {
                                    is Res.Ok -> ui { renderTab() }
                                    is Res.Err -> ui { err.showError(r.msg) }
                                }
                            }
                        }
                        row.addView(markBtn)
                    }
                    whoCard.addView(row)
                    whoCard.addView(act.vspace(6))
                }
                contentCol.addView(whoCard)

                val noteCard = act.card()
                noteCard.addView(act.title("Where the money goes", 17f))
                noteCard.addView(act.body(if (g.potAccountNote.isNotBlank()) g.potAccountNote else "No pot account note set${if (isAdmin()) " — add one in Group Settings." else "."}"))
                noteCard.addView(act.sub("Money moves to the admin's account outside the app. The app tracks who paid — it never holds money."))
                contentCol.addView(noteCard)

                if (g.referralLink.isNotBlank()) {
                    val refCard = act.card()
                    refCard.addView(act.title("Wealthsimple referral", 17f))
                    refCard.addView(act.sub("New to Wealthsimple? Sign up with the admin's referral link."))
                    refCard.addView(act.linkBtn("Open Wealthsimple referral link") { act.openUrl(g.referralLink) })
                    contentCol.addView(refCard)
                }
            }
        }
    }

    // ---- Members tab ----

    private fun renderMembers(g: Group) {
        val card = act.card()
        card.addView(act.title("Members (${members.size})", 17f))
        val err = act.errorBox()
        card.addView(err)
        if (members.isEmpty()) card.addView(act.sub("No members yet."))
        for (m in members) {
            val row = act.row()
            row.addView(act.avatarView(m.displayName, m.avatarUrl, 36))
            val main = LinearLayout(act)
            main.orientation = LinearLayout.VERTICAL
            main.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            main.addView(act.body(m.displayName + (if (m.userId == act.supa.userId) " (you)" else ""), 15f, true))
            main.addView(act.sub("Joined ${formatDate(m.joinedAt.substring(0, 10))}", 13f))
            row.addView(main)
            if (m.userId == g.adminId) row.addView(act.badge("Admin", true))
            else if (adminIds.contains(m.userId)) row.addView(act.badge("Co-admin", true))
            // Admins can't remove other admins — demote them in Settings first.
            if (isAdmin() && m.userId != act.supa.userId && !adminIds.contains(m.userId)) {
                val rm = act.linkBtn("Remove") {}
                rm.setOnClickListener {
                    act.confirm("Remove ${m.displayName}?", "Remove ${m.displayName} from ${g.name}? They will lose access to the group at once.") {
                        bg {
                            when (val r = act.api.removeMember(g.id, m.userId)) {
                                is Res.Ok -> ui { load() }
                                is Res.Err -> ui { err.showError(r.msg) }
                            }
                        }
                    }
                }
                row.addView(rm)
            }
            card.addView(row)
            card.addView(act.vspace(6))
        }
        if (isAdmin()) card.addView(act.sub("Share the invite link (in Group Settings) to add members."))
        contentCol.addView(card)
    }

    // ---- Settings tab: admin sections (invite, form, close) ----

    private fun renderAdminSettings(g: Group) {
        val today = todayISO()
        val started = g.startDate <= today
        val isFinished = g.status == "finished"

        // Group picture (013): admin-only, same flow as the profile photo
        // — pick, downscale to 256px JPEG, upload to groups/<id>/avatar.jpg.
        val picCard = act.card()
        picCard.addView(act.title("Group picture", 17f))
        val picErr = act.errorBox()
        val picNotice = act.noticeBox()
        picCard.addView(picErr)
        picCard.addView(picNotice)
        val picRow = act.row()
        picRow.addView(act.avatarView(g.name, g.avatarUrl, 72))
        val picCol = act.column()
        val chooseBtn = act.secondaryBtn("Choose photo") {}
        picCol.addView(chooseBtn)
        if (g.avatarUrl != null) {
            val removeBtn = act.linkBtn("Remove photo") {}
            picCol.addView(removeBtn)
            removeBtn.setOnClickListener {
                removeBtn.isEnabled = false
                bg {
                    act.supa.deleteGroupAvatar(g.id)
                    when (val r = act.api.updateGroup(g.id, org.json.JSONObject().put("avatar_url", org.json.JSONObject.NULL))) {
                        is Res.Ok -> ui { picNotice.showNotice("Group picture removed."); load() }
                        is Res.Err -> ui { removeBtn.isEnabled = true; picErr.showError(r.msg) }
                    }
                }
            }
        }
        picRow.addView(picCol)
        picCard.addView(picRow)
        chooseBtn.setOnClickListener {
            act.pickImage { uri ->
                if (uri == null) return@pickImage
                chooseBtn.isEnabled = false
                chooseBtn.text = "Uploading…"
                bg {
                    val bytes = downscaleAvatar(act, uri)
                    if (bytes == null) {
                        ui { chooseBtn.isEnabled = true; chooseBtn.text = "Choose photo"; picErr.showError("That file is not a photo the browser can read.") }
                        return@bg
                    }
                    when (val up = act.supa.uploadGroupAvatar(g.id, bytes)) {
                        is Res.Ok -> when (val r = act.api.updateGroup(g.id, org.json.JSONObject().put("avatar_url", up.v))) {
                            is Res.Ok -> ui { picNotice.showNotice("Group picture updated."); load() }
                            is Res.Err -> ui { chooseBtn.isEnabled = true; chooseBtn.text = "Choose photo"; picErr.showError(r.msg) }
                        }
                        is Res.Err -> ui { chooseBtn.isEnabled = true; chooseBtn.text = "Choose photo"; picErr.showError("Could not process that photo.") }
                    }
                }
            }
        }
        contentCol.addView(picCard)

        val inviteCard = act.card()
        inviteCard.addView(act.title("Invite link", 17f))
        inviteCard.addView(act.sub("Anyone with this link can join. Regenerating it kills the old link immediately."))
        val invErr = act.errorBox()
        val invNotice = act.noticeBox()
        inviteCard.addView(invErr)
        inviteCard.addView(invNotice)
        var inviteToken = g.inviteToken
        val inviteLink = { "https://weightlossgroupchallenge.com/join/$inviteToken" }
        inviteCard.addView(act.label("Invite link"))
        val linkInput = act.input(inviteLink())
        linkInput.keyListener = null
        linkInput.setTextIsSelectable(true)
        inviteCard.addView(linkInput)
        val copyBtn = act.secondaryBtn("Copy link") {}
        copyBtn.setOnClickListener {
            try {
                val cm = act.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Invite link", inviteLink()))
                copyBtn.text = "Copied ✓"
                copyBtn.postDelayed({ copyBtn.text = "Copy link" }, 2000)
            } catch (e: Exception) {
                invErr.showError("Could not copy — copy the link manually.")
            }
        }
        inviteCard.addView(copyBtn)
        val regenBtn = act.secondaryBtn("Regenerate link") {}
        inviteCard.addView(regenBtn)
        inviteCard.addView(act.sub("Invite code (for manual entry): ${g.inviteCode}"))
        regenBtn.setOnClickListener {
            act.confirm("Regenerate the invite link?", "The old link stops working immediately.") {
                bg {
                    when (val r = act.api.regenerateToken(g.id)) {
                        is Res.Ok -> ui {
                            inviteToken = r.v
                            linkInput.setText(inviteLink())
                            invNotice.showNotice("Invite link regenerated. The old link no longer works.")
                        }
                        is Res.Err -> ui { invErr.showError(r.msg) }
                    }
                }
            }
        }
        contentCol.addView(inviteCard)

        val formCard = act.card()
        formCard.addView(act.title("Group settings", 17f))
        val err = act.errorBox()
        val notice = act.noticeBox()
        formCard.addView(err)
        formCard.addView(notice)
        var cadence = g.cadence
        var metric = g.rankingMetric
        val isSupport = g.kind == "support"
        if (!isSupport) {
            formCard.addView(act.label("Weigh-in cadence"))
            val cadenceIdx = listOf("daily", "weekly", "biweekly", "monthly").indexOf(g.cadence).coerceAtLeast(0)
            val cadRow = act.segmented(listOf("Daily", "Weekly", "Bi-weekly", "Monthly"), cadenceIdx) { i ->
                cadence = listOf("daily", "weekly", "biweekly", "monthly")[i]
            }
            if (started) {
                for (i in 0 until cadRow.childCount) cadRow.getChildAt(i).isEnabled = false
            }
            formCard.addView(cadRow)
            if (started) formCard.addView(act.sub("Locked — the start date has passed."))
        }
        formCard.addView(act.label("Ranking metric"))
        val metricRow = act.segmented(listOf("% lost", "lbs lost"), if (g.rankingMetric == "lbs") 1 else 0) { i ->
            metric = listOf("percent", "lbs")[i]
        }
        if (started) {
            for (i in 0 until metricRow.childCount) metricRow.getChildAt(i).isEnabled = false
        }
        formCard.addView(metricRow)
        if (started) formCard.addView(act.sub("Locked — the start date has passed."))
        formCard.addView(act.label("Start date (YYYY-MM-DD)"))
        val startInput = act.dateInput(g.startDate)
        startInput.isEnabled = !started
        formCard.addView(startInput)
        if (started) formCard.addView(act.sub("Locked — the start date has passed."))
        var endInput: android.widget.EditText? = null
        if (!isSupport) {
            formCard.addView(act.label("End date (can only extend)"))
            endInput = act.dateInput(g.endDate ?: "")
            formCard.addView(endInput)
            formCard.addView(act.sub("Currently ends ${if (g.endDate != null) formatDate(g.endDate!!) else "—"}."))
        }
        var buyInInput: android.widget.EditText? = null
        var buyInLockNote: android.widget.TextView? = null
        if (!isSupport) {
            formCard.addView(act.label("Buy-in (\$)"))
            buyInInput = act.input(String.format("%.2f", g.buyInCents / 100.0), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            formCard.addView(buyInInput)
            buyInLockNote = act.sub("Locked — the first payment has been marked paid.")
            buyInLockNote.visibility = View.GONE
            formCard.addView(buyInLockNote)
            bg {
                when (val pc = act.api.paidCount(g.id)) {
                    is Res.Ok -> if (pc.v > 0) ui {
                        buyInInput?.isEnabled = false
                        buyInLockNote?.visibility = View.VISIBLE
                    }
                    is Res.Err -> {}
                }
            }
        }
        formCard.addView(act.label("Group chat link"))
        val chatInput = act.input(g.groupChatLink)
        formCard.addView(chatInput)
        var potInput: android.widget.EditText? = null
        var referralInput: android.widget.EditText? = null
        if (!isSupport) {
            formCard.addView(act.label("Pot account note"))
            potInput = act.input(g.potAccountNote)
            formCard.addView(potInput)
            formCard.addView(act.label("Wealthsimple referral link"))
            referralInput = act.input(g.referralLink)
            formCard.addView(referralInput)
        }
        val saveBtn = act.primaryBtn("Save settings") {}
        formCard.addView(saveBtn)
        saveBtn.setOnClickListener {
            val end = endInput?.text.toString().trim() ?: ""
            if (!isSupport) {
                if (end.isBlank()) {
                    err.showError("Pick an end date.")
                    return@setOnClickListener
                }
                if (g.endDate != null && end < g.endDate!!) {
                    err.showError("The end date can only be extended, never shortened.")
                    return@setOnClickListener
                }
                if (end < today) {
                    err.showError("The end date can’t be in the past.")
                    return@setOnClickListener
                }
            }
            val buyInCents = maxOf(0, Math.round((buyInInput?.text.toString().toDoubleOrNull() ?: (g.buyInCents / 100.0)) * 100).toInt())
            val fields = org.json.JSONObject()
                .put("cadence", cadence)
                .put("ranking_metric", metric)
                .put("start_date", startInput.text.toString().trim())
                .put("buy_in_cents", buyInCents)
                .put("group_chat_link", chatInput.text.toString().trim())
                .put("pot_account_note", potInput?.text.toString()?.trim() ?: g.potAccountNote)
                .put("referral_link", referralInput?.text.toString()?.trim() ?: g.referralLink)
            if (!isSupport) fields.put("end_date", end)
            err.hideBox()
            notice.hideBox()
            saveBtn.isEnabled = false
            bg {
                when (val r = act.api.updateGroup(g.id, fields)) {
                    is Res.Ok -> ui { saveBtn.isEnabled = true; notice.showNotice("Settings saved."); load() }
                    is Res.Err -> ui { saveBtn.isEnabled = true; err.showError(r.msg) }
                }
            }
        }
        contentCol.addView(formCard)

        val closeCard = act.card()
        val closeErr = act.errorBox()
        closeCard.addView(closeErr)
        val isClosed = g.status == "closed"
        if (isClosed) {
            closeCard.addView(act.title("Group closed", 17f))
            val closedNote = act.sub("This group is closed. Members keep their profiles and history, but nothing new can be added.")
            closeCard.addView(closedNote)
            bg {
                when (val r = act.api.leaderboard(g.id)) {
                    is Res.Ok -> ui {
                        val w = r.v.find { it.userId == g.winnerId }
                        if (w != null) closedNote.text = "This group is closed — winner: ${w.displayName}. Members keep their profiles and history, but nothing new can be added."
                    }
                    is Res.Err -> {}
                }
            }
        } else if (isSupport) {
            closeCard.addView(act.title("Close group for good", 17f))
            closeCard.addView(act.sub("Support groups have no winner and no end date. Closing is final: members keep their profiles and history, but nothing new can be added."))
            val closeBtn = act.primaryBtn("Close group for good") {}
            closeCard.addView(closeBtn)
            closeBtn.setOnClickListener {
                act.confirm("Close ${g.name} for good?", "Members keep their profiles and history, but nothing new can be added.") {
                    bg {
                        when (val r = act.api.updateGroup(g.id, org.json.JSONObject().put("status", "closed"))) {
                            is Res.Ok -> ui { pendingNotice = "Group closed for good."; load() }
                            is Res.Err -> ui { closeErr.showError(r.msg) }
                        }
                    }
                }
            }
        } else if (isFinished) {
            closeCard.addView(act.title("Start a new competition", 17f))
            val newNote = act.sub("The group is open as a support group. Start another competition in the same group: same members, leaderboard restarts, everyone's starting weight becomes their first weigh-in of the new competition, and the pot resets to unpaid.")
            closeCard.addView(newNote)
            bg {
                when (val r = act.api.leaderboard(g.id)) {
                    is Res.Ok -> ui {
                        val w = r.v.find { it.userId == g.winnerId }
                        if (w != null) newNote.text = "Competition finished — winner: ${w.displayName}. The group is open as a support group. Start another competition in the same group: same members, leaderboard restarts, everyone's starting weight becomes their first weigh-in of the new competition, and the pot resets to unpaid."
                    }
                    is Res.Err -> {}
                }
            }
            closeCard.addView(act.label("Start date (YYYY-MM-DD)"))
            val newStartInput = act.dateInput(nextJan2())
            closeCard.addView(newStartInput)
            closeCard.addView(act.label("Duration (days)"))
            val newDurInput = act.input("", InputType.TYPE_CLASS_NUMBER)
            newDurInput.setText("90")
            closeCard.addView(newDurInput)
            val newEndNote = act.sub("")
            closeCard.addView(newEndNote)
            fun refreshNewEnd() {
                val s = newStartInput.text.toString().trim()
                val d = newDurInput.text.toString().toIntOrNull() ?: 0
                newEndNote.text = if (s.length == 10 && d >= 1) "Ends ${formatDate(addDays(s, d.toLong()))}" else ""
            }
            val newEndWatcher = object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { refreshNewEnd() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            }
            newStartInput.addTextChangedListener(newEndWatcher)
            newDurInput.addTextChangedListener(newEndWatcher)
            refreshNewEnd()
            var newCadence = "weekly"
            var newMetric = "percent"
            closeCard.addView(act.label("Weigh-in cadence"))
            closeCard.addView(act.segmented(listOf("Daily", "Weekly", "Bi-weekly", "Monthly"), 1) { i ->
                newCadence = listOf("daily", "weekly", "biweekly", "monthly")[i]
            })
            closeCard.addView(act.label("Ranking metric"))
            closeCard.addView(act.segmented(listOf("% lost", "lbs lost"), 0) { i ->
                newMetric = listOf("percent", "lbs")[i]
            })
            closeCard.addView(act.label("Buy-in (\$)"))
            val newBuyInInput = act.input("0", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            closeCard.addView(newBuyInInput)
            val startBtn = act.primaryBtn("Start new competition") {}
            closeCard.addView(startBtn)
            startBtn.setOnClickListener {
                val start = newStartInput.text.toString().trim()
                val dur = newDurInput.text.toString().toIntOrNull() ?: 0
                if (start.length != 10 || dur < 1 || dur > 365) {
                    closeErr.showError(if (dur > 365) "Duration can be at most 365 days." else "Pick a start date (YYYY-MM-DD) and a duration of at least 1 day.")
                    return@setOnClickListener
                }
                val end = try { addDays(start, dur.toLong()) } catch (e: Exception) {
                    closeErr.showError("Start date must be YYYY-MM-DD.")
                    return@setOnClickListener
                }
                if (end <= start) {
                    closeErr.showError("Pick a start date and a duration of at least 1 day.")
                    return@setOnClickListener
                }
                val newBuyInCents = maxOf(0, Math.round((newBuyInInput.text.toString().toDoubleOrNull() ?: 0.0) * 100).toInt())
                act.confirm("Start a new competition?", "Start a new competition from ${formatDate(start)} to ${formatDate(end)}? The leaderboard restarts — everyone's starting weight becomes their first weigh-in of the new competition. The pot resets to unpaid.") {
                    startBtn.isEnabled = false
                    bg {
                        val fields = org.json.JSONObject()
                            .put("status", "active")
                            .put("winner_id", org.json.JSONObject.NULL)
                            .put("start_date", start)
                            .put("end_date", end)
                            .put("cadence", newCadence)
                            .put("ranking_metric", newMetric)
                            .put("buy_in_cents", newBuyInCents)
                        when (val r = act.api.updateGroup(g.id, fields)) {
                            is Res.Err -> ui { startBtn.isEnabled = true; closeErr.showError(r.msg) }
                            is Res.Ok -> when (val pr = act.api.resetPot(g.id)) {
                                is Res.Err -> ui { startBtn.isEnabled = true; closeErr.showError(pr.msg) }
                                is Res.Ok -> ui { pendingNotice = "New competition started."; load() }
                            }
                        }
                    }
                }
            }
        } else {
            closeCard.addView(act.title("Close competition & declare winner", 17f))
            val candLoading = act.sub("Loading leaderboard…")
            closeCard.addView(candLoading)
            bg {
                when (val r = act.api.leaderboard(g.id)) {
                    is Res.Ok -> {
                        val cands = r.v.filter { it.percentLost != null || it.lostKg != null }
                            .sortedByDescending { if (g.rankingMetric == "percent") it.percentLost else it.lostKg }
                        ui {
                            closeCard.removeView(candLoading)
                            if (cands.isEmpty()) {
                                closeCard.addView(act.sub("No one has weighed in yet, so there’s no winner to declare."))
                                return@ui
                            }
                            closeCard.addView(act.sub("Top of the leaderboard is pre-selected. The pot payout happens outside the app."))
                            var winnerId = g.winnerId ?: cands[0].userId
                            val spinner = android.widget.Spinner(act)
                            val adapter = android.widget.ArrayAdapter<String>(act, android.R.layout.simple_spinner_item, cands.map { it.displayName })
                            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                            spinner.adapter = adapter
                            spinner.setSelection(cands.indexOfFirst { it.userId == winnerId }.coerceAtLeast(0))
                            spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) { winnerId = cands[pos].userId }
                                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
                            }
                            closeCard.addView(spinner)
                            fun doClose(keepOpen: Boolean) {
                                val winner = cands.find { it.userId == winnerId }
                                act.confirm(
                                    if (keepOpen) "Close ${g.name}?" else "Close ${g.name} for good?",
                                    if (keepOpen) "Close ${g.name} and declare ${winner?.displayName ?: "this member"} the winner? The competition ends, but the group stays open — members can keep weighing in and checking in."
                                    else "Close ${g.name} for good and declare ${winner?.displayName ?: "this member"} the winner? Members keep their profiles and history, but nothing new can be added."
                                ) {
                                    val fields = org.json.JSONObject()
                                        .put("status", if (keepOpen) "finished" else "closed")
                                        .put("winner_id", winnerId)
                                    bg {
                                        when (val r2 = act.api.updateGroup(g.id, fields)) {
                                            is Res.Ok -> ui {
                                                pendingNotice = if (keepOpen) "Competition closed — winner declared. The group stays open as a support group." else "Group closed for good — winner declared."
                                                load()
                                            }
                                            is Res.Err -> ui { closeErr.showError(r2.msg) }
                                        }
                                    }
                                }
                            }
                            // Buttons are full-width, so stack them vertically.
                            closeCard.addView(act.primaryBtn("Close & keep group open") { doClose(true) })
                            closeCard.addView(act.secondaryBtn("Close group for good") { doClose(false) })
                            closeCard.addView(act.sub("Keep group open: the competition ends and the group carries on as a support group — weigh in whenever, check in, keep the weight off. Close for good: nothing new can be added."))
                        }
                    }
                    is Res.Err -> ui { candLoading.text = r.msg }
                }
            }
        }
        // Co-admins (015): any admin can promote a member or demote a
        // co-admin. The primary admin can never be demoted (pass admin
        // on first) and the last admin can never be demoted — the
        // server enforces both.
        val coCard = act.card()
        coCard.addView(act.title("Co-admins", 17f))
        coCard.addView(act.sub("Co-admins can do everything the admin can: settings, invite link, group picture, pot, closing the group, removing members. At least one admin must always remain."))
        val coErr = act.errorBox()
        val coNotice = act.noticeBox()
        coCard.addView(coErr)
        coCard.addView(coNotice)
        for (m in members) {
            val isPrimary = m.userId == g.adminId
            val isCo = !isPrimary && adminIds.contains(m.userId)
            val row = act.row()
            val main = LinearLayout(act)
            main.orientation = LinearLayout.VERTICAL
            main.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            main.addView(act.body(m.displayName + (if (m.userId == act.supa.userId) " (you)" else ""), 15f, true))
            main.addView(act.sub(if (isPrimary) "Admin" else if (isCo) "Co-admin" else "Member", 13f))
            row.addView(main)
            if (!isPrimary) {
                val btn = act.linkBtn(if (isCo) "Remove as co-admin" else "Make co-admin") {}
                btn.setOnClickListener {
                    fun doIt() {
                        btn.isEnabled = false
                        bg {
                            val r = if (isCo) act.api.demoteAdmin(g.id, m.userId) else act.api.promoteAdmin(g.id, m.userId)
                            when (r) {
                                is Res.Ok -> ui { coNotice.showNotice(if (isCo) "${m.displayName} is no longer a co-admin." else "${m.displayName} is now a co-admin."); load() }
                                is Res.Err -> ui { btn.isEnabled = true; coErr.showError(r.msg) }
                            }
                        }
                    }
                    if (isCo) act.confirm("Remove ${m.displayName} as a co-admin?", "They stay a member.") { doIt() } else doIt()
                }
                row.addView(btn)
            }
            coCard.addView(row)
            coCard.addView(act.vspace(6))
        }
        contentCol.addView(coCard)
        contentCol.addView(closeCard)
    }

    // ---- Settings tab (admin-only, 015): leave group + pass admin. ----
    // Admin-only cards live in renderAdminSettings above.

    private fun renderSettings(g: Group) {
        val admin = isAdmin()
        val primary = isPrimaryAdmin()
        if (admin) renderAdminSettings(g)

        val leaveCard = act.card()
        leaveCard.addView(act.title("Leave group", 17f))
        val leaveErr = act.errorBox()
        leaveCard.addView(leaveErr)
        val loadingTv = act.sub("Loading members…")
        leaveCard.addView(loadingTv)
        contentCol.addView(leaveCard)

        // Pass-admin card (primary admin only — only the primary can
        // pass the primary role on — when there is someone to pass to).
        val passCard = act.card()
        val passErr = act.errorBox()
        val passNotice = act.noticeBox()

        bg {
            when (val r = act.api.listMembers(g.id)) {
                is Res.Err -> ui {
                    leaveCard.removeView(loadingTv)
                    leaveErr.showError(r.msg)
                }
                is Res.Ok -> {
                    val me = act.supa.userId
                    val others = r.v.filter { it.userId != me }
                    // Longest-standing member first (listMembers is
                    // joined_at order) — the second person who joined.
                    ui {
                        leaveCard.removeView(loadingTv)
                        if (primary && others.isNotEmpty()) {
                            passCard.addView(act.title("Pass admin to…", 17f))
                            passCard.addView(act.sub("Hand the group to another member. You stay a member — they run the group from then on."))
                            passCard.addView(passErr)
                            passCard.addView(passNotice)
                            var passTo = others[0].userId
                            val passSpinner = android.widget.Spinner(act)
                            val passAdapter = android.widget.ArrayAdapter<String>(act, android.R.layout.simple_spinner_item, others.map { it.displayName })
                            passAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                            passSpinner.adapter = passAdapter
                            passSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) { passTo = others[pos].userId }
                                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
                            }
                            passCard.addView(passSpinner)
                            val passBtn = act.secondaryBtn("Pass admin") {}
                            passCard.addView(passBtn)
                            passBtn.setOnClickListener {
                                val next = others.find { it.userId == passTo } ?: others[0]
                                act.confirm("Pass admin to ${next.displayName}?", "You’ll stay a member, but ${next.displayName} will run the group.") {
                                    passBtn.isEnabled = false
                                    bg {
                                        when (val tr = act.api.transferAdmin(g.id, next.userId)) {
                                            is Res.Ok -> ui { passBtn.isEnabled = true; passNotice.showNotice("Admin passed to ${next.displayName}."); load() }
                                            is Res.Err -> ui { passBtn.isEnabled = true; passErr.showError(tr.msg) }
                                        }
                                    }
                                }
                            }
                            // Pass-admin goes above Leave.
                            contentCol.addView(passCard, contentCol.indexOfChild(leaveCard))
                        }
                        if (primary) {
                            leaveCard.addView(act.sub(
                                if (others.isNotEmpty()) "Leaving passes admin on first — the longest-standing member is pre-selected, but you can pick anyone."
                                else "You’re the only member — leaving closes the group for good."
                            ))
                        } else {
                            leaveCard.addView(act.sub("You’ll stop appearing in this group. Your profile, weigh-ins and check-ins stay on your profile."))
                        }
                        var leaveTo = if (others.isNotEmpty()) others[0].userId else ""
                        if (primary && others.isNotEmpty()) {
                            val leaveSpinner = android.widget.Spinner(act)
                            val leaveAdapter = android.widget.ArrayAdapter<String>(act, android.R.layout.simple_spinner_item, others.map { it.displayName })
                            leaveAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                            leaveSpinner.adapter = leaveAdapter
                            leaveSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) { leaveTo = others[pos].userId }
                                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
                            }
                            leaveCard.addView(leaveSpinner)
                        }
                        val leaveBtn = act.secondaryBtn("Leave group") {}
                        leaveCard.addView(leaveBtn)
                        leaveBtn.setOnClickListener {
                            fun doLeave() {
                                leaveBtn.isEnabled = false
                                bg {
                                    when (val r2 = act.api.leaveGroup(g.id)) {
                                        is Res.Ok -> ui { act.pop() }
                                        is Res.Err -> ui { leaveBtn.isEnabled = true; leaveErr.showError(r2.msg) }
                                    }
                                }
                            }
                            // Co-admin leaving: other admins remain, so
                            // no transfer is needed. The last admin can
                            // never get here — the primary must pass
                            // admin on first (branch below).
                            if (!primary) {
                                act.confirm("Leave ${g.name}?", "You’ll stop appearing in this group. Your profile, weigh-ins and check-ins stay on your profile.") { doLeave() }
                            } else if (others.isNotEmpty()) {
                                val next = others.find { it.userId == leaveTo } ?: others[0]
                                act.confirm("Leave ${g.name}?", "Leave ${g.name} and pass admin to ${next.displayName}? You’ll stop appearing in this group. Your profile, weigh-ins and check-ins stay on your profile.") {
                                    leaveBtn.isEnabled = false
                                    bg {
                                        when (val tr = act.api.transferAdmin(g.id, next.userId)) {
                                            is Res.Err -> ui { leaveBtn.isEnabled = true; leaveErr.showError(tr.msg) }
                                            is Res.Ok -> doLeave()
                                        }
                                    }
                                }
                            } else {
                                act.confirm("Leave ${g.name}?", "You’re the only member. Leaving closes ${g.name} for good — members keep their profiles and history, but nothing new can be added.") {
                                    leaveBtn.isEnabled = false
                                    bg {
                                        when (val cr = act.api.updateGroup(g.id, org.json.JSONObject().put("status", "closed"))) {
                                            is Res.Err -> ui { leaveBtn.isEnabled = true; leaveErr.showError(cr.msg) }
                                            is Res.Ok -> doLeave()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
