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

/** A screen in the app. view() builds the root view once; onShow() reloads data each time it appears. */
interface Screen {
    fun view(): View
    fun onShow()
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

    private lateinit var container: FrameLayout
    private lateinit var headerProfile: TextView
    private lateinit var headerSignOut: TextView
    private lateinit var headerBar: LinearLayout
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
        logo.setImageResource(R.drawable.header_logo)
        logo.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        logo.adjustViewBounds = true
        // Same trophy/scale crop as the launcher icon (v1.0.11); its own
        // dark background + rounded-corner transparency read cleanly on
        // both light and dark headers, like the web header logo.
        val llp = LinearLayout.LayoutParams(dp(40), dp(40))
        llp.rightMargin = dp(8)
        logo.layoutParams = llp
        headerBar.addView(logo)

        val title = TextView(this)
        title.text = "Weight Loss Group Challenge"
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(18f))
        title.setTypeface(null, android.graphics.Typeface.BOLD)
        title.setTextColor(Theme.accent)
        val tlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        title.layoutParams = tlp
        // Header title/logo tap goes home to My Groups (pop to root).
        logo.setOnClickListener { popToRoot() }
        title.setOnClickListener { popToRoot() }
        headerBar.addView(title)

        // Display settings live in the header gear menu (device-local).
        val gear = TextView(this)
        gear.text = "⚙"
        gear.contentDescription = "Display settings"
        gear.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(20f))
        gear.setTextColor(Theme.accent)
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
            confirm("Sign out?", "You will need to sign in again to see your groups.") {
                bg {
                    supa.signOut()
                    profile = null
                    ui { replaceAll(AuthScreen(this)) }
                }
            }
        }
        headerBar.addView(headerSignOut)

        root.addView(headerBar)

        container = FrameLayout(this)
        container.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        root.addView(container)

        setContentView(root)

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
            recreate()
        })
        col.addView(label("Theme"))
        col.addView(segmented(listOf("Light", "Dark"), if (Display.dark) 1 else 0) { i ->
            Display.save(this, Display.fontScale, i == 1)
            recreate()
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
        // If we are already signed in and a join link arrived, open it now.
        val token = pendingJoinToken
        if (token != null && supa.signedIn) {
            pendingJoinToken = null
            push(JoinScreen(this, token))
        }
    }

    private fun handleIntent(intent: Intent?) {
        val data: Uri? = intent?.data
        if (data != null && data.pathSegments.size >= 2 && data.pathSegments[0] == "join") {
            pendingJoinToken = data.pathSegments[1]
        }
    }

    private fun bootstrap() {
        if (!supa.signedIn) {
            val token = pendingJoinToken
            pendingJoinToken = null
            if (token != null) replaceAll(JoinScreen(this, token))
            else replaceAll(AuthScreen(this))
            return
        }
        // Try to refresh the session, then load the profile.
        bg {
            val ok = supa.ensureAuth()
            ui {
                if (!ok) {
                    replaceAll(AuthScreen(this))
                    return@ui
                }
                loadProfileThen {
                    val token = pendingJoinToken
                    pendingJoinToken = null
                    if (token != null) replaceAll(JoinScreen(this, token))
                    else replaceAll(GroupsScreen(this))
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
        setHeaderSignedIn(supa.signedIn)
        container.removeAllViews()
        container.addView(s.view())
        s.onShow()
    }

    override fun onBackPressed() {
        if (stack.size > 1) pop() else super.onBackPressed()
    }
}
