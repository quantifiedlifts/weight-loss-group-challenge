package com.weightlossgroupchallenge.app

import android.text.InputType
import android.view.View

/** Sign in / Create account / Reset password. Email + password only, no social login (plan §10). */
class AuthScreen(private val act: MainActivity, startMode: String = "signin") : Screen {
    private var mode = startMode // signin | signup | forgot
    private var root: View? = null

    override fun view(): View {
        if (root != null) return root!!
        val col = act.column()
        val card = act.card()
        col.addView(card)

        val title = act.title("Sign in")
        val err = act.errorBox()
        val notice = act.noticeBox()
        val nameLabel = act.label("Display name")
        val nameInput = act.input("How the group sees you")
        nameInput.setAutofillHints(View.AUTOFILL_HINT_NAME)
        val emailLabel = act.label("Email")
        val emailInput = act.input("you@example.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        emailInput.setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS)
        val passLabel = act.label("Password")
        val passInput = act.input("At least 6 characters", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        passInput.setAutofillHints(View.AUTOFILL_HINT_PASSWORD)
        val submit = act.primaryBtn("Sign in") {}
        val switchRow = act.row()
        val switchSignUp = act.linkBtn("Create an account") {}
        val switchSep = act.sub("·", 15f)
        switchSep.layoutParams = android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val switchForgot = act.linkBtn("Forgot password?") {}
        val switchSignIn = act.linkBtn("Already have an account? Sign in") {}
        val backToSignIn = act.linkBtn("Back to sign in") {}

        fun refresh() {
            title.text = when (mode) {
                "signup" -> "Create account"
                "forgot" -> "Reset password"
                else -> "Sign in"
            }
            nameLabel.visibility = if (mode == "signup") View.VISIBLE else View.GONE
            nameInput.visibility = if (mode == "signup") View.VISIBLE else View.GONE
            passLabel.visibility = if (mode == "forgot") View.GONE else View.VISIBLE
            passInput.visibility = if (mode == "forgot") View.GONE else View.VISIBLE
            submit.text = when (mode) {
                "signup" -> "Create account"
                "forgot" -> "Send reset email"
                else -> "Sign in"
            }
            switchRow.removeAllViews()
            when (mode) {
                "signin" -> {
                    switchRow.addView(switchSignUp)
                    switchRow.addView(switchSep)
                    switchRow.addView(switchForgot)
                }
                "signup" -> switchRow.addView(switchSignIn)
                "forgot" -> switchRow.addView(backToSignIn)
            }
            err.hideBox()
            notice.hideBox()
        }

        fun submitDone() {
            submit.isEnabled = true
            submit.text = when (mode) {
                "signup" -> "Create account"
                "forgot" -> "Send reset email"
                else -> "Sign in"
            }
        }

        switchSignUp.setOnClickListener { mode = "signup"; refresh() }
        switchForgot.setOnClickListener { mode = "forgot"; refresh() }
        switchSignIn.setOnClickListener { mode = "signin"; refresh() }
        backToSignIn.setOnClickListener { mode = "signin"; refresh() }

        submit.setOnClickListener {
            val email = emailInput.text.toString().trim()
            val pass = passInput.text.toString()
            val name = nameInput.text.toString().trim()
            // Validation order matches the web: name -> email -> password.
            if (mode == "signup" && name.isBlank()) {
                err.showError("Enter a display name.")
                return@setOnClickListener
            }
            if (email.isBlank() || !email.contains("@")) {
                err.showError("Enter a valid email address.")
                return@setOnClickListener
            }
            if (mode != "forgot" && pass.length < 6) {
                err.showError("Password must be at least 6 characters.")
                return@setOnClickListener
            }
            err.hideBox()
            notice.hideBox()
            submit.isEnabled = false
            submit.text = "Please wait…"
            bg {
                when (mode) {
                    "signup" -> {
                        when (val r = act.supa.signUp(email, pass, name)) {
                            is Res.Ok -> ui {
                                submitDone()
                                when (r.v) {
                                    "signed-in" -> act.loadProfileThen { act.replaceAll(GroupsScreen(act)) }
                                    "exists" -> {
                                        // Email already has an account: try signing in with
                                        // the password just typed, so the user goes straight
                                        // in instead of tapping around the auth screens.
                                        bg {
                                            when (act.supa.signIn(email, pass)) {
                                                is Res.Ok -> ui {
                                                    act.loadProfileThen { act.replaceAll(GroupsScreen(act)) }
                                                }
                                                is Res.Err -> ui {
                                                    mode = "signin"
                                                    passInput.setText("")
                                                    refresh()
                                                    err.showError("That email already has an account — sign in below.")
                                                }
                                            }
                                        }
                                    }
                                    else -> {
                                        // Genuinely new account: flip to sign-in so the
                                        // user isn't left on the create form. Email stays
                                        // filled in.
                                        mode = "signin"
                                        passInput.setText("")
                                        refresh()
                                        notice.showNotice("Account created. Check your email to confirm, then sign in below. Your email is confirmed even if the confirmation link page does not load.")
                                    }
                                }
                            }
                            is Res.Err -> ui { submitDone(); err.showError(r.msg) }
                        }
                    }
                    "forgot" -> {
                        when (val r = act.supa.resetPassword(email)) {
                            is Res.Ok -> ui { submitDone(); notice.showNotice("Check your email for a password reset link.") }
                            is Res.Err -> ui {
                                submitDone()
                                val m = r.msg
                                if (m.contains("rate", ignoreCase = true) || m.contains("too many", ignoreCase = true) || m.contains("exceeded", ignoreCase = true)) {
                                    err.showError("Supabase can only send a couple of reset emails per hour — wait about 30 minutes and try again.")
                                } else {
                                    err.showError(m)
                                }
                            }
                        }
                    }
                    else -> {
                        when (val r = act.supa.signIn(email, pass)) {
                            is Res.Ok -> ui {
                                submitDone()
                                act.loadProfileThen { act.replaceAll(GroupsScreen(act)) }
                            }
                            is Res.Err -> ui { submitDone(); err.showError(r.msg) }
                        }
                    }
                }
            }
        }

        card.addView(title)
        card.addView(act.sub("Free. No subscription, no account beyond this one."))
        card.addView(err)
        card.addView(notice)
        card.addView(nameLabel)
        card.addView(nameInput)
        card.addView(emailLabel)
        card.addView(emailInput)
        card.addView(passLabel)
        card.addView(passInput)
        card.addView(submit)
        card.addView(switchRow)
        card.addView(act.secondaryBtn("Look around first — try the demo") { act.push(DemoGroupScreen(act)) })
        refresh()

        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    override fun onShow() {}

    override fun refreshDisplay() {
        root = null
    }
}
