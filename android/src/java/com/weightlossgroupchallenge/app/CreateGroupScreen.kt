package com.weightlossgroupchallenge.app

import android.text.InputType
import android.view.View
import android.widget.Button

/** Create Group — admin-configurable settings per plan §3. Defaults: next Jan 1, 90 days, weekly, % lost. */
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

        card.addView(act.label("Start date (YYYY-MM-DD)"))
        val startInput = act.input(nextJan1(), InputType.TYPE_CLASS_DATETIME)
        card.addView(startInput)

        card.addView(act.label("Duration (days)"))
        val durationInput = act.input("90", InputType.TYPE_CLASS_NUMBER)
        card.addView(durationInput)

        val endNote = act.sub("")
        card.addView(endNote)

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

        var cadence = "weekly"
        var metric = "percent"
        card.addView(act.label("Weigh-in cadence"))
        var cadenceRow = act.segmented(listOf("Daily", "Weekly", "Bi-weekly", "Monthly"), 1) { i ->
            cadence = listOf("daily", "weekly", "biweekly", "monthly")[i]
        }
        card.addView(cadenceRow)

        card.addView(act.label("Ranking metric"))
        card.addView(act.segmented(listOf("% lost", "lbs lost"), 0) { i ->
            metric = listOf("percent", "lbs")[i]
        })

        card.addView(act.label("Buy-in (\$)"))
        val buyInInput = act.input("0", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        card.addView(buyInInput)

        card.addView(act.label("Group chat link (optional)"))
        val chatInput = act.input("WhatsApp / Messenger group URL — where proof photos go")
        card.addView(chatInput)

        card.addView(act.label("Pot account note (optional)"))
        val potInput = act.input("Where to send the buy-in, e.g. Wealthsimple account details")
        card.addView(potInput)

        card.addView(act.label("Wealthsimple referral link (optional)"))
        val referralInput = act.input("https://…")
        card.addView(referralInput)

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
            if (start.length != 10 || dur < 1) {
                err.showError("Pick a start date (YYYY-MM-DD) and a duration of at least 1 day.")
                return@setOnClickListener
            }
            val end = try { addDays(start, dur.toLong()) } catch (e: Exception) {
                err.showError("Start date must be YYYY-MM-DD.")
                return@setOnClickListener
            }
            val buyInCents = maxOf(0, Math.round((buyInInput.text.toString().toDoubleOrNull() ?: 0.0) * 100).toInt())
            err.hideBox()
            createBtn.isEnabled = false
            bg {
                when (val r = act.api.createGroup(
                    name, start, end, cadence, metric, buyInCents,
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
