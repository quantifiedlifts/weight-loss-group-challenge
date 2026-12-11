package com.weightlossgroupchallenge.app

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * /join/<token> (plan §6c): preview the group (name + member count),
 * then sign in/up if needed and join via join_group_by_token.
 * No public group list — the link grants membership to that group only.
 */
class JoinScreen(private val act: MainActivity, private val token: String) : Screen {
    private var root: View? = null
    private lateinit var col: LinearLayout
    private lateinit var err: TextView
    private lateinit var loading: TextView

    override fun view(): View {
        if (root != null) return root!!
        col = act.column()
        loading = act.sub("Loading invite…")
        col.addView(loading)
        err = act.errorBox()
        col.addView(err)
        val scroll = act.scrollOf(col)
        root = scroll
        return scroll
    }

    override fun onShow() = load()

    override fun refreshDisplay() {
        root = null
    }

    private fun load() {
        if (!::col.isInitialized) return
        loading.visibility = View.VISIBLE
        err.hideBox()
        bg {
            val preview = act.api.previewInvite(token)
            if (preview is Res.Err) {
                ui {
                    loading.visibility = View.GONE
                    err.showError(preview.msg)
                    col.addView(act.secondaryBtn("Back to My Groups") { act.pop() })
                }
                return@bg
            }
            val (groupName, memberCount) = (preview as Res.Ok).v
            ui {
                loading.visibility = View.GONE
                val card = act.card()
                card.addView(act.title("You're invited to join", 18f))
                card.addView(act.body(groupName, 20f, true))
                card.addView(act.sub("$memberCount member${if (memberCount == 1) "" else "s"} in this group"))
                col.addView(card)
                if (!act.supa.signedIn) {
                    col.addView(act.sub("Sign in or create an account to join $groupName."))
                    col.addView(act.primaryBtn("Sign in / Create account") { act.push(AuthScreen(act)) })
                    col.addView(act.secondaryBtn("Back to My Groups") { act.replaceAll(GroupsScreen(act)) })
                } else {
                    val joinCard = act.card()
                    joinCard.addView(act.sub("Signed in as ${act.supa.email}. Joining adds you to this group only."))
                    val joinErr = act.errorBox()
                    joinCard.addView(joinErr)
                    val joinBtn = act.primaryBtn("Join $groupName") {}
                    joinCard.addView(joinBtn)
                    joinBtn.setOnClickListener {
                        joinBtn.isEnabled = false
                        bg {
                            when (val r = act.api.joinByToken(token)) {
                                is Res.Ok -> ui {
                                    // Keep My Groups underneath so the
                                    // system back button returns there
                                    // instead of closing the app.
                                    act.replaceAll(GroupsScreen(act))
                                    act.push(GroupDetailScreen(act, r.v))
                                }
                                is Res.Err -> ui { joinBtn.isEnabled = true; joinErr.showError(r.msg) }
                            }
                        }
                    }
                    col.addView(joinCard)
                    col.addView(act.secondaryBtn("Not now") { act.replaceAll(GroupsScreen(act)) })
                }
            }
        }
    }
}
