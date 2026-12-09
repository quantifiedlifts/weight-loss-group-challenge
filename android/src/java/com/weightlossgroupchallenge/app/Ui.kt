package com.weightlossgroupchallenge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Run on a background thread. */
fun bg(work: () -> Unit) {
    Thread {
        try {
            work()
        } catch (e: Exception) {
            // Screens handle Res.Err; this is only a last resort.
            e.printStackTrace()
        }
    }.start()
}

/** Run on the main thread. */
fun ui(work: () -> Unit) {
    Handler(Looper.getMainLooper()).post { work() }
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Context.openUrl(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        toast("Could not open that link.")
    }
}

fun Context.confirm(title: String, msg: String, onYes: () -> Unit) {
    AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(msg)
        .setPositiveButton("Yes") { _, _ -> onYes() }
        .setNegativeButton("Cancel", null)
        .show()
}

fun roundedBg(color: Int, radiusDp: Int = 12, strokeColor: Int? = null): GradientDrawable {
    val d = GradientDrawable()
    d.setColor(color)
    d.cornerRadius = radiusDp * 1f // set in px below by caller scale; use dp via resources is not available here
    if (strokeColor != null) d.setStroke(2, strokeColor)
    return d
}

fun Context.card(): LinearLayout {
    val c = LinearLayout(this)
    c.orientation = LinearLayout.VERTICAL
    val bg = GradientDrawable()
    bg.setColor(Color.WHITE)
    bg.cornerRadius = dp(12).toFloat()
    bg.setStroke(dp(1), Color.parseColor("#dfe7df"))
    c.background = bg
    val p = dp(16)
    c.setPadding(p, p, p, p)
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(12))
    c.layoutParams = lp
    return c
}

fun Context.vspace(hDp: Int): View {
    val v = View(this)
    v.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(hDp))
    return v
}

fun Context.title(text: String, sizeSp: Float = 20f): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    t.setTypeface(null, Typeface.BOLD)
    t.setTextColor(Color.parseColor("#1a2b22"))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(4))
    t.layoutParams = lp
    return t
}

fun Context.sub(text: String, sizeSp: Float = 14f): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    t.setTextColor(Color.parseColor("#6b7a70"))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(8))
    t.layoutParams = lp
    return t
}

fun Context.body(text: String, sizeSp: Float = 15f, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    if (bold) t.setTypeface(null, Typeface.BOLD)
    t.setTextColor(Color.parseColor("#1a2b22"))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(6))
    t.layoutParams = lp
    return t
}

fun Context.label(text: String): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    t.setTypeface(null, Typeface.BOLD)
    t.setTextColor(Color.parseColor("#1a2b22"))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, dp(10), 0, dp(4))
    t.layoutParams = lp
    return t
}

fun Context.input(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText {
    val e = EditText(this)
    e.hint = hint
    e.inputType = inputType
    e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
    e.setTextColor(Color.parseColor("#1a2b22"))
    e.setHintTextColor(Color.parseColor("#9aa8a0"))
    val bg = GradientDrawable()
    bg.setColor(Color.WHITE)
    bg.cornerRadius = dp(8).toFloat()
    bg.setStroke(dp(1), Color.parseColor("#dfe7df"))
    e.background = bg
    val p = dp(12)
    e.setPadding(p, p, p, p)
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(4))
    e.layoutParams = lp
    return e
}

fun Context.primaryBtn(text: String, onClick: () -> Unit): Button {
    val b = Button(this)
    b.text = text
    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
    b.setTypeface(null, Typeface.BOLD)
    b.setTextColor(Color.WHITE)
    b.isAllCaps = false
    val bg = GradientDrawable()
    bg.setColor(Color.parseColor("#178a4c"))
    bg.cornerRadius = dp(10).toFloat()
    b.background = bg
    val p = dp(12)
    b.setPadding(p, dp(10), p, dp(10))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, dp(8), 0, 0)
    b.layoutParams = lp
    b.setOnClickListener { onClick() }
    return b
}

fun Context.secondaryBtn(text: String, onClick: () -> Unit): Button {
    val b = Button(this)
    b.text = text
    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
    b.setTextColor(Color.parseColor("#178a4c"))
    b.isAllCaps = false
    val bg = GradientDrawable()
    bg.setColor(Color.WHITE)
    bg.cornerRadius = dp(10).toFloat()
    bg.setStroke(dp(1), Color.parseColor("#178a4c"))
    b.background = bg
    val p = dp(12)
    b.setPadding(p, dp(10), p, dp(10))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, dp(8), 0, 0)
    b.layoutParams = lp
    b.setOnClickListener { onClick() }
    return b
}

fun Context.linkBtn(text: String, onClick: () -> Unit): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
    t.setTextColor(Color.parseColor("#178a4c"))
    t.setTypeface(null, Typeface.BOLD)
    t.setPadding(dp(4), dp(8), dp(4), dp(8))
    t.setOnClickListener { onClick() }
    return t
}

fun Context.badge(text: String, accent: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
    t.setTypeface(null, Typeface.BOLD)
    val bg = GradientDrawable()
    bg.setColor(if (accent) Color.parseColor("#e6f4ec") else Color.parseColor("#eef2ee"))
    bg.cornerRadius = dp(12).toFloat()
    t.background = bg
    t.setTextColor(if (accent) Color.parseColor("#0f6b39") else Color.parseColor("#6b7a70"))
    t.setPadding(dp(8), dp(3), dp(8), dp(3))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, dp(6), dp(4))
    t.layoutParams = lp
    return t
}

/** A row of toggle buttons (segmented control). Returns the layout; selection handled by caller. */
fun Context.segmented(options: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
    val row = LinearLayout(this)
    row.orientation = LinearLayout.HORIZONTAL
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(4))
    row.layoutParams = lp
    options.forEachIndexed { i, label ->
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        val bg = GradientDrawable()
        if (i == selected) {
            bg.setColor(Color.parseColor("#178a4c"))
            b.setTextColor(Color.WHITE)
        } else {
            bg.setColor(Color.WHITE)
            b.setTextColor(Color.parseColor("#1a2b22"))
        }
        bg.setStroke(dp(1), Color.parseColor("#178a4c"))
        bg.cornerRadius = dp(8).toFloat()
        b.background = bg
        val llp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        llp.setMargins(if (i == 0) 0 else dp(4), 0, 0, 0)
        b.layoutParams = llp
        b.setOnClickListener { onPick(i) }
        row.addView(b)
    }
    return row
}

fun Context.errorBox(): TextView {
    val t = TextView(this)
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    t.setTextColor(Color.parseColor("#b3261e"))
    val bg = GradientDrawable()
    bg.setColor(Color.parseColor("#fdecea"))
    bg.cornerRadius = dp(8).toFloat()
    t.background = bg
    t.setPadding(dp(12), dp(10), dp(12), dp(10))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(8))
    t.layoutParams = lp
    t.visibility = View.GONE
    return t
}

fun Context.noticeBox(): TextView {
    val t = TextView(this)
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    t.setTextColor(Color.parseColor("#0f6b39"))
    val bg = GradientDrawable()
    bg.setColor(Color.parseColor("#e6f4ec"))
    bg.cornerRadius = dp(8).toFloat()
    t.background = bg
    t.setPadding(dp(12), dp(10), dp(12), dp(10))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(8))
    t.layoutParams = lp
    t.visibility = View.GONE
    return t
}

fun TextView.showError(msg: String) {
    text = msg
    visibility = View.VISIBLE
}

fun TextView.showNotice(msg: String) {
    text = msg
    visibility = View.VISIBLE
}

fun TextView.hideBox() {
    visibility = View.GONE
}

fun Context.scrollOf(content: View): ScrollView {
    val s = ScrollView(this)
    s.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    s.addView(content)
    return s
}

fun Context.column(): LinearLayout {
    val c = LinearLayout(this)
    c.orientation = LinearLayout.VERTICAL
    val p = dp(16)
    c.setPadding(p, p, p, p)
    c.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    return c
}

fun Context.row(): LinearLayout {
    val r = LinearLayout(this)
    r.orientation = LinearLayout.HORIZONTAL
    r.gravity = Gravity.CENTER_VERTICAL
    r.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    return r
}

fun Activity.setEnabledRecursive(v: View, enabled: Boolean) {
    v.isEnabled = enabled
    if (v is ViewGroup) {
        for (i in 0 until v.childCount) setEnabledRecursive(v.getChildAt(i), enabled)
    }
}
