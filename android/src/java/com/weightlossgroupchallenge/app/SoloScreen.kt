package com.weightlossgroupchallenge.app

import android.view.View
import android.widget.LinearLayout

/**
 * Solo tracking — log weight weekly + measurements without being in a
 * group. Same % math as the groups, just you vs you. Starting weight is
 * the only required bit; measurements are optional, any subset of the
 * six standard spots (waist, chest, hips, arm, thigh, neck).
 */
class SoloScreen(private val act: MainActivity) : Screen {
    private var root: View? = null
    private var embeddedRoot: View? = null

    private lateinit var content: LinearLayout
    private lateinit var err: android.widget.TextView
    private lateinit var notice: android.widget.TextView

    private val unitPref: String get() = act.profile?.unitPref ?: "lbs"

    override fun view(): View {
        if (root != null) return root!!
        val scroll = act.scrollOf(buildCol(withBack = true))
        root = scroll
        return scroll
    }

    /**
     * Content without the back button or scroll wrapper, for embedding in
     * Profile — Profile IS the solo tracker now. The caller must call
     * onShow() after adding this view so the forms/history load.
     */
    fun embeddedView(): View {
        if (embeddedRoot != null) return embeddedRoot!!
        val col = buildCol(withBack = false)
        embeddedRoot = col
        return col
    }

    private fun buildCol(withBack: Boolean): LinearLayout {
        val col = act.column()
        if (withBack) col.addView(act.linkBtn("← Back") { act.pop() })
        val card = act.card()
        card.addView(act.title(if (withBack) "Track solo — no group needed" else "Log weight & measurements"))
        card.addView(act.sub("Log your weight weekly and your measurements when you want. Same % math as the groups, just you vs you. Your weigh-ins here also count in every group you're in. Starting weight is the only required bit — measurements are optional."))
        err = act.errorBox()
        notice = act.noticeBox()
        card.addView(err)
        card.addView(notice)
        col.addView(card)
        content = act.column()
        col.addView(content)
        return col
    }

    override fun onShow() = load()

    override fun refreshDisplay() {
        root = null
        embeddedRoot = null
    }

    private fun load() {
        if (!::content.isInitialized) return
        err.hideBox()
        notice.hideBox()
        content.removeAllViews()
        bg {
            val wRes = act.api.soloWeighIns()
            val mRes = act.api.soloMeasurements()
            ui {
                if (wRes is Res.Err) { err.showError(wRes.msg); return@ui }
                if (mRes is Res.Err) { err.showError(mRes.msg); return@ui }
                render((wRes as Res.Ok).v, (mRes as Res.Ok).v)
            }
        }
    }

    private fun render(weighIns: List<SoloWeighIn>, measures: List<SoloMeasurement>) {
        content.removeAllViews()

        // Totals header.
        val totals = act.card()
        if (weighIns.isNotEmpty()) {
            val first = weighIns.last()
            val latest = weighIns.first()
            val pct = (first.weightKg - latest.weightKg) / first.weightKg * 100
            totals.addView(act.body(
                "${formatWeight(latest.weightKg, unitPref)} · " +
                    "${if (pct >= 0) "−" else "+"}${String.format("%.2f", Math.abs(pct))}% from your first solo weigh-in",
                bold = true
            ))
        }
        if (measures.isNotEmpty()) {
            val first = measures.last()
            val latest = measures.first()
            val total = latest.totalCm()
            val downIn = soloInchesDown(first, latest)
            totals.addView(act.body(
                if (unitPref == "kg")
                    "Total ${String.format("%.1f", total)} cm · down ${String.format("%.1f", downIn * 2.54)} cm so far"
                else
                    "Total ${String.format("%.1f", total / 2.54)} in · down ${String.format("%.1f", downIn)} in so far",
                bold = true
            ))
        }
        if (weighIns.isNotEmpty() || measures.isNotEmpty()) {
            content.addView(totals)
        }

        // Weight log form.
        val wCard = act.card()
        wCard.addView(act.title("Log weight", 18f))
        val wErr = act.errorBox()
        val wNotice = act.noticeBox()
        wCard.addView(wErr)
        wCard.addView(wNotice)
        wCard.addView(act.label("Weight ($unitPref)"))
        val wInput = act.input("e.g. 235.0", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL)
        wCard.addView(wInput)
        wCard.addView(act.label("Date"))
        val wDateInput = act.dateInput(todayISO())
        wCard.addView(wDateInput)
        val wBtn = act.primaryBtn("Log weight") {}
        wCard.addView(wBtn)
        content.addView(wCard)

        wBtn.setOnClickListener {
            val n = wInput.text.toString().toDoubleOrNull()
            if (n == null || n <= 0) {
                wErr.showError("Enter a weight above 0.")
                return@setOnClickListener
            }
            val wDate = wDateInput.text.toString().trim()
            if (wDate.length != 10) {
                wErr.showError("Pick a date.")
                return@setOnClickListener
            }
            wErr.hideBox()
            wNotice.hideBox()
            wBtn.isEnabled = false
            bg {
                when (val r = act.api.submitSoloWeighIn(wDate, displayToKg(n, unitPref))) {
                    is Res.Ok -> ui {
                        wBtn.isEnabled = true
                        wInput.setText("")
                        wDateInput.setText(todayISO())
                        wNotice.showNotice("Logged.")
                        load()
                    }
                    is Res.Err -> ui {
                        wBtn.isEnabled = true
                        wErr.showError(if (r.msg.contains("duplicate")) "Already logged that day — delete it below to re-log." else r.msg)
                    }
                }
            }
        }

        // Measurements log form.
        val mCard = act.card()
        mCard.addView(act.title("Log measurements", 18f))
        val mErr = act.errorBox()
        val mNotice = act.noticeBox()
        mCard.addView(mErr)
        mCard.addView(mNotice)
        mCard.addView(act.sub("Optional — ${if (unitPref == "kg") "cm" else "in"}. Log any subset."))
        mCard.addView(act.label("Date"))
        val mDateInput = act.dateInput(todayISO())
        mCard.addView(mDateInput)
        val fields = listOf(
            "waist_cm" to "Waist",
            "chest_cm" to "Chest",
            "hips_cm" to "Hips",
            "arm_cm" to "Arm",
            "thigh_cm" to "Thigh",
            "neck_cm" to "Neck"
        )
        val inputs = fields.map { (key, label) ->
            mCard.addView(act.label(label))
            val input = act.input("", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL)
            mCard.addView(input)
            key to input
        }.toMap()
        val mBtn = act.primaryBtn("Log measurements") {}
        mCard.addView(mBtn)
        content.addView(mCard)

        mBtn.setOnClickListener {
            val cm = HashMap<String, Double?>()
            var any = false
            for ((key, input) in inputs) {
                val n = input.text.toString().toDoubleOrNull()
                if (n != null && n > 0) {
                    cm[key] = if (unitPref == "kg") n else n * 2.54
                    any = true
                } else {
                    cm[key] = null
                }
            }
            if (!any) {
                mErr.showError("Enter at least one measurement.")
                return@setOnClickListener
            }
            val mDate = mDateInput.text.toString().trim()
            if (mDate.length != 10) {
                mErr.showError("Pick a date.")
                return@setOnClickListener
            }
            mErr.hideBox()
            mNotice.hideBox()
            mBtn.isEnabled = false
            bg {
                when (val r = act.api.submitSoloMeasurements(mDate, cm)) {
                    is Res.Ok -> ui {
                        mBtn.isEnabled = true
                        for ((_, input) in inputs) input.setText("")
                        mDateInput.setText(todayISO())
                        mNotice.showNotice("Logged.")
                        load()
                    }
                    is Res.Err -> ui {
                        mBtn.isEnabled = true
                        mErr.showError(if (r.msg.contains("duplicate")) "Already logged that day — delete it below to re-log." else r.msg)
                    }
                }
            }
        }

        // History.
        if (weighIns.isNotEmpty()) {
            val hCard = act.card()
            hCard.addView(act.title("Solo weigh-ins", 18f))
            for (w in weighIns) {
                val row = act.row()
                val main = act.column()
                main.addView(act.body(formatDate(w.weighedOn), bold = true))
                val first = weighIns.last()
                val pct = if (w.id != first.id) " · ${String.format("%.2f", (first.weightKg - w.weightKg) / first.weightKg * 100)}% from start" else ""
                main.addView(act.sub("${formatWeight(w.weightKg, unitPref)}$pct"))
                row.addView(main)
                row.addView(act.linkBtn("Delete") {
                    bg {
                        act.api.deleteSoloWeighIn(w.id)
                        ui { load() }
                    }
                })
                hCard.addView(row)
            }
            content.addView(hCard)
        }

        if (measures.isNotEmpty()) {
            val hCard = act.card()
            hCard.addView(act.title("Solo measurements", 18f))
            for (m in measures) {
                val row = act.row()
                val main = act.column()
                main.addView(act.body(formatDate(m.measuredOn), bold = true))
                val parts = ArrayList<String>()
                val vals = listOf(
                    "Waist" to m.waistCm, "Chest" to m.chestCm, "Hips" to m.hipsCm,
                    "Arm" to m.armCm, "Thigh" to m.thighCm, "Neck" to m.neckCm
                )
                for ((label, v) in vals) {
                    parts.add("$label ${if (v == null) "—" else if (unitPref == "kg") String.format("%.1f", v) else String.format("%.1f", v / 2.54)}")
                }
                main.addView(act.sub(parts.joinToString(" · ")))
                val total = m.totalCm()
                main.addView(act.sub("Total ${if (unitPref == "kg") String.format("%.1f cm", total) else String.format("%.1f in", total / 2.54)}"))
                row.addView(main)
                row.addView(act.linkBtn("Delete") {
                    bg {
                        act.api.deleteSoloMeasurement(m.id)
                        ui { load() }
                    }
                })
                hCard.addView(row)
            }
            content.addView(hCard)
        }
    }
}
