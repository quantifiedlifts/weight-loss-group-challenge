package com.weightlossgroupchallenge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** A screen in the app. view() builds the root view once; onShow() reloads data each time it appears.
 * refreshDisplay() drops the cached root so the next view() rebuilds with
 * the current text-size/theme settings (display apply, no recreate). */
interface Screen {
    fun view(): View
    fun onShow()
    fun refreshDisplay() {}
}

/**
 * Single-activity host. Screens push/pop on a stack; the header shows
 * Profile / Sign out while signed in. Deep links to /join/<token> open
 * the invite screen.
 */
class MainActivity : Activity() {
    lateinit var supa: Supa
    lateinit var api: Api
    var profile: Profile? = null
    var pendingJoinToken: String? = null
    // Password-recovery deep link (B1/B2): tokens/code from a reset link.
    var pendingRecovery: Boolean = false
    private var pendingRecoveryCode: String? = null
    private var pendingRecoveryTokens: Pair<String, String?>? = null
    // Display settings generation: screens rebuilt when this changes.
    var displayVersion = 0
        private set
    private val screenDisplayVersion = HashMap<Screen, Int>()

    private lateinit var container: FrameLayout
    private lateinit var rootLayout: LinearLayout
    private lateinit var headerProfile: TextView
    private lateinit var headerSignOut: TextView
    private lateinit var headerBar: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var headerGear: TextView
    private lateinit var headerLogo: android.widget.ImageView
    private val stack = ArrayDeque<Screen>()

    // Photo picker: one pending callback at a time (profile avatar).
    private var pickImageCallback: ((android.net.Uri?) -> Unit)? = null

    fun pickImage(cb: (android.net.Uri?) -> Unit) {
        pickImageCallback = cb
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        startActivityForResult(Intent.createChooser(intent, "Choose photo"), 9001)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 9001) {
            val cb = pickImageCallback
            pickImageCallback = null
            cb?.invoke(if (resultCode == Activity.RESULT_OK) data?.data else null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Display.load(this)
        supa = Supa(this)
        api = Api(supa)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Theme.bg)
        rootLayout = root
        root.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        // Edge-to-edge (targetSdk 36): the status bar overlays the top of
        // the window, so pad the root below it — otherwise the header
        // title runs into the phone clock.
        root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets.consumeSystemWindowInsets()
        }

        headerBar = LinearLayout(this)
        headerBar.orientation = LinearLayout.HORIZONTAL
        headerBar.gravity = Gravity.CENTER_VERTICAL
        headerBar.setBackgroundColor(Theme.surface)
        val hp = dp(12)
        headerBar.setPadding(hp, dp(10), hp, dp(10))
        headerBar.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val logo = android.widget.ImageView(this)
        headerLogo = logo
        logo.setImageResource(R.drawable.header_logo)
        logo.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        logo.adjustViewBounds = true
        // Same trophy/scale crop as the launcher icon (v1.0.11); its own
        // dark background + rounded-corner transparency read cleanly on
        // both light and dark headers, like the web header logo.
        val llp = LinearLayout.LayoutParams(dp(44), dp(44))
        llp.rightMargin = dp(8)
        logo.layoutParams = llp
        headerBar.addView(logo)

        val title = TextView(this)
        headerTitle = title
        title.text = twoToneTitle()
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(18f))
        title.setTypeface(null, android.graphics.Typeface.BOLD)
        val tlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        title.layoutParams = tlp
        // Header title/logo tap goes home to My Groups (pop to root).
        logo.setOnClickListener { popToRoot() }
        title.setOnClickListener { popToRoot() }
        headerBar.addView(title)

        // Display settings live in the header gear menu (device-local).
        val gear = TextView(this)
        headerGear = gear
        gear.text = "\u2699\uFE0F"
        gear.contentDescription = "Display settings"
        gear.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(20f))
        gear.setTextColor(Theme.text)
        gear.setPadding(dp(8), dp(4), dp(8), dp(4))
        gear.setOnClickListener { showDisplaySettings() }
        headerBar.addView(gear)

        headerProfile = TextView(this)
        headerProfile.text = "Profile"
        headerProfile.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(15f))
        headerProfile.setTextColor(Theme.accent)
        headerProfile.setTypeface(null, android.graphics.Typeface.BOLD)
        headerProfile.setPadding(dp(8), dp(4), dp(8), dp(4))
        headerProfile.setOnClickListener {
            // No-op when Profile is already the current screen — don't
            // stack a second Profile on top of itself.
            if (stack.last() !is ProfileScreen) push(ProfileScreen(this))
        }
        headerBar.addView(headerProfile)

        headerSignOut = TextView(this)
        headerSignOut.text = "Sign out"
        headerSignOut.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(15f))
        headerSignOut.setTextColor(Theme.accent)
        headerSignOut.setPadding(dp(8), dp(4), dp(4), dp(4))
        headerSignOut.setOnClickListener {
            bg {
                supa.signOut()
                profile = null
                ui { replaceAll(AuthScreen(this)) }
            }
        }
        headerBar.addView(headerSignOut)

        root.addView(headerBar)

        container = FrameLayout(this)
        container.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        root.addView(container)

        setContentView(root)

        // "Loading…" while the session bootstrap runs (G3), not a blank area.
        val bootLoading = TextView(this)
        bootLoading.text = "Loading…"
        bootLoading.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(16f))
        bootLoading.setTextColor(Theme.muted)
        bootLoading.setPadding(dp(16), dp(16), dp(16), dp(16))
        container.addView(bootLoading)

        handleIntent(intent)
        bootstrap()
    }

    /** Display settings dialog: text size + light/dark theme (device-local). */
    private fun showDisplaySettings() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val p = dp(16)
        col.setPadding(p, p, p, p)
        col.addView(label("Text size"))
        val sizes = listOf("Normal", "Large", "Extra large")
        val scales = listOf(1f, 1.15f, 1.3f)
        val curScale = scales.indexOf(Display.fontScale).let { if (it < 0) 0 else it }
        col.addView(segmented(sizes, curScale) { i ->
            Display.save(this, scales[i], Display.dark)
            applyDisplayChange()
        })
        col.addView(label("Theme"))
        col.addView(segmented(listOf("Light", "Dark"), if (Display.dark) 1 else 0) { i ->
            Display.save(this, Display.fontScale, i == 1)
            applyDisplayChange()
        })
        AlertDialog.Builder(this)
            .setTitle("Display")
            .setView(col)
            .setNegativeButton("Close", null)
            .show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
        if (pendingRecovery) {
            routeRecovery()
            return
        }
        // If we are already signed in and a join link arrived, open it now.
        val token = pendingJoinToken
        if (token != null && supa.signedIn) {
            pendingJoinToken = null
            push(JoinScreen(this, token))
        }
    }

    private fun handleIntent(intent: Intent?) {
        val data: Uri? = intent?.data
        if (data == null) return
        if (data.pathSegments.size >= 2 && data.pathSegments[0] == "join") {
            pendingJoinToken = data.pathSegments[1]
            return
        }
        // Password-recovery callback: /reset-password?code=... (PKCE) or
        // /reset-password#access_token=...&refresh_token=...&type=recovery.
        if (data.pathSegments.isNotEmpty() && data.pathSegments[0] == "reset-password") {
            val code = data.getQueryParameter("code")
            if (!code.isNullOrBlank()) {
                pendingRecovery = true
                pendingRecoveryCode = code
                return
            }
            val frag = data.fragment
            if (!frag.isNullOrBlank()) {
                val params = frag.split("&").mapNotNull {
                    val kv = it.split("=", limit = 2)
                    if (kv.size == 2) kv[0] to kv[1] else null
                }.toMap()
                val at = params["access_token"]
                if (!at.isNullOrBlank() && params["type"] == "recovery") {
                    pendingRecovery = true
                    pendingRecoveryTokens = Pair(at, params["refresh_token"])
                }
            }
        }
    }

    /** Two-tone header title: "Weight Loss" in text colour, "Group Challenge" in accent green. */
    private fun twoToneTitle(): CharSequence {
        val sb = android.text.SpannableStringBuilder("Weight Loss Group Challenge")
        sb.setSpan(
            android.text.style.ForegroundColorSpan(Theme.text), 0, 11,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        sb.setSpan(
            android.text.style.ForegroundColorSpan(Theme.accent), 12, sb.length,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return sb
    }

    /** Re-render the header with the current theme/text size. */
    private fun refreshHeader() {
        // The activity root/container background was only set in onCreate,
        // so after an in-place theme switch the area outside cards kept
        // the old theme's colour (white band in dark theme, dark band in
        // light theme) with unreadable headings on it. Re-apply it here —
        // refreshHeader runs on every render and on every display change.
        if (::rootLayout.isInitialized) rootLayout.setBackgroundColor(Theme.bg)
        if (::container.isInitialized) container.setBackgroundColor(Theme.bg)
        headerBar.setBackgroundColor(Theme.surface)
        headerTitle.text = twoToneTitle()
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(18f))
        headerGear.setTextColor(Theme.text)
        headerGear.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(20f))
        headerLogo.layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).also { it.rightMargin = dp(8) }
        headerProfile.setTextColor(Theme.accent)
        headerSignOut.setTextColor(Theme.accent)
    }

    /** Apply a display change in place: bump the generation (screens
     * rebuild on next render) and re-render now — no activity restart. */
    fun applyDisplayChange() {
        displayVersion++
        refreshHeader()
        render()
    }

    /** Route a pending password-recovery link: establish the recovery
     * session, then show the set-a-new-password screen. */
    private fun routeRecovery() {
        val code = pendingRecoveryCode
        val tokens = pendingRecoveryTokens
        pendingRecovery = false
        pendingRecoveryCode = null
        pendingRecoveryTokens = null
        if (tokens != null) {
            if (supa.setRecoverySession(tokens.first, tokens.second)) {
                // Reset screen sits on top of sign-in so system back
                // returns there instead of closing the app.
                replaceAll(AuthScreen(this))
                push(ResetPasswordScreen(this))
            } else {
                toast("That reset link could not be used — request a new reset email.")
                replaceAll(AuthScreen(this))
            }
            return
        }
        if (code != null) {
            bg {
                when (supa.exchangeRecoveryCode(code)) {
                    is Res.Ok -> ui { replaceAll(AuthScreen(this)); push(ResetPasswordScreen(this)) }
                    is Res.Err -> ui {
                        toast("That reset link could not be used — request a new reset email.")
                        replaceAll(AuthScreen(this))
                    }
                }
            }
            return
        }
        replaceAll(AuthScreen(this))
    }

    private fun bootstrap() {
        if (pendingRecovery) {
            routeRecovery()
            return
        }
        if (!supa.signedIn) {
            val token = pendingJoinToken
            pendingJoinToken = null
            // Sign-in stays underneath so system back from the invite
            // returns there instead of closing the app.
            replaceAll(AuthScreen(this))
            if (token != null) push(JoinScreen(this, token))
            return
        }
        // Try to refresh the session, then load the profile.
        // OFFLINE keeps the saved login: fall through to Groups — the profile
        // load surfaces the retry-able error instead of forcing a sign-in.
        bg {
            val auth = supa.ensureAuth()
            ui {
                if (auth == AuthCheck.SIGNED_OUT) {
                    replaceAll(AuthScreen(this))
                    return@ui
                }
                loadProfileThen {
                    val token = pendingJoinToken
                    pendingJoinToken = null
                    // My Groups stays underneath so system back from the
                    // invite returns there instead of closing the app.
                    replaceAll(GroupsScreen(this))
                    if (token != null) push(JoinScreen(this, token))
                }
            }
        }
    }

    fun loadProfileThen(done: () -> Unit) {
        bg {
            when (val r = api.getProfile()) {
                is Res.Ok -> {
                    profile = r.v
                    ui { done() }
                }
                is Res.Err -> ui {
                    toast("Could not load your profile: ${r.msg}")
                    done()
                }
            }
        }
    }

    fun setHeaderSignedIn(signedIn: Boolean) {
        headerBar.visibility = View.VISIBLE
        headerProfile.visibility = if (signedIn) View.VISIBLE else View.GONE
        headerSignOut.visibility = if (signedIn) View.VISIBLE else View.GONE
    }

    fun push(s: Screen) {
        stack.addLast(s)
        render()
    }

    fun pop() {
        if (stack.size > 1) {
            stack.removeLast()
            render()
        }
    }

    /** Pop back to the root screen (My Groups when signed in). */
    fun popToRoot() {
        while (stack.size > 1) stack.removeLast()
        render()
    }

    fun replaceAll(s: Screen) {
        stack.clear()
        stack.addLast(s)
        render()
    }

    private fun render() {
        val s = stack.last()
        if (screenDisplayVersion[s] != displayVersion) {
            s.refreshDisplay()
            screenDisplayVersion[s] = displayVersion
        }
        setHeaderSignedIn(supa.signedIn)
        refreshHeader()
        container.removeAllViews()
        container.addView(s.view())
        s.onShow()
    }

    override fun onBackPressed() {
        if (stack.size > 1) pop() else super.onBackPressed()
    }
}
