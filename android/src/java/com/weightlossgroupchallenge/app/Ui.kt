package com.weightlossgroupchallenge.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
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
import java.time.LocalDate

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
    bg.setColor(Theme.surface)
    bg.cornerRadius = dp(14).toFloat()
    bg.setStroke(dp(1), Theme.border)
    c.background = bg
    c.elevation = dp(2).toFloat()
    val p = dp(18)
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
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(sizeSp))
    t.setTypeface(null, Typeface.BOLD)
    t.setTextColor(Theme.text)
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(6))
    t.layoutParams = lp
    return t
}

fun Context.sub(text: String, sizeSp: Float = 14f): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(sizeSp))
    t.setTextColor(Theme.muted)
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(8))
    t.layoutParams = lp
    return t
}

fun Context.body(text: String, sizeSp: Float = 15f, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(sizeSp))
    if (bold) t.setTypeface(null, Typeface.BOLD)
    t.setTextColor(Theme.text)
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(6))
    t.layoutParams = lp
    return t
}

fun Context.label(text: String): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(14f))
    t.setTypeface(null, Typeface.BOLD)
    t.setTextColor(Theme.text)
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, dp(10), 0, dp(4))
    t.layoutParams = lp
    return t
}

fun Context.input(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText {
    val e = EditText(this)
    e.hint = hint
    e.inputType = inputType
    e.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(16f))
    e.setTextColor(Theme.text)
    e.setHintTextColor(Theme.hint)
    val bg = GradientDrawable()
    bg.setColor(Theme.surface)
    bg.cornerRadius = dp(8).toFloat()
    bg.setStroke(dp(1), Theme.border)
    e.background = bg
    val p = dp(12)
    e.setPadding(p, p, p, p)
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(4))
    e.layoutParams = lp
    return e
}

/** Date field: looks exactly like a text input, but tapping it opens a
 * native DatePickerDialog — the user never types a date or a dash, so a
 * number keyboard can never strand them without one. The text is always
 * YYYY-MM-DD, so existing validation keeps working as a backstop.
 * Prefills [initialIso] as real text (not a hint) so untouched fields
 * still read back their value. A blank initial opens the picker on today. */
fun Context.dateInput(initialIso: String): EditText {
    val e = input("")
    if (initialIso.isNotBlank()) e.setText(initialIso)
    e.isFocusable = false
    e.isFocusableInTouchMode = false
    e.isClickable = true
    e.isLongClickable = false
    e.setOnClickListener {
        val cur = try {
            parseISODate(e.text.toString().trim())
        } catch (ex: Exception) {
            LocalDate.now()
        }
        DatePickerDialog(
            this,
            { _, y, m, d -> e.setText(toISODate(LocalDate.of(y, m + 1, d))) },
            cur.year, cur.monthValue - 1, cur.dayOfMonth
        ).show()
    }
    return e
}

fun Context.primaryBtn(text: String, onClick: () -> Unit): Button {
    val b = Button(this)
    b.text = text
    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(16f))
    b.setTypeface(null, Typeface.BOLD)
    b.setTextColor(Color.WHITE)
    b.isAllCaps = false
    val bg = GradientDrawable()
    bg.setColor(Theme.accent)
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
    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(15f))
    b.setTextColor(Theme.accent)
    b.isAllCaps = false
    val bg = GradientDrawable()
    bg.setColor(Theme.surface)
    bg.cornerRadius = dp(10).toFloat()
    bg.setStroke(dp(1), Theme.accent)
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
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(15f))
    t.setTextColor(Theme.accent)
    t.setTypeface(null, Typeface.BOLD)
    t.setPadding(dp(4), dp(8), dp(4), dp(8))
    t.setOnClickListener { onClick() }
    return t
}

fun Context.badge(text: String, accent: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(12f))
    t.setTypeface(null, Typeface.BOLD)
    val bg = GradientDrawable()
    bg.setColor(if (accent) Theme.accentSoft else Theme.raised)
    bg.cornerRadius = dp(12).toFloat()
    t.background = bg
    t.setTextColor(if (accent) Theme.accentText else Theme.muted)
    t.setPadding(dp(8), dp(3), dp(8), dp(3))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, dp(6), dp(4))
    t.layoutParams = lp
    return t
}

/** Avatar: photo if avatarUrl is set, otherwise initials in a coloured circle. */
private val AVATAR_COLORS = intArrayOf(
    0xFF178A4C.toInt(), 0xFF2E7D6B.toInt(), 0xFF5B7FA6.toInt(),
    0xFF7A5EA8.toInt(), 0xFFA86A3C.toInt(), 0xFF8A5A7A.toInt()
)

fun avatarInitials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return "?"
    if (parts.size == 1) return parts[0].take(2).uppercase()
    return (parts[0][0].toString() + parts[1][0].toString()).uppercase()
}

fun avatarColor(name: String): Int {
    // Unsigned 32-bit hash, exactly like the web (h = (h*31 + code) >>> 0):
    // keep all 32 bits — masking bit 31 off changes the colour for names
    // whose hash has the top bit set (e.g. "Matt Bennett").
    var h = 0
    for (ch in name) h = h * 31 + ch.code
    val idx = ((h.toLong() and 0xFFFFFFFFL) % AVATAR_COLORS.size).toInt()
    return AVATAR_COLORS[idx]
}

private val avatarBitmapCache = HashMap<String, android.graphics.Bitmap>()

/** Circle avatar view. Loads the photo in the background; initials show until then (or forever, when no photo). */
fun Context.avatarView(name: String, avatarUrl: String?, sizeDp: Int): android.widget.FrameLayout {
    val size = dp(sizeDp)
    val frame = android.widget.FrameLayout(this)
    frame.layoutParams = LinearLayout.LayoutParams(size, size)
    // roundedBg takes raw px, not dp: half the px size is a full circle.
    val bg = roundedBg(avatarColor(name), size / 2)
    frame.background = bg
    val initialsTv = TextView(this)
    initialsTv.text = avatarInitials(name)
    initialsTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(sizeDp * 0.38f))
    initialsTv.setTypeface(null, Typeface.BOLD)
    initialsTv.setTextColor(Color.WHITE)
    initialsTv.gravity = Gravity.CENTER
    initialsTv.layoutParams = android.widget.FrameLayout.LayoutParams(size, size)
    frame.addView(initialsTv)
    if (!avatarUrl.isNullOrBlank()) {
        val cached = avatarBitmapCache[avatarUrl]
        val img = android.widget.ImageView(this)
        img.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        img.background = roundedBg(avatarColor(name), size / 2)
        img.clipToOutline = true
        img.layoutParams = android.widget.FrameLayout.LayoutParams(size, size)
        frame.addView(img)
        if (cached != null) {
            img.setImageBitmap(cached)
            initialsTv.visibility = View.GONE
        } else {
            bg {
                try {
                    val bmp = android.graphics.BitmapFactory.decodeStream(java.net.URL(avatarUrl).openStream())
                    if (bmp != null) {
                        avatarBitmapCache[avatarUrl] = bmp
                        ui { img.setImageBitmap(bmp); initialsTv.visibility = View.GONE }
                    }
                } catch (e: Exception) {
                    // Photo failed to load — initials stay. Never crash a row over it.
                }
            }
        }
    }
    return frame
}

/** Downscale a picked photo to a 256px JPEG byte array (~10–30 KB). */
fun downscaleAvatar(ctx: Context, uri: android.net.Uri): ByteArray? {
    return try {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, bounds)
        }
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxDim / sample > 512) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = ctx.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        val scale = minOf(1f, 256f / maxOf(bmp.width, bmp.height).toFloat())
        val scaled = if (scale < 1f) {
            android.graphics.Bitmap.createScaledBitmap(
                bmp, (bmp.width * scale).toInt().coerceAtLeast(1),
                (bmp.height * scale).toInt().coerceAtLeast(1), true
            )
        } else bmp
        val out = java.io.ByteArrayOutputStream()
        scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
        out.toByteArray()
    } catch (e: Exception) {
        null
    }
}

/** A row of toggle buttons (segmented control). Returns the layout; selection handled by caller.
 * Buttons restyle on every tap (selected = accent fill, others = surface). */
fun Context.segmented(options: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {    val row = LinearLayout(this)
    row.orientation = LinearLayout.HORIZONTAL
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.setMargins(0, 0, 0, dp(4))
    row.layoutParams = lp
    val buttons = ArrayList<Button>()
    fun restyle(sel: Int) {
        buttons.forEachIndexed { i, b ->
            val bg = GradientDrawable()
            if (i == sel) {
                bg.setColor(Theme.accent)
                b.setTextColor(Color.WHITE)
            } else {
                bg.setColor(Theme.surface)
                b.setTextColor(Theme.text)
            }
            bg.setStroke(dp(1), Theme.accent)
            bg.cornerRadius = dp(8).toFloat()
            b.background = bg
        }
    }
    options.forEachIndexed { i, label ->
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(14f))
        val llp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        llp.setMargins(if (i == 0) 0 else dp(4), 0, 0, 0)
        b.layoutParams = llp
        b.setOnClickListener { restyle(i); onPick(i) }
        buttons.add(b)
        row.addView(b)
    }
    restyle(selected)
    return row
}

fun Context.errorBox(): TextView {
    val t = TextView(this)
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(14f))
    t.setTextColor(Theme.errorText)
    val bg = GradientDrawable()
    bg.setColor(Theme.errorBg)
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
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(14f))
    t.setTextColor(Theme.accentText)
    val bg = GradientDrawable()
    bg.setColor(Theme.accentSoft)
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
    // Paint the theme background here too: the ScrollView is every
    // screen's root, and it is rebuilt on a theme change — so each screen
    // carries the right background even if the activity root is stale.
    s.setBackgroundColor(Theme.bg)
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

/** ---- Visual polish helpers (v1.0.9) ---- */

/** One stat tile: big value + small label, on a raised rounded box.
 * Caller places it in a row with layout weight 1. */
fun Context.statTile(value: String, label: String): LinearLayout {
    val tile = LinearLayout(this)
    tile.orientation = LinearLayout.VERTICAL
    val bg = GradientDrawable()
    bg.setColor(Theme.raised)
    bg.cornerRadius = dp(10).toFloat()
    bg.setStroke(dp(1), Theme.border)
    tile.background = bg
    val p = dp(12)
    tile.setPadding(p, p, p, p)
    val v = TextView(this)
    v.text = value
    v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(20f))
    v.setTypeface(null, Typeface.BOLD)
    v.setTextColor(Theme.text)
    tile.addView(v)
    val l = TextView(this)
    l.text = label
    l.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(12f))
    l.setTextColor(Theme.muted)
    tile.addView(l)
    return tile
}

/** One hero stat: big value + small label, no box (sits on the card). */
fun Context.heroStat(value: String, label: String, accent: Boolean = false): LinearLayout {
    val s = LinearLayout(this)
    s.orientation = LinearLayout.VERTICAL
    val v = TextView(this)
    v.text = value
    v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(26f))
    v.setTypeface(null, Typeface.BOLD)
    v.setTextColor(if (accent) Theme.accent else Theme.text)
    s.addView(v)
    val l = TextView(this)
    l.text = label
    l.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(12f))
    l.setTextColor(Theme.muted)
    s.addView(l)
    return s
}

/** Goal / measurement progress bar: rounded track + fill.
 * Width is set once the track is laid out. fromRight anchors the fill
 * to the right edge (used for a measurement that grew — red, other way). */
fun Context.progressBar(progress: Float, heightDp: Int = 10, fillColor: Int = Theme.accent, fromRight: Boolean = false): View {
    val track = LinearLayout(this)
    track.orientation = LinearLayout.HORIZONTAL
    if (fromRight) track.gravity = Gravity.END
    val trackBg = GradientDrawable()
    trackBg.setColor(Theme.raised)
    trackBg.cornerRadius = dp(heightDp).toFloat()
    track.background = trackBg
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp))
    lp.setMargins(0, dp(2), 0, 0)
    track.layoutParams = lp
    val fill = View(this)
    val fillBg = GradientDrawable()
    fillBg.setColor(fillColor)
    fillBg.cornerRadius = dp(heightDp).toFloat()
    fill.background = fillBg
    fill.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
    track.addView(fill)
    val pct = progress.coerceIn(0f, 1f)
    track.post {
        val w = (track.width * pct).toInt()
        fill.layoutParams = LinearLayout.LayoutParams(w.coerceAtLeast(if (pct > 0f) dp(8) else 0), ViewGroup.LayoutParams.MATCH_PARENT)
        fill.requestLayout()
    }
    return track
}

/** Weight-over-time line chart: accent polyline + dots + faint area fill.
 * Points are display-unit weights, oldest first. Draws the max-value
 * label and the first/last date labels, like the web chart. */
class WeightChartView(ctx: Context) : View(ctx) {
    var points: List<Double> = emptyList()
        set(value) {
            field = value
            invalidate()
        }
    /** ISO dates (YYYY-MM-DD) matching [points], oldest first. */
    var dates: List<String> = emptyList()
        set(value) {
            field = value
            invalidate()
        }
    var unit: String = "lbs"

    private val density = resources.displayMetrics.density
    private fun dp(v: Int): Float = v * density

    private val linePaint = android.graphics.Paint().apply {
        color = Theme.accent
        strokeWidth = dp(3)
        style = android.graphics.Paint.Style.STROKE
        isAntiAlias = true
        strokeJoin = android.graphics.Paint.Join.ROUND
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
    private val dotPaint = android.graphics.Paint().apply {
        color = Theme.accent
        style = android.graphics.Paint.Style.FILL
        isAntiAlias = true
    }
    private val fillPaint = android.graphics.Paint().apply {
        color = Theme.accent
        alpha = 20
        style = android.graphics.Paint.Style.FILL
        isAntiAlias = true
    }
    private val labelPaint = android.graphics.Paint().apply {
        color = Theme.muted
        textSize = dp(11)
        isAntiAlias = true
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        if (points.size < 2) return
        val min = points.minOrNull() ?: return
        val max = points.maxOrNull() ?: return
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val lo = min - span * 0.15
        val hi = max + span * 0.15
        val padX = dp(8)
        val padTop = dp(20)
        val padBottom = dp(28)
        val w = width - 2 * padX
        val h = height - padTop - padBottom
        if (w <= 0 || h <= 0) return
        fun x(i: Int) = padX + w * i / (points.size - 1)
        fun y(v: Double) = padTop + h * (1 - (v - lo) / (hi - lo)).toFloat()
        val path = android.graphics.Path()
        points.forEachIndexed { i, v ->
            if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v))
        }
        val area = android.graphics.Path(path)
        area.lineTo(x(points.size - 1), padTop + h)
        area.lineTo(x(0), padTop + h)
        area.close()
        canvas.drawPath(area, fillPaint)
        canvas.drawPath(path, linePaint)
        points.forEachIndexed { i, v ->
            canvas.drawCircle(x(i), y(v), dp(if (points.size > 40) 2 else 3), dotPaint)
        }
        // Max-value label above the highest point, first/last dates below.
        canvas.drawText("${String.format("%.1f", max)} $unit", padX, y(max) - dp(6), labelPaint)
        if (dates.size == points.size && dates.isNotEmpty()) {
            val baseline = padTop + h + dp(18)
            canvas.drawText(formatDate(dates.first()), padX, baseline, labelPaint)
            val last = formatDate(dates.last())
            canvas.drawText(last, padX + w - labelPaint.measureText(last), baseline, labelPaint)
        }
    }
}
