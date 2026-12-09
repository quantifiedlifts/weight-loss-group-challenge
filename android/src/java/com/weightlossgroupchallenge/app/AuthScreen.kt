package com.weightlossgroupchallenge.app

import android.text.InputType
import android.view.View

/** Sign in / Create account / Reset password. Email + password only, no social login (plan §10). */
class AuthScreen(private val act: MainActivity) : Screen {
    private var mode = "signin" // signin | signup | forgot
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
        val emailLabel = act.label("Email")
        val emailInput = act.input("you@example.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val passLabel = act.label("Password")
        val passInput = act.input("At least 6 characters", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val submit = act.primaryBtn("Sign in") {}
        val switchRow = act.row()
        val switchSignUp = act.linkBtn("Create an account") {}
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
                    switchRow.addView(switchForgot)
                }
                "signup" -> switchRow.addView(switchSignIn)
                "forgot" -> switchRow.addView(backToSignIn)
            }
            err.hideBox()
            notice.hideBox()
        }

        switchSignUp.setOnClickListener { mode = "signup"; refresh() }
        switchForgot.setOnClickListener { mode = "forgot"; refresh() }
        switchSignIn.setOnClickListener { mode = "signin"; refresh() }
        backToSignIn.setOnClickListener { mode = "signin"; refresh() }

        submit.setOnClickListener {
            val email = emailInput.text.toString().trim()
            val pass = passInput.text.toString()
            val name = nameInput.text.toString().trim()
            if (email.isBlank() || !email.contains("@")) {
                err.showError("Enter a valid email address.")
                return@setOnClickListener
            }
            if (mode != "forgot" && pass.length < 6) {
                err.showError("Password must be at least 6 characters.")
                return@setOnClickListener
            }
            if (mode == "signup" && name.isBlank()) {
                err.showError("Enter a display name.")
                return@setOnClickListener
            }
            err.hideBox()
            notice.hideBox()
            submit.isEnabled = false
            bg {
                when (mode) {
                    "signup" -> {
                        when (val r = act.supa.signUp(email, pass, name)) {
                            is Res.Ok -> ui {
                                submit.isEnabled = true
                                if (r.v == "signed-in") {
                                    act.loadProfileThen { act.replaceAll(GroupsScreen(act)) }
                                } else {
                                    notice.showNotice("Account created. Check your email to confirm, then come back here and sign in. Your email is confirmed even if the confirmation link page does not load.")
                                }
                            }
                            is Res.Err -> ui { submit.isEnabled = true; err.showError(r.msg) }
                        }
                    }
                    "forgot" -> {
                        when (val r = act.supa.resetPassword(email)) {
                            is Res.Ok -> ui { submit.isEnabled = true; notice.showNotice("Check your email for a password reset link.") }
                            is Res.Err -> ui { submit.isEnabled = true; err.showError(r.msg) }
                        }
                    }
                    else -> {
                        when (val r = act.supa.signIn(email, pass)) {
                            is Res.Ok -> ui {
                                submit.isEnabled = true
                                act.loadProfileThen { act.replaceAll(GroupsScreen(act)) }
                            }
                            is Res.Err -> ui { submit.isEnabled = true; err.showError(r.msg) }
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
        refresh()

        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    override fun onShow() {}
}
