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
    private lateinit var listCol: LinearLayout
    private lateinit var err: TextView
    private lateinit var loading: TextView
    private lateinit var soloSummaryView: TextView

    override fun view(): View {
        if (root != null) return root!!
        val col = act.column()

        // Solo tracking — no group needed.
        val soloCard = act.card()
        soloCard.addView(act.title("Track solo — no group needed", 18f))
        soloCard.addView(act.sub("Log your weight weekly and your measurements when you want. Same % math as the groups, just you vs you. Your weigh-ins here also count in every group you're in."))
        val soloSummary = act.sub("")
        soloCard.addView(soloSummary)
        soloCard.addView(act.secondaryBtn("Open solo tracker") { act.push(SoloScreen(act)) })
        col.addView(soloCard)
        soloSummaryView = soloSummary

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
                when (val r = act.api.joinByCode(code)) {
                    is Res.Ok -> ui {
                        joinBtn.isEnabled = true
                        codeInput.setText("")
                        joinNotice.showNotice("Joined. The group is in your list below.")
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

        col.addView(act.title("My groups", 18f))
        loading = act.sub("Loading your groups…")
        col.addView(loading)
        err = act.errorBox()
        col.addView(err)
        listCol = LinearLayout(act)
        listCol.orientation = LinearLayout.VERTICAL
        col.addView(listCol)

        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    override fun onShow() {
        load()
        loadSoloSummary()
    }

    private fun loadSoloSummary() {
        if (!::soloSummaryView.isInitialized) return
        bg {
            val wRes = act.api.soloWeighIns()
            val mRes = act.api.soloMeasurements()
            ui {
                if (wRes !is Res.Ok || mRes !is Res.Ok) return@ui
                val w = (wRes as Res.Ok).v
                val m = (mRes as Res.Ok).v
                val unitPref = act.profile?.unitPref ?: "lbs"
                val parts = ArrayList<String>()
                if (w.isNotEmpty()) {
                    val first = w.last()
                    val latest = w.first()
                    val pct = (first.weightKg - latest.weightKg) / first.weightKg * 100
                    parts.add("${formatWeight(latest.weightKg, unitPref)} · ${if (pct >= 0) "−" else "+"}${String.format("%.2f", Math.abs(pct))}% from start")
                }
                if (m.isNotEmpty()) {
                    val first = m.last()
                    val latest = m.first()
                    val total = latest.totalCm()
                    val downIn = soloInchesDown(first, latest)
                    parts.add(if (unitPref == "kg") "Total ${String.format("%.1f", total)} cm · down ${String.format("%.1f", downIn * 2.54)} cm" else "Total ${String.format("%.1f", total / 2.54)} in · down ${String.format("%.1f", downIn)} in")
                }
                soloSummaryView.text = parts.joinToString(" · ")
                soloSummaryView.visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE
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
                if (groups.isEmpty()) {
                    val empty = act.card()
                    empty.addView(act.body("You are not in any group yet."))
                    empty.addView(act.sub("Create one above, or join with an invite code."))
                    listCol.addView(empty)
                    return@ui
                }
                for (g in groups) {
                    val card = act.card()
                    card.addView(act.title(g.name, 17f))
                    card.addView(act.sub(
                        if (g.kind == "support") "Started ${formatDate(g.startDate)} · No end date"
                        else "${formatDate(g.startDate)} – ${if (g.endDate != null) formatDate(g.endDate!!) else "no end date"}"
                    ))
                    val badges = act.row()
                    badges.addView(act.badge(g.status))
                    badges.addView(act.badge(if (g.kind == "support") "Support group" else "Competition"))
                    if (g.kind != "support") badges.addView(act.badge(cadenceLabel(g.cadence)))
                    badges.addView(act.badge(rankingLabel(g.rankingMetric)))
                    if (g.kind == "competition" && g.buyInCents > 0) badges.addView(act.badge("$${g.buyInCents / 100} buy-in"))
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
                        g.status == "closed" -> " · Closed"
                        g.kind == "support" || g.status == "finished" -> " · Support mode — weigh in whenever"
                        else -> " · Next weigh-in due ${formatDate(nextWeighInDue(g.startDate, g.endDate ?: g.startDate, g.cadence))}"
                    }
                    card.addView(act.sub("$rankText$dueText"))
                    card.setOnClickListener { act.push(GroupDetailScreen(act, g.id)) }
                    listCol.addView(card)
                }
            }
        }
    }
}
