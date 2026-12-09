package com.weightlossgroupchallenge.app

import android.text.InputType
import android.view.View
import android.widget.Button

/** Create Group — admin-configurable settings per plan §3.
 * Two kinds: competition (dates, pot, winner) or support group (no end
 * date, no pot, no winner — just stay accountable together).
 * Defaults: competition — next Jan 1, 90 days, weekly, % lost.
 * Support — starts today. */
class CreateGroupScreen(private val act: MainActivity) : Screen {
    private var root: View? = null

    override fun view(): View {
        if (root != null) return root!!
        val col = act.column()
        val card = act.card()
        col.addView(card)
        card.addView(act.title("Create a group", 18f))
        val err = act.errorBox()
        card.addView(err)

        card.addView(act.label("Group name"))
        val nameInput = act.input("e.g. New Year Shred 2027")
        card.addView(nameInput)

        var kind = "competition"
        card.addView(act.label("What kind of group?"))
        val kindNote = act.sub("A competition has an end date, a pot, and a winner.")

        // Competition-only fields, hidden for support groups.
        val compA = act.column()
        compA.addView(act.label("Duration (days)"))
        val durationInput = act.input("90", InputType.TYPE_CLASS_NUMBER)
        compA.addView(durationInput)
        val endNote = act.sub("")
        compA.addView(endNote)
        var cadence = "weekly"
        compA.addView(act.label("Weigh-in cadence"))
        compA.addView(act.segmented(listOf("Daily", "Weekly", "Bi-weekly", "Monthly"), 1) { i ->
            cadence = listOf("daily", "weekly", "biweekly", "monthly")[i]
        })

        val compB = act.column()
        compB.addView(act.label("Buy-in (\$)"))
        val buyInInput = act.input("0", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        compB.addView(buyInInput)
        compB.addView(act.label("Pot account note (optional)"))
        val potInput = act.input("Where to send the buy-in, e.g. Wealthsimple account details")
        compB.addView(potInput)
        compB.addView(act.label("Wealthsimple referral link (optional)"))
        val referralInput = act.input("https://…")
        compB.addView(referralInput)

        card.addView(act.label("Start date (YYYY-MM-DD)"))
        val startInput = act.input(nextJan1(), InputType.TYPE_CLASS_DATETIME)
        card.addView(startInput)
        card.addView(compA)

        fun refreshEnd() {
            val s = startInput.text.toString().trim()
            val d = durationInput.text.toString().toIntOrNull() ?: 0
            endNote.text = if (s.length == 10 && d >= 1) "Ends ${formatDate(addDays(s, d.toLong()))}" else ""
        }
        startInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { refreshEnd() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        durationInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { refreshEnd() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        refreshEnd()

        var metric = "percent"
        card.addView(act.label("Ranking metric"))
        card.addView(act.segmented(listOf("% lost", "lbs lost"), 0) { i ->
            metric = listOf("percent", "lbs")[i]
        })
        card.addView(compB)

        card.addView(act.label("Group chat link (optional)"))
        val chatInput = act.input("WhatsApp / Messenger group URL — where proof photos go")
        card.addView(chatInput)

        // Kind picker sits right after the name field, so insert it at
        // the top of the card's children, after the title/error/name.
        // The segmented row + note are built here and moved into place.
        val kindRow = act.segmented(listOf("Competition", "Support group"), 0) { i ->
            kind = listOf("competition", "support")[i]
            val support = kind == "support"
            kindNote.text = if (support) {
                "A support group has no end date, no pot, and no winner — just friends keeping each other accountable. Weigh in whenever you like."
            } else {
                "A competition has an end date, a pot, and a winner."
            }
            startInput.setText(if (support) todayISO() else nextJan1())
            compA.visibility = if (support) View.GONE else View.VISIBLE
            compB.visibility = if (support) View.GONE else View.VISIBLE
        }
        // Card children: 0 title, 1 err, 2 "Group name" label, 3 name input,
        // 4 "What kind of group?" label. Insert row + note after the label.
        card.addView(kindRow, 5)
        card.addView(kindNote, 6)

        val summary = act.sub("")
        card.addView(summary)

        val createBtn = act.primaryBtn("Create group") {}
        val cancelBtn = act.secondaryBtn("Cancel") { act.pop() }
        card.addView(createBtn)
        card.addView(cancelBtn)

        createBtn.setOnClickListener {
            val name = nameInput.text.toString().trim()
            val start = startInput.text.toString().trim()
            val dur = durationInput.text.toString().toIntOrNull() ?: 0
            if (name.isBlank()) {
                err.showError("Give the group a name.")
                return@setOnClickListener
            }
            val support = kind == "support"
            if (!support && (start.length != 10 || dur < 1)) {
                err.showError("Pick a start date (YYYY-MM-DD) and a duration of at least 1 day.")
                return@setOnClickListener
            }
            if (support && start.length != 10) {
                err.showError("Pick a start date (YYYY-MM-DD).")
                return@setOnClickListener
            }
            val end: String? = if (support) null else try {
                addDays(start, dur.toLong())
            } catch (e: Exception) {
                err.showError("Start date must be YYYY-MM-DD.")
                return@setOnClickListener
            }
            val buyInCents = if (support) 0 else maxOf(0, Math.round((buyInInput.text.toString().toDoubleOrNull() ?: 0.0) * 100).toInt())
            err.hideBox()
            createBtn.isEnabled = false
            bg {
                when (val r = act.api.createGroup(
                    name, kind, start, end, if (support) "weekly" else cadence, metric, buyInCents,
                    chatInput.text.toString().trim(), potInput.text.toString().trim(), referralInput.text.toString().trim()
                )) {
                    is Res.Ok -> ui { act.pop(); act.push(GroupDetailScreen(act, r.v.id)) }
                    is Res.Err -> ui { createBtn.isEnabled = true; err.showError(r.msg) }
                }
            }
        }

        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    override fun onShow() {}
}
