package com.weightlossgroupchallenge.app

import android.view.View

/** Set a new password, after arriving from a password-reset link (B1).
 * The recovery session is already established when this screen shows;
 * submitting just sets the new password on that session. */
class ResetPasswordScreen(private val act: MainActivity) : Screen {
    private var root: View? = null

    override fun view(): View {
        if (root != null) return root!!
        val col = act.column()
        val card = act.card()
        col.addView(card)
        card.addView(act.title("Set a new password", 18f))
        card.addView(act.sub("You came here from a password-reset link. Choose a new password."))
        val err = act.errorBox()
        val notice = act.noticeBox()
        card.addView(err)
        card.addView(notice)
        card.addView(act.label("New password"))
        val pwInput = act.input("At least 6 characters", android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
        pwInput.setAutofillHints("newPassword")
        card.addView(pwInput)
        card.addView(act.label("Confirm new password"))
        val pwConfirmInput = act.input("Repeat the new password", android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
        pwConfirmInput.setAutofillHints("newPassword")
        card.addView(pwConfirmInput)
        val submit = act.primaryBtn("Set new password") {}
        card.addView(submit)
        val submitLabel = "Set new password"
        submit.setOnClickListener {
            val p1 = pwInput.text.toString()
            val p2 = pwConfirmInput.text.toString()
            if (p1.length < 6) {
                err.showError("Password must be at least 6 characters.")
                return@setOnClickListener
            }
            if (p1 != p2) {
                err.showError("Passwords do not match.")
                return@setOnClickListener
            }
            err.hideBox()
            notice.hideBox()
            submit.isEnabled = false
            submit.text = "Saving…"
            bg {
                when (val r = act.supa.updatePassword(p1)) {
                    is Res.Ok -> ui {
                        submit.isEnabled = true
                        submit.text = submitLabel
                        act.loadProfileThen { act.replaceAll(GroupsScreen(act)) }
                    }
                    is Res.Err -> ui {
                        submit.isEnabled = true
                        submit.text = submitLabel
                        err.showError(r.msg)
                    }
                }
            }
        }
        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    override fun onShow() {}

    override fun refreshDisplay() {
        root = null
    }
}
