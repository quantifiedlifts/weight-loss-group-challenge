package com.weightlossgroupchallenge.app

import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Profile — redesigned: hero card (avatar, name, headline numbers,
 * goal progress), weight journey chart, stat tiles, measurement bars,
 * solo logging (weight + measurements, with history), then the working
 * parts: edit form, follow code/requests/followers, change password,
 * goal in each group, fasting clock.
 * Everything here reads data that already exists — solo weigh-ins,
 * solo measurements, profile check-ins, fasts.
 */
class ProfileScreen(private val act: MainActivity) : Screen {
    private var root: View? = null
    private var soloScreen: SoloScreen? = null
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

    override fun refreshDisplay() {
        root = null
        soloScreen?.refreshDisplay()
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
            // Weight journey: every solo weigh-in, oldest first.
            val soloWRes = act.api.soloWeighInsAll()
            val soloW = if (soloWRes is Res.Ok) soloWRes.v else emptyList()
            // Live status: latest check-in + check-in count.
            val lastCiRes = act.api.latestCheckInFor(act.api.uid)
            val lastCi = if (lastCiRes is Res.Ok) lastCiRes.v else null
            val ciCountRes = act.api.checkInCount(act.api.uid)
            val checkInCount = if (ciCountRes is Res.Ok) ciCountRes.v else 0
            // Follows (008): incoming requests + my followers, with names.
            val reqRes = act.api.listFollowRequests()
            val requests = if (reqRes is Res.Ok) reqRes.v else emptyList()
            val reqErrMsg = if (reqRes is Res.Err) reqRes.msg else null
            val folRes = act.api.listFollowers()
            val followers = if (folRes is Res.Ok) folRes.v else emptyList()
            val folErrMsg = if (folRes is Res.Err) folRes.msg else null
            val followProfsRes = act.api.profilesFor(
                (requests.map { it.followerId } + followers.map { it.followerId }).distinct()
            )
            val followProfs = if (followProfsRes is Res.Ok) followProfsRes.v.associateBy { it.id } else emptyMap()
            ui {
                col.removeAllViews()
                val unitPref = p.unitPref
                val firstW = soloW.firstOrNull()
                val latestW = soloW.lastOrNull()
                val pctLost = if (firstW != null && latestW != null && firstW.weightKg > 0) {
                    (firstW.weightKg - latestW.weightKg) / firstW.weightKg * 100
                } else null
                val totalLostKg = if (firstW != null && latestW != null) firstW.weightKg - latestW.weightKg else null
                val totalLost = totalLostKg?.let { it * (if (unitPref == "kg") 1.0 else LB_PER_KG) }
                val goalPct = if (firstW != null && p.goalWeightKg != null && firstW.weightKg > 0) {
                    (firstW.weightKg - p.goalWeightKg) / firstW.weightKg * 100
                } else null
                val goalProgress = if (firstW != null && latestW != null && p.goalWeightKg != null && firstW.weightKg > p.goalWeightKg) {
                    ((firstW.weightKg - latestW.weightKg) / (firstW.weightKg - p.goalWeightKg)).toFloat().coerceIn(0f, 1f)
                } else null
                val daysIn = run {
                    val startMs = when {
                        p.createdAt.isNotBlank() -> parseInstantMs(p.createdAt)
                        firstW != null -> try {
                            java.time.LocalDate.parse(firstW.weighedOn).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                        } catch (e: Exception) { 0L }
                        else -> 0L
                    }
                    if (startMs <= 0L) null else ((System.currentTimeMillis() - startMs) / 86400000L).toInt().coerceAtLeast(0)
                }

                // On-screen way out (was system-back only): back to My Groups.
                col.addView(act.linkBtn("← My Groups") { act.pop() })

                // Hero refs the edit form updates live (#4) + the fasting
                // badge the ticker updates (#7).
                var heroNameTv: TextView? = null
                var heroFastBadge: TextView? = null
                var heroCheckInBadge: TextView? = null
                var heroTotalValueTv: TextView? = null
                var heroCurrentValueTv: TextView? = null

                // ---- Hero: avatar, name, live status, headline numbers, goal. ----
                val heroCard = act.card()
                val heroRow = act.row()
                heroRow.addView(act.avatarView(p.displayName, p.avatarUrl, 96))
                val nameCol = LinearLayout(act)
                nameCol.orientation = LinearLayout.VERTICAL
                val nameLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                nameCol.layoutParams = nameLp
                val nameTv = TextView(act)
                heroNameTv = nameTv
                nameTv.text = p.displayName
                nameTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Display.sp(24f))
                nameTv.setTypeface(null, android.graphics.Typeface.BOLD)
                nameTv.setTextColor(Theme.text)
                nameCol.addView(nameTv)
                if (p.glp1Medication != null) {
                    nameCol.addView(act.sub("On ${p.glp1Medication}", 14f))
                }
                val liveBadges = ArrayList<TextView>()
                if (lastCi != null && isLiveCheckIn(lastCi.checkedInAt)) {
                    val b = act.badge("${activityEmoji(lastCi.activity)} ${activityText(lastCi.activity, lastCi.customLabel)} · ${timeAgo(lastCi.checkedInAt)}", true)
                    heroCheckInBadge = b
                    liveBadges.add(b)
                }
                if (openFast != null) {
                    val b = act.badge("⏱️ Fasting ${formatElapsedShort(openFast.startedAt)}", true)
                    heroFastBadge = b
                    liveBadges.add(b)
                }
                if (liveBadges.isNotEmpty()) {
                    val badgeRow = act.row()
                    for (b in liveBadges) badgeRow.addView(b)
                    nameCol.addView(badgeRow)
                }
                heroRow.addView(nameCol)
                heroCard.addView(heroRow)
                if (firstW != null && latestW != null && pctLost != null && totalLost != null) {
                    val statsRow = act.row()
                    val pctSign = if (pctLost > 0) "−" else if (pctLost < 0) "+" else ""
                    val totalSign = if (totalLost > 0) "−" else if (totalLost < 0) "+" else ""
                    val s1 = act.heroStat("$pctSign${String.format("%.1f", kotlin.math.abs(pctLost))}%", "lost", true)
                    val s2 = act.heroStat("$totalSign${String.format("%.1f", kotlin.math.abs(totalLost))} $unitPref", "total lost")
                    val s3 = act.heroStat(formatWeight(latestW.weightKg, unitPref), "current")
                    heroTotalValueTv = s2.getChildAt(0) as? TextView
                    heroCurrentValueTv = s3.getChildAt(0) as? TextView
                    for (s in listOf(s1, s2, s3)) {
                        s.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        statsRow.addView(s)
                    }
                    val divider = View(act)
                    divider.setBackgroundColor(Theme.border)
                    val divLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, act.dp(1))
                    divLp.setMargins(0, act.dp(16), 0, act.dp(4))
                    divider.layoutParams = divLp
                    heroCard.addView(divider)
                    heroCard.addView(statsRow)
                } else {
                    heroCard.addView(act.sub("No weigh-ins yet — log your first below."))
                }
                if (goalProgress != null && goalPct != null && pctLost != null) {
                    val goalRow = act.row()
                    val goalMain = LinearLayout(act)
                    goalMain.orientation = LinearLayout.VERTICAL
                    goalMain.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    goalMain.addView(act.body("−${String.format("%.1f", kotlin.math.abs(pctLost))}% of your −${String.format("%.1f", goalPct)}% goal", 14f, true))
                    goalRow.addView(goalMain)
                    val goalPctView = act.body("${Math.round(goalProgress * 100)}% there", 14f, true)
                    goalPctView.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    goalRow.addView(goalPctView)
                    heroCard.addView(goalRow)
                    heroCard.addView(act.progressBar(goalProgress, 10))
                }
                col.addView(heroCard)

                // ---- Weight journey chart. ----
                val journeyCard = act.card()
                journeyCard.addView(act.title("Weight journey", 17f))
                if (soloW.size >= 2) {
                    val chart = WeightChartView(act)
                    chart.points = soloW.map { w -> w.weightKg * (if (unitPref == "kg") 1.0 else LB_PER_KG) }
                    chart.dates = soloW.map { it.weighedOn }
                    chart.unit = unitPref
                    chart.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, act.dp(180))
                    journeyCard.addView(chart)
                    journeyCard.addView(act.sub("${formatWeight(soloW.first().weightKg, unitPref)} → ${formatWeight(soloW.last().weightKg, unitPref)} · ${soloW.size} weigh-ins"))
                } else if (soloW.size == 1) {
                    journeyCard.addView(act.body("${formatWeight(soloW[0].weightKg, unitPref)} · ${formatDate(soloW[0].weighedOn)}", 15f, true))
                    journeyCard.addView(act.sub("One weigh-in so far. Log more and the chart fills in."))
                } else {
                    journeyCard.addView(act.sub("No weigh-ins yet. Log your weight below and your journey shows up here."))
                }
                col.addView(journeyCard)

                // ---- Stat tiles. ----
                val tilesCard = act.card()
                tilesCard.addView(act.title("Stats", 17f))
                fun tileRow(a: Pair<String, String>, b: Pair<String, String>) {
                    val row = act.row()
                    for ((value, label) in listOf(a, b)) {
                        val tile = act.statTile(value, label)
                        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        lp.setMargins(if (label == a.second) 0 else act.dp(5), 0, if (label == a.second) act.dp(5) else 0, act.dp(10))
                        tile.layoutParams = lp
                        row.addView(tile)
                    }
                    tilesCard.addView(row)
                }
                val totalLostStr = if (totalLost != null) {
                    val sign = if (totalLost > 0) "−" else if (totalLost < 0) "+" else ""
                    "$sign${String.format("%.1f", kotlin.math.abs(totalLost))} $unitPref"
                } else "—"
                tileRow(
                    totalLostStr to "total lost",
                    (if (latestW != null) formatWeight(latestW.weightKg, unitPref) else "—") to "current weight",
                )
                tileRow(
                    (if (daysIn != null) "${daysIn}d" else "—") to "days in",
                    "$checkInCount" to "check-ins",
                )
                col.addView(tilesCard)

                // ---- Solo logging lives here now (was the Track solo screen). ----
                val solo = soloScreen ?: SoloScreen(act).also { soloScreen = it }
                col.addView(solo.embeddedView())
                solo.onShow()

                // ---- Measurements as bars: current size per spot + change since first. ----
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
                    val unit = if (unitPref == "kg") "cm" else "in"
                    fun disp(cm: Double) = if (unitPref == "kg") cm else cm / 2.54
                    // One row per spot in the latest set: current size always
                    // shows; change is null when the first set never logged it.
                    val rows = listOf(
                        "Waist" to (first.waistCm to latest.waistCm),
                        "Chest" to (first.chestCm to latest.chestCm),
                        "Hips" to (first.hipsCm to latest.hipsCm),
                        "Arm" to (first.armCm to latest.armCm),
                        "Thigh" to (first.thighCm to latest.thighCm),
                        "Neck" to (first.neckCm to latest.neckCm)
                    ).mapNotNull { (label, pair) ->
                        val (a, b) = pair
                        if (b == null) null
                        else Triple(label, disp(b), if (a != null) disp(a - b) else null)
                    }
                    // Bar fill is proportional to the CURRENT size relative
                    // to the largest spot in the latest set, so a visible
                    // bar exists from the very first log. Green when the
                    // spot is at or below its first-log size, red when it
                    // grew.
                    val maxCurrent = rows.maxOfOrNull { it.second } ?: 0.0
                    for ((label, current, down) in rows) {
                        val headRow = act.row()
                        val headMain = LinearLayout(act)
                        headMain.orientation = LinearLayout.VERTICAL
                        headMain.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        headMain.addView(act.body("$label · ${String.format("%.1f", current)} $unit", 14f, true))
                        headRow.addView(headMain)
                        val changeText = if (down == null) "—" else {
                            val sign = if (down > 0) "−" else if (down < 0) "+" else ""
                            "$sign${String.format("%.1f", kotlin.math.abs(down))} $unit"
                        }
                        val changeView = act.body(changeText, 14f, true)
                        changeView.layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                        changeView.setTextColor(
                            if (down == null || down == 0.0) Theme.muted
                            else if (down > 0) Theme.accent
                            else Theme.danger
                        )
                        headRow.addView(changeView)
                        mCard.addView(headRow)
                        val frac = if (maxCurrent > 0) (current / maxCurrent).toFloat().coerceAtMost(1f) else 0f
                        val gained = down != null && down < 0
                        mCard.addView(act.progressBar(
                            frac, 6,
                            if (gained) Theme.danger else Theme.accent, gained
                        ))
                        mCard.addView(act.vspace(6))
                    }
                    if (rows.isEmpty()) {
                        mCard.addView(act.sub("No measurements in your latest set yet."))
                    }
                } else {
                    mCard.addView(act.sub("No measurements logged yet. They're optional — six standard spots (waist, chest, hips, arm, thigh, neck). Log them in the section above."))
                }
                col.addView(mCard)

                // ---- Edit profile (unchanged functions). ----
                val card = act.card()
                card.addView(act.title("Edit profile", 18f))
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
                avatarRow.addView(avatarCol)
                card.addView(avatarRow)
                chooseBtn.setOnClickListener {
                    act.pickImage { uri ->
                        if (uri == null) return@pickImage
                        chooseBtn.isEnabled = false
                        chooseBtn.text = "Uploading…"
                        bg {
                            val bytes = downscaleAvatar(act, uri)
                            if (bytes == null) {
                                ui { chooseBtn.isEnabled = true; chooseBtn.text = "Choose photo"; err.showError("That file is not a photo the browser can read.") }
                                return@bg
                            }
                            when (val up = act.supa.uploadAvatar(bytes)) {
                                is Res.Ok -> when (val r = act.api.updateAvatarUrl(up.v)) {
                                    is Res.Ok -> ui { notice.showNotice("Photo updated."); load() }
                                    is Res.Err -> ui { chooseBtn.isEnabled = true; chooseBtn.text = "Choose photo"; err.showError(r.msg) }
                                }
                                is Res.Err -> ui { chooseBtn.isEnabled = true; chooseBtn.text = "Choose photo"; err.showError("Could not process that photo.") }
                            }
                        }
                    }
                }
                // #2: inputs are prefilled with real values (setText), not
                // hints — untouched fields still save their stored values.
                card.addView(act.label("Display name"))
                val nameInput = act.input("How the group sees you")
                nameInput.setText(p.displayName)
                card.addView(nameInput)
                // #4: the hero name follows what is typed, live.
                nameInput.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                        val typed = s?.toString()?.trim() ?: ""
                        heroNameTv?.text = if (typed.isBlank()) p.displayName else typed
                    }
                    override fun afterTextChanged(s: android.text.Editable?) {}
                })
                var unitPrefState = p.unitPref
                // Height (D2): lbs -> two small ft + in fields; kg -> one cm
                // field. Stored as cm in profiles.height_cm; decimal inches
                // so 6 ft 3 in = 190.5 cm round-trips exactly.
                val heightLabel = act.label(if (unitPrefState == "lbs") "Height (ft/in)" else "Height (cm)")
                card.addView(heightLabel)
                val heightBox = LinearLayout(act)
                heightBox.orientation = LinearLayout.VERTICAL
                card.addView(heightBox)
                var ftInput: android.widget.EditText? = null
                var inInput: android.widget.EditText? = null
                var cmInput: android.widget.EditText? = null
                fun rebuildHeight(prefillCm: Double?) {
                    heightBox.removeAllViews()
                    ftInput = null
                    inInput = null
                    cmInput = null
                    if (unitPrefState == "lbs") {
                        val row = act.row()
                        val ftIn = prefillCm?.let { cmToFtIn(it) }
                        ftInput = act.input("", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
                        ftInput!!.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        if (ftIn != null) ftInput!!.setText(ftIn.first.toString())
                        row.addView(ftInput)
                        val ftTag = act.body("ft", 15f)
                        ftTag.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        row.addView(ftTag)
                        inInput = act.input("", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
                        inInput!!.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        if (ftIn != null) inInput!!.setText(formatInches(ftIn.second))
                        row.addView(inInput)
                        val inTag = act.body("in", 15f)
                        inTag.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        row.addView(inTag)
                        heightBox.addView(row)
                    } else {
                        cmInput = act.input("e.g. 190", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
                        if (prefillCm != null) cmInput!!.setText(String.format("%.1f", prefillCm))
                        heightBox.addView(cmInput)
                    }
                }
                /** Current height in cm from whichever fields are showing; null when both empty. */
                fun heightCmFromInputs(): Double? {
                    if (unitPrefState == "lbs") {
                        val ftRaw = ftInput?.text.toString().trim()
                        val inRaw = inInput?.text.toString().trim()
                        if (ftRaw.isEmpty() && inRaw.isEmpty()) return null
                        val ft = ftRaw.toDoubleOrNull() ?: return Double.NaN
                        val inches = if (inRaw.isEmpty()) 0.0 else (inRaw.toDoubleOrNull() ?: return Double.NaN)
                        return ftInToCm(ft, inches)
                    }
                    val raw = cmInput?.text.toString()?.trim() ?: ""
                    if (raw.isEmpty()) return null
                    return raw.toDoubleOrNull() ?: Double.NaN
                }
                rebuildHeight(p.heightCm)
                card.addView(act.label("Units"))
                // #6: goal label carries the unit; #4: hero units follow the toggle live.
                val goalLabel = act.label("Goal weight ($unitPrefState)")
                val goalInput = act.input(
                    "Leave empty if you haven’t set one",
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                )
                if (p.goalWeightKg != null) goalInput.setText(String.format("%.1f", kgToDisplay(p.goalWeightKg, p.unitPref)))
                fun updateHeroUnits() {
                    if (totalLostKg != null) {
                        val total = totalLostKg * (if (unitPrefState == "kg") 1.0 else LB_PER_KG)
                        val sign = if (total > 0) "−" else if (total < 0) "+" else ""
                        heroTotalValueTv?.text = "$sign${String.format("%.1f", kotlin.math.abs(total))} $unitPrefState"
                    }
                    if (latestW != null) {
                        heroCurrentValueTv?.text = formatWeight(latestW.weightKg, unitPrefState)
                    }
                }
                card.addView(act.segmented(listOf("lbs", "kg"), if (p.unitPref == "kg") 1 else 0) { i ->
                    val newUnits = listOf("lbs", "kg")[i]
                    if (newUnits != unitPrefState) {
                        // Switching units converts the entered value instead of clearing it.
                        val curHeightCm = heightCmFromInputs()?.takeIf { !it.isNaN() }
                        val goalKg = goalInput.text.toString().trim().toDoubleOrNull()?.let { displayToKg(it, unitPrefState) }
                        unitPrefState = newUnits
                        heightLabel.text = if (unitPrefState == "lbs") "Height (ft/in)" else "Height (cm)"
                        rebuildHeight(curHeightCm)
                        goalLabel.text = "Goal weight ($unitPrefState)"
                        if (goalKg != null) goalInput.setText(String.format("%.1f", kgToDisplay(goalKg, unitPrefState)))
                        updateHeroUnits()
                    }
                })
                card.addView(goalLabel)
                card.addView(goalInput)
                // GLP-1 / fat-loss peptide (011): label only, optional.
                card.addView(act.label("GLP-1 / fat-loss peptide (optional)"))
                val glp1Options = listOf("None — not on one", "Ozempic", "Wegovy", "Mounjaro", "Zepbound", "Rybelsus", "Other GLP-1", "Other fat-loss peptide")
                var glp1State: String? = p.glp1Medication
                val glp1Spinner = android.widget.Spinner(act)
                val glp1Adapter = android.widget.ArrayAdapter<String>(act, android.R.layout.simple_spinner_item, glp1Options)
                glp1Adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                glp1Spinner.adapter = glp1Adapter
                glp1Spinner.setSelection(if (glp1State == null) 0 else glp1Options.indexOf(glp1State).coerceAtLeast(0))
                glp1Spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) { glp1State = if (pos == 0) null else glp1Options[pos] }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                }
                card.addView(glp1Spinner)
                val saveBtn = act.primaryBtn("Save profile") {}
                card.addView(saveBtn)
                saveBtn.setOnClickListener {
                    val name = nameInput.text.toString().trim()
                    if (name.isBlank()) {
                        err.showError("Display name can’t be empty.")
                        return@setOnClickListener
                    }
                    val height = heightCmFromInputs()
                    if (height != null && (height.isNaN() || height <= 0)) {
                        err.showError("Height must be a number above zero.")
                        return@setOnClickListener
                    }
                    if (unitPrefState == "lbs") {
                        val inches = inInput?.text.toString().trim().toDoubleOrNull()
                        if (inches != null && (inches < 0 || inches >= 12)) {
                            err.showError("Inches must be between 0 and 12.")
                            return@setOnClickListener
                        }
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
                        val goalKg = if (goal == null) null else Math.round(displayToKg(goal, unitPrefState) * 100) / 100.0
                        val heightRounded = if (height == null) null else Math.round(height * 10) / 10.0
                        when (val r = act.api.updateProfile(name, heightRounded, goalKg, unitPrefState, glp1State)) {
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

                // My follow code (008): share it so friends can follow me.
                val followCodeCard = act.card()
                followCodeCard.addView(act.title("My follow code", 17f))
                followCodeCard.addView(act.sub("Share this code with friends so they can follow you — no group needed. Every follow is a request until you accept it, so nobody sees your progress unless you say yes."))
                val codeErr = act.errorBox()
                followCodeCard.addView(codeErr)
                if (p.followCode != null) {
                    val codeTv = act.body(p.followCode, 24f, true)
                    codeTv.letterSpacing = 2f
                    followCodeCard.addView(codeTv)
                    val copyCodeBtn = act.secondaryBtn("Copy code") {}
                    copyCodeBtn.setOnClickListener {
                        try {
                            val clipboard = act.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Follow code", p.followCode))
                            copyCodeBtn.text = "Copied"
                            copyCodeBtn.postDelayed({ copyCodeBtn.text = "Copy code" }, 2000)
                        } catch (e: Exception) {
                            codeErr.showError("Could not copy — copy the code manually.")
                        }
                    }
                    followCodeCard.addView(copyCodeBtn)
                } else {
                    followCodeCard.addView(act.sub("No follow code yet — it appears here once your profile is set up."))
                }
                col.addView(followCodeCard)

                // Follow requests (008): accept or decline.
                val reqCard = act.card()
                reqCard.addView(act.title("Follow requests", 17f))
                val reqErr = act.errorBox()
                reqCard.addView(reqErr)
                if (reqErrMsg != null) {
                    reqErr.showError(reqErrMsg)
                } else if (requests.isEmpty()) {
                    reqCard.addView(act.sub("No follow requests right now."))
                }
                for (req in requests) {
                    val name = followProfs[req.followerId]?.displayName ?: "Someone"
                    val row = act.row()
                    val main = android.widget.LinearLayout(act)
                    main.orientation = android.widget.LinearLayout.VERTICAL
                    main.layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    main.addView(act.body(name, 15f, true))
                    main.addView(act.sub("Wants to follow you", 13f))
                    row.addView(main)
                    val declineBtn = act.secondaryBtn("Decline") {}
                    declineBtn.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    declineBtn.setOnClickListener {
                        bg {
                            when (val r = act.api.deleteFollow(req.id)) {
                                is Res.Ok -> ui { load() }
                                is Res.Err -> ui { reqErr.showError(r.msg) }
                            }
                        }
                    }
                    row.addView(declineBtn)
                    val acceptBtn = act.primaryBtn("Accept") {}
                    acceptBtn.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    acceptBtn.setOnClickListener {
                        bg {
                            when (val r = act.api.acceptFollow(req.id)) {
                                is Res.Ok -> ui { load() }
                                is Res.Err -> ui { reqErr.showError(r.msg) }
                            }
                        }
                    }
                    row.addView(acceptBtn)
                    reqCard.addView(row)
                }
                col.addView(reqCard)

                // My followers (008): remove someone who follows me.
                val folCard = act.card()
                folCard.addView(act.title("My followers", 17f))
                val folErr = act.errorBox()
                folCard.addView(folErr)
                if (folErrMsg != null) {
                    folErr.showError(folErrMsg)
                } else if (followers.isEmpty()) {
                    folCard.addView(act.sub("Nobody follows you yet."))
                }
                for (f in followers) {
                    val name = followProfs[f.followerId]?.displayName ?: "Someone"
                    val row = act.row()
                    val main = android.widget.LinearLayout(act)
                    main.orientation = android.widget.LinearLayout.VERTICAL
                    main.layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    main.addView(act.body(name, 15f, true))
                    main.addView(act.sub("Follows you", 13f))
                    row.addView(main)
                    row.addView(act.linkBtn("Remove") {
                        bg {
                            when (val r = act.api.deleteFollow(f.id)) {
                                is Res.Ok -> ui { load() }
                                is Res.Err -> ui { folErr.showError(r.msg) }
                            }
                        }
                    })
                    folCard.addView(row)
                }
                col.addView(folCard)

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
                                heroFastBadge?.text = "⏱️ Fasting ${formatElapsedShort(fast!!.startedAt)}"
                                if (lastCi != null && isLiveCheckIn(lastCi.checkedInAt)) {
                                    heroCheckInBadge?.text = "${activityEmoji(lastCi.activity)} ${activityText(lastCi.activity, lastCi.customLabel)} · ${timeAgo(lastCi.checkedInAt)}"
                                }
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
