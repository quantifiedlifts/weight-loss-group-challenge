package com.weightlossgroupchallenge.app

import android.content.Intent
import android.view.View
import android.widget.LinearLayout

/**
 * Demo group — the app's screens with example data, so people can click
 * around and see what the app offers before creating an account. These
 * are NOT real people and NOT live groups (Supabase has 0 groups).
 * Nothing here reads or writes Supabase; props are local state only.
 */
class DemoGroupScreen(private val act: MainActivity) : Screen {
    private var root: View? = null
    private var tab = 0 // 0 Home, 1 Weigh In, 2 Feed, 3 Pot, 4 Members
    private val propped = mutableSetOf<String>()

    private data class Member(
        val rank: Int,
        val name: String,
        val thisWeek: String,
        val overall: String,
        val back: String,
        val note: String,
    )

    private val members = listOf(
        Member(1, "Alex R.", "−0.71%", "−7.55%", "—", "Leader"),
        Member(2, "Sam K.", "−0.95%", "−6.86%", "1.7 lbs back", "Buddy target"),
        Member(3, "You", "—", "−5.90%", "0.96% back", "Most consistent this week"),
    )

    private fun csv(): String {
        val sb = StringBuilder("Rank,Member,This week,Overall,Lbs back\n")
        for (m in members) sb.append("${m.rank},${m.name},${m.thisWeek},${m.overall},${m.back}\n")
        return sb.toString()
    }

    override fun view(): View {
        if (root != null) return root!!
        val col = act.column()

        val back = act.linkBtn("← Back") { act.pop() }
        col.addView(back)

        val card = act.card()
        card.addView(act.noticeBox().also { it.showNotice("Demo group — example data, not real people. Nothing here is saved.") })
        card.addView(act.title("Your Group"))
        card.addView(act.sub("Week 6 of 13 · Next weigh-in in 2d 14h · Ranked by % lost"))
        col.addView(card)

        val content = act.column()
        val tabs = act.segmented(listOf("Home", "Weigh In", "Feed", "Pot", "Members"), tab) { i ->
            tab = i
            renderTab(content)
        }
        col.addView(tabs)
        col.addView(content)
        renderTab(content)

        val cta = act.card()
        cta.addView(act.title("Like what you see?", 18f))
        cta.addView(act.sub("Create an account and start your own group — free."))
        cta.addView(act.primaryBtn("Create account") { act.push(AuthScreen(act, "signup")) })
        col.addView(cta)

        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    private fun renderTab(content: LinearLayout) {
        content.removeAllViews()
        when (tab) {
            0 -> renderHome(content)
            1 -> renderWeigh(content)
            2 -> renderFeed(content)
            3 -> renderPot(content)
            else -> renderMembers(content)
        }
    }

    private fun renderHome(content: LinearLayout) {
        val card = act.card()
        card.addView(act.title("Leaderboard", 18f))
        for (m in members) {
            val row = act.row()
            val rankTv = act.body("${m.rank}", 16f, true)
            rankTv.gravity = android.view.Gravity.CENTER
            rankTv.setTextColor(Theme.accentText)
            rankTv.background = roundedBg(Theme.accentSoft, act.dp(18))
            rankTv.layoutParams = LinearLayout.LayoutParams(act.dp(36), act.dp(36))
            row.addView(rankTv)
            row.addView(act.avatarView(m.name, null, 40))
            val main = act.column()
            val nameRow = act.row()
            val nameTv = act.body(m.name, bold = true)
            nameTv.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            nameRow.addView(nameTv)
            nameRow.addView(act.badge(m.note, accent = m.note == "Leader"))
            main.addView(nameRow)
            val sub = "${m.thisWeek} this week · ${m.overall} overall" + if (m.back != "—") " · ${m.back}" else ""
            main.addView(act.sub(sub))
            row.addView(main)
            card.addView(row)
        }
        card.addView(act.secondaryBtn("Share CSV") {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "weight-loss-group-challenge-leaderboard.csv")
                putExtra(Intent.EXTRA_TEXT, csv())
            }
            act.startActivity(Intent.createChooser(send, "Share leaderboard CSV"))
        })
        card.addView(act.sub("Any member can flip the board to % only. Weekly podium, You vs leader, and check-ins never affect rank."))
        content.addView(card)
    }

    private fun renderWeigh(content: LinearLayout) {
        val card = act.card()
        card.addView(act.title("Weigh In", 18f))
        card.addView(act.noticeBox().also {
            it.showNotice("Next weigh-in in 2d 14h — Week 6 of 13.")
            it.setBackgroundColor(Theme.bannerBg)
            it.setTextColor(Theme.bannerText)
        })
        card.addView(act.label("Today's weight"))
        val input = act.input("e.g. 235.0", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL)
        input.isEnabled = false
        card.addView(input)
        card.addView(act.sub("One weigh-in per period. After you weigh in, post your scale photo in the group chat as proof."))
        val btn = act.primaryBtn("Log weigh-in") {}
        btn.isEnabled = false
        card.addView(btn)
        card.addView(act.sub("This is a demo — create an account to log your own weigh-ins."))
        content.addView(card)
    }

    private fun renderFeed(content: LinearLayout) {
        val card = act.card()
        card.addView(act.title("Feed", 18f))
        val rows = listOf(
            Triple("f1", "Alex R. weighed in — down 0.71% this week", "Week 6"),
            Triple("f2", "Sam K. weighed in — down 0.95% this week", "Week 6"),
            Triple("f3", "You earned Most consistent this week", "Week 6"),
            Triple("f4", "Alex R. checked in at the gym", "Today"),
        )
        for ((id, text, sub) in rows) {
            val row = act.row()
            val main = act.column()
            main.addView(act.body(text))
            main.addView(act.sub(sub))
            row.addView(main)
            val prop = act.secondaryBtn(if (propped.contains(id)) "💪 1" else "💪") {
                if (propped.contains(id)) propped.remove(id) else propped.add(id)
                renderTab(content)
            }
            row.addView(prop)
            card.addView(row)
        }
        card.addView(act.sub("Check-ins and props never affect the ranking."))
        content.addView(card)
    }

    private fun renderPot(content: LinearLayout) {
        val card = act.card()
        card.addView(act.title("Pot", 18f))
        card.addView(act.body("The admin sets the buy-in and holds the money separately. The app tracks who paid and how much is in. It never holds money, and the winner takes it all."))
        card.addView(act.sub("• Equal buy-in for every member."))
        card.addView(act.sub("• Winner takes the pot. Zero cut."))
        card.addView(act.sub("• Admin marks who paid."))
        card.addView(act.sub("This is a demo — the pot here has no real money in it."))
        content.addView(card)
    }

    private fun renderMembers(content: LinearLayout) {
        val card = act.card()
        card.addView(act.title("Members", 18f))
        val rows = listOf(
            Triple("Alex R.", "Admin", "Leader"),
            Triple("Sam K.", "Member", "Buddy target"),
            Triple("You", "Member", "Most consistent"),
        )
        for ((name, role, note) in rows) {
            val row = act.row()
            row.addView(act.avatarView(name, null, 36))
            val main = act.column()
            main.addView(act.body(name, bold = true))
            main.addView(act.sub(role))
            row.addView(main)
            row.addView(act.badge(note, accent = note == "Leader"))
            card.addView(row)
        }
        card.addView(act.sub("Example members — not real people."))
        content.addView(card)
    }

    override fun onShow() {}

    override fun refreshDisplay() {
        root = null
    }
}
