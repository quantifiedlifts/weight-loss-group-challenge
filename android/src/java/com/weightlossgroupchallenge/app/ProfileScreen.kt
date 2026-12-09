package com.weightlossgroupchallenge.app

import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.TextView

/**
 * Profile (plan §8): display name, height, goal weight, unit preference.
 * Goal % per group is shown once a starting weight exists for that group.
 * Fasting clock lives here too, with a live ticking timer.
 */
class ProfileScreen(private val act: MainActivity) : Screen {
    private var root: View? = null
    private var tickHandler: Handler? = null
    private var tickRunnable: Runnable? = null

    override fun view(): View {
        if (root != null) return root!!
        val col = act.column()
        val loading = act.sub("Loading profile…")
        col.addView(loading)
        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    override fun onShow() {
        stopTicking()
        load()
    }

    private fun stopTicking() {
        tickRunnable?.let { tickHandler?.removeCallbacks(it) }
        tickHandler = null
        tickRunnable = null
    }

    private fun load() {
        val col = (root as? android.widget.ScrollView)?.getChildAt(0) as? android.widget.LinearLayout ?: return
        bg {
            val pRes = act.api.getProfile()
            if (pRes is Res.Err) {
                ui {
                    col.removeAllViews()
                    val e = act.errorBox(); e.showError(pRes.msg); col.addView(e)
                }
                return@bg
            }
            val p = (pRes as Res.Ok).v
            act.profile = p
            val groupsRes = act.api.listGroups()
            val groups = if (groupsRes is Res.Ok) groupsRes.v else emptyList()
            val entriesRes = act.api.myLeaderboardEntries(groups.map { it.id })
            val byGroup = if (entriesRes is Res.Ok) entriesRes.v.associateBy { it.groupId } else emptyMap()
            val openFastRes = act.api.openFast()
            val openFast = if (openFastRes is Res.Ok) openFastRes.v else null
            val soloMRes = act.api.soloMeasurements()
            val soloM = if (soloMRes is Res.Ok) soloMRes.v else emptyList()
            ui {
                col.removeAllViews()
                val card = act.card()
                card.addView(act.title("Profile", 18f))
                val err = act.errorBox()
                val notice = act.noticeBox()
                card.addView(err)
                card.addView(notice)
                // Avatar: photo if set, initials otherwise.
                val avatarRow = act.row()
                avatarRow.addView(act.avatarView(p.displayName, p.avatarUrl, 72))
                val avatarCol = act.column()
                val chooseBtn = act.secondaryBtn("Choose photo") {}
                avatarCol.addView(chooseBtn)
                if (p.avatarUrl != null) {
                    val removeBtn = act.linkBtn("Remove photo") {}
                    avatarCol.addView(removeBtn)
                    removeBtn.setOnClickListener {
                        removeBtn.isEnabled = false
                        bg {
                            act.supa.deleteAvatar()
                            when (val r = act.api.updateAvatarUrl(null)) {
                                is Res.Ok -> ui { notice.showNotice("Photo removed."); load() }
                                is Res.Err -> ui { removeBtn.isEnabled = true; err.showError(r.msg) }
                            }
                        }
                    }
                }
                avatarCol.addView(act.sub("Shown on the leaderboard. No photo? Your initials show instead."))
                avatarRow.addView(avatarCol)
                card.addView(avatarRow)
                chooseBtn.setOnClickListener {
                    act.pickImage { uri ->
                        if (uri == null) return@pickImage
                        chooseBtn.isEnabled = false
                        bg {
                            val bytes = downscaleAvatar(act, uri)
                            if (bytes == null) {
                                ui { chooseBtn.isEnabled = true; err.showError("Could not read that photo.") }
                                return@bg
                            }
                            when (val up = act.supa.uploadAvatar(bytes)) {
                                is Res.Ok -> when (val r = act.api.updateAvatarUrl(up.v)) {
                                    is Res.Ok -> ui { notice.showNotice("Photo updated."); load() }
                                    is Res.Err -> ui { chooseBtn.isEnabled = true; err.showError(r.msg) }
                                }
                                is Res.Err -> ui { chooseBtn.isEnabled = true; err.showError(up.msg) }
                            }
                        }
                    }
                }
                card.addView(act.label("Display name"))
                val nameInput = act.input(p.displayName)
                card.addView(nameInput)
                card.addView(act.label("Height (cm)"))
                val heightInput = act.input(if (p.heightCm != null) p.heightCm.toString() else "e.g. 190", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
                card.addView(heightInput)
                card.addView(act.label("Units"))
                var unitPref = p.unitPref
                card.addView(act.segmented(listOf("lbs", "kg"), if (p.unitPref == "kg") 1 else 0) { i ->
                    unitPref = listOf("lbs", "kg")[i]
                })
                card.addView(act.label("Goal weight"))
                val goalInput = act.input(
                    if (p.goalWeightKg != null) String.format("%.1f", kgToDisplay(p.goalWeightKg, p.unitPref)) else "Leave empty if you haven’t set one",
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                )
                card.addView(goalInput)
                val saveBtn = act.primaryBtn("Save profile") {}
                card.addView(saveBtn)
                saveBtn.setOnClickListener {
                    val name = nameInput.text.toString().trim()
                    if (name.isBlank()) {
                        err.showError("Display name can’t be empty.")
                        return@setOnClickListener
                    }
                    val height = heightInput.text.toString().trim().toDoubleOrNull()
                    if (heightInput.text.toString().trim().isNotEmpty() && (height == null || height <= 0)) {
                        err.showError("Height must be a number above zero.")
                        return@setOnClickListener
                    }
                    val goal = goalInput.text.toString().trim().toDoubleOrNull()
                    if (goalInput.text.toString().trim().isNotEmpty() && (goal == null || goal <= 0)) {
                        err.showError("Goal weight must be a number above zero.")
                        return@setOnClickListener
                    }
                    err.hideBox()
                    notice.hideBox()
                    saveBtn.isEnabled = false
                    bg {
                        val goalKg = if (goal == null) null else Math.round(displayToKg(goal, unitPref) * 100) / 100.0
                        when (val r = act.api.updateProfile(name, height, goalKg, unitPref)) {
                            is Res.Ok -> ui {
                                saveBtn.isEnabled = true
                                notice.showNotice("Profile saved.")
                                act.loadProfileThen { load() }
                            }
                            is Res.Err -> ui { saveBtn.isEnabled = true; err.showError(r.msg) }
                        }
                    }
                }
                col.addView(card)

                // Display: text size + light/dark theme (device-local).
                val displayCard = act.card()
                displayCard.addView(act.title("Display", 17f))
                displayCard.addView(act.label("Text size"))
                val sizes = listOf("Normal", "Large", "Extra large")
                val scales = listOf(1f, 1.15f, 1.3f)
                val curScale = scales.indexOf(Display.fontScale).let { if (it < 0) 0 else it }
                displayCard.addView(act.segmented(sizes, curScale) { i ->
                    Display.save(act, scales[i], Display.dark)
                    act.recreate()
                })
                displayCard.addView(act.label("Theme"))
                displayCard.addView(act.segmented(listOf("Light", "Dark"), if (Display.dark) 1 else 0) { i ->
                    Display.save(act, Display.fontScale, i == 1)
                    act.recreate()
                })
                displayCard.addView(act.sub("Saved on this device only — your phone and tablet can look different."))
                col.addView(displayCard)

                val pwCard = act.card()
                pwCard.addView(act.title("Change password", 17f))
                val pwErr = act.errorBox()
                val pwNotice = act.noticeBox()
                pwCard.addView(pwErr)
                pwCard.addView(pwNotice)
                pwCard.addView(act.label("New password"))
                val pwInput = act.input("At least 6 characters", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
                pwCard.addView(pwInput)
                pwCard.addView(act.label("Confirm new password"))
                val pwConfirmInput = act.input("Repeat the new password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
                pwCard.addView(pwConfirmInput)
                val pwBtn = act.primaryBtn("Change password") {}
                pwCard.addView(pwBtn)
                pwBtn.setOnClickListener {
                    val p1 = pwInput.text.toString()
                    val p2 = pwConfirmInput.text.toString()
                    if (p1.length < 6) {
                        pwErr.showError("Password must be at least 6 characters.")
                        return@setOnClickListener
                    }
                    if (p1 != p2) {
                        pwErr.showError("Passwords do not match.")
                        return@setOnClickListener
                    }
                    pwErr.hideBox()
                    pwNotice.hideBox()
                    pwBtn.isEnabled = false
                    bg {
                        when (val r = act.supa.updatePassword(p1)) {
                            is Res.Ok -> ui {
                                pwBtn.isEnabled = true
                                pwInput.setText("")
                                pwConfirmInput.setText("")
                                pwNotice.showNotice("Password changed.")
                            }
                            is Res.Err -> ui { pwBtn.isEnabled = true; pwErr.showError(r.msg) }
                        }
                    }
                }
                col.addView(pwCard)

                val goalGroups = groups.filter { byGroup.containsKey(it.id) }
                if (goalGroups.isNotEmpty()) {
                    val goalCard = act.card()
                    goalCard.addView(act.title("Your goal in each group", 17f))
                    for (g in goalGroups) {
                        val entry = byGroup[g.id]!!
                        val row = act.row()
                        val main = android.widget.LinearLayout(act)
                        main.orientation = android.widget.LinearLayout.VERTICAL
                        main.layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        main.addView(act.body(g.name, 15f, true))
                        val sub = if (entry.goalPercent != null && entry.startWeightKg != null) {
                            "Goal −${String.format("%.1f", entry.goalPercent)}% (from ${formatWeight(entry.startWeightKg, unitPref)} to ${if (p.goalWeightKg != null) formatWeight(p.goalWeightKg, unitPref) else "—"})"
                        } else {
                            "Set a goal weight above to see your goal % here."
                        }
                        main.addView(act.sub(sub, 13f))
                        row.addView(main)
                        if (entry.goalPercent != null && entry.progressToGoal != null) {
                            row.addView(act.badge("${Math.round(entry.progressToGoal * 100)}% there", true))
                        }
                        goalCard.addView(row)
                        goalCard.addView(act.vspace(6))
                    }
                    col.addView(goalCard)
                }

                // Measurements — total inches + inches down, from solo logs.
                val mCard = act.card()
                mCard.addView(act.title("Measurements", 17f))
                if (soloM.isNotEmpty()) {
                    val first = soloM.last()
                    val latest = soloM.first()
                    val total = latest.totalCm()
                    val downIn = soloInchesDown(first, latest)
                    mCard.addView(act.body(
                        if (unitPref == "kg")
                            "Total ${String.format("%.1f", total)} cm · down ${String.format("%.1f", downIn * 2.54)} cm so far"
                        else
                            "Total ${String.format("%.1f", total / 2.54)} in · down ${String.format("%.1f", downIn)} in so far",
                        bold = true
                    ))
                    mCard.addView(act.sub("Six standard spots: waist, chest, hips, arm, thigh, neck. Log them from My Groups → Track solo."))
                } else {
                    mCard.addView(act.sub("No measurements logged yet. They're optional — six standard spots (waist, chest, hips, arm, thigh, neck). Log them from My Groups → Track solo."))
                }
                col.addView(mCard)

                val fastCard = act.card()
                fastCard.addView(act.title("Fasting clock", 17f))
                val fastErr = act.errorBox()
                fastCard.addView(fastErr)
                val timerTv = TextView(act)
                timerTv.setTextSize(Display.sp(28f))
                timerTv.setTypeface(null, android.graphics.Typeface.BOLD)
                timerTv.setTextColor(Theme.text)
                var fast = openFast
                val fastSub = act.sub("")
                val fastBtn = act.primaryBtn(if (fast != null) "Stop fast" else "Start a fast") {}
                fastCard.addView(timerTv)
                fastCard.addView(fastSub)
                fastCard.addView(fastBtn)

                fun refreshFast() {
                    if (fast != null) {
                        timerTv.text = formatElapsed(fast!!.startedAt)
                        timerTv.visibility = View.VISIBLE
                        fastSub.text = "Fasting since ${java.text.SimpleDateFormat("EEE h:mm a", java.util.Locale.US).format(java.util.Date(parseInstantMs(fast!!.startedAt)))}. Your groups can see you're fasting."
                        fastBtn.text = "Stop fast"
                    } else {
                        timerTv.visibility = View.GONE
                        fastSub.text = "No fast running. Start one and the timer runs until you stop it."
                        fastBtn.text = "Start a fast"
                    }
                }
                refreshFast()
                if (fast != null) {
                    val h = Handler(Looper.getMainLooper())
                    tickHandler = h
                    val r = object : Runnable {
                        override fun run() {
                            if (fast != null) {
                                timerTv.text = formatElapsed(fast!!.startedAt)
                                h.postDelayed(this, 1000)
                            }
                        }
                    }
                    tickRunnable = r
                    h.postDelayed(r, 1000)
                }
                fastBtn.setOnClickListener {
                    fastBtn.isEnabled = false
                    bg {
                        if (fast == null) {
                            when (val r = act.api.startFast()) {
                                is Res.Ok -> ui {
                                    fast = r.v
                                    fastBtn.isEnabled = true
                                    refreshFast()
                                    onShow()
                                }
                                is Res.Err -> ui { fastBtn.isEnabled = true; fastErr.showError(r.msg) }
                            }
                        } else {
                            val id = fast!!.id
                            when (val r = act.api.stopFast(id, java.time.Instant.now().toString())) {
                                is Res.Ok -> ui {
                                    fast = null
                                    fastBtn.isEnabled = true
                                    refreshFast()
                                    onShow()
                                }
                                is Res.Err -> ui { fastBtn.isEnabled = true; fastErr.showError(r.msg) }
                            }
                        }
                    }
                }
                col.addView(fastCard)
            }
        }
    }
}
