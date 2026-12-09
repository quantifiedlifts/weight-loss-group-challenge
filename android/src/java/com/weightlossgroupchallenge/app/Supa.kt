package com.weightlossgroupchallenge.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Result type: Ok(value) or Err(human-readable message). */
sealed class Res<out T> {
    data class Ok<T>(val v: T) : Res<T>()
    data class Err(val msg: String) : Res<Nothing>()
}

/**
 * Supabase REST client (no SDK — plain HttpURLConnection + org.json).
 * Mirrors the web app's supabase-js calls exactly: same tables, views,
 * RPCs and query shapes, so RLS behaves identically.
 * DB stores kg; display conversion happens at the edge (Units.kt).
 */
class Supa(ctx: Context) {
    val baseUrl = "https://afiqfwuhiewdnmipdmhj.supabase.co"
    // Publishable key — public by design (same key the web app ships).
    val anonKey = "sb_publishable__ndPvtJzZZSTD8c4KDQDOw_ZMu-3C9o"

    private val prefs: SharedPreferences =
        ctx.getSharedPreferences("wlc_session", Context.MODE_PRIVATE)

    var accessToken: String? = prefs.getString("access_token", null)
        private set
    var refreshToken: String? = prefs.getString("refresh_token", null)
        private set
    var expiresAtMs: Long = prefs.getLong("expires_at_ms", 0)
        private set
    var userId: String? = prefs.getString("user_id", null)
        private set
    var email: String? = prefs.getString("email", null)
        private set

    val signedIn: Boolean get() = accessToken != null && userId != null

    private fun saveSession() {
        prefs.edit()
            .putString("access_token", accessToken)
            .putString("refresh_token", refreshToken)
            .putLong("expires_at_ms", expiresAtMs)
            .putString("user_id", userId)
            .putString("email", email)
            .apply()
    }

    fun clearSession() {
        accessToken = null; refreshToken = null; expiresAtMs = 0; userId = null; email = null
        prefs.edit().clear().apply()
    }

    private fun applySessionJson(j: JSONObject) {
        accessToken = j.optString("access_token", null)
        refreshToken = j.optString("refresh_token", null)
        val expiresIn = j.optLong("expires_in", 3600)
        expiresAtMs = System.currentTimeMillis() + expiresIn * 1000
        val u = j.optJSONObject("user")
        if (u != null) {
            userId = u.optString("id", null)
            email = u.optString("email", null)
        }
        saveSession()
    }

    /** Low-level HTTP. Returns (status, body). Never throws. */
    private fun http(method: String, urlStr: String, body: String?, extra: Map<String, String>): Pair<Int, String> {
        return try {
            val url = URL(urlStr)
            val c = url.openConnection() as HttpURLConnection
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("apikey", anonKey)
            c.setRequestProperty("Content-Type", "application/json")
            for ((k, v) in extra) c.setRequestProperty(k, v)
            if (body != null) {
                c.doOutput = true
                val w = OutputStreamWriter(c.outputStream, "UTF-8")
                w.write(body); w.flush(); w.close()
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = if (stream != null) {
                val r = BufferedReader(InputStreamReader(stream, "UTF-8"))
                val sb = StringBuilder()
                var line: String?
                while (r.readLine().also { line = it } != null) sb.append(line)
                r.close()
                sb.toString()
            } else ""
            c.disconnect()
            Pair(code, text)
        } catch (e: Exception) {
            Pair(0, "")
        }
    }

    private fun authHeaders(): Map<String, String> {
        val t = accessToken
        return if (t != null) mapOf("Authorization" to "Bearer $t") else emptyMap()
    }

    /** Extract a human-readable message from a PostgREST / GoTrue error body. */
    fun errMsg(body: String, fallback: String): String {
        if (body.isBlank()) return fallback
        return try {
            val j = JSONObject(body)
            j.optString("message").ifBlank {
                j.optString("error_description").ifBlank {
                    j.optString("msg").ifBlank {
                        j.optString("error").ifBlank { fallback }
                    }
                }
            }
        } catch (e: Exception) {
            if (body.length <= 200) body else fallback
        }
    }

    /** Ensure a non-expired access token. Refreshes if needed. False = no session. */
    @Synchronized
    fun ensureAuth(): Boolean {
        if (accessToken == null || userId == null) return false
        if (System.currentTimeMillis() < expiresAtMs - 60_000) return true
        val rt = refreshToken ?: return false
        val (code, body) = http(
            "POST", "$baseUrl/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", rt).toString(), emptyMap()
        )
        if (code in 200..299) {
            return try {
                applySessionJson(JSONObject(body))
                true
            } catch (e: Exception) {
                clearSession(); false
            }
        }
        clearSession()
        return false
    }

    // ---- Auth (GoTrue) ----

    /** Sign up. Email confirmation is ON, so success usually means "check your email" — no session yet.
     * Returns "signed-in" (session came back), "confirm" (genuinely new account, check email),
     * or "exists" (this email already has an account — Supabase returns success with an empty
     * identities array, or "User already registered", instead of an error). */
    fun signUp(emailIn: String, password: String, displayName: String): Res<String> {
        val body = JSONObject()
            .put("email", emailIn)
            .put("password", password)
            .put("data", JSONObject().put("display_name", displayName))
        val (code, resp) = http("POST", "$baseUrl/auth/v1/signup", body.toString(), emptyMap())
        if (code !in 200..299) {
            return if (resp.contains("already registered", ignoreCase = true)) Res.Ok("exists")
            else Res.Err(errMsg(resp, "Could not create the account."))
        }
        return try {
            val j = JSONObject(resp)
            if (j.has("session") && !j.isNull("session")) {
                applySessionJson(j.getJSONObject("session"))
                Res.Ok("signed-in")
            } else {
                val user = j.optJSONObject("user")
                val ids = user?.optJSONArray("identities")
                if (user != null && ids != null && ids.length() == 0) Res.Ok("exists")
                else Res.Ok("confirm")
            }
        } catch (e: Exception) {
            Res.Ok("confirm")
        }
    }

    fun signIn(emailIn: String, password: String): Res<Unit> {
        val body = JSONObject().put("email", emailIn).put("password", password)
        val (code, resp) = http(
            "POST", "$baseUrl/auth/v1/token?grant_type=password", body.toString(), emptyMap()
        )
        if (code !in 200..299) return Res.Err(errMsg(resp, "Invalid login credentials."))
        return try {
            applySessionJson(JSONObject(resp))
            Res.Ok(Unit)
        } catch (e: Exception) {
            Res.Err("Sign-in failed — unexpected response.")
        }
    }

    /** Change the signed-in user's password (GoTrue PUT /auth/v1/user). */
    fun updatePassword(newPassword: String): Res<Unit> {
        if (!ensureAuth()) return Res.Err("You need to sign in again.")
        val body = JSONObject().put("password", newPassword)
        val (code, resp) = http("PUT", "$baseUrl/auth/v1/user", body.toString(), authHeaders())
        if (code !in 200..299) return Res.Err(errMsg(resp, "Could not change the password."))
        return Res.Ok(Unit)
    }

    fun resetPassword(emailIn: String): Res<Unit> {
        val body = JSONObject().put("email", emailIn)
        val (code, resp) = http("POST", "$baseUrl/auth/v1/recover", body.toString(), emptyMap())
        if (code !in 200..299) return Res.Err(errMsg(resp, "Could not send the reset email."))
        return Res.Ok(Unit)
    }

    fun signOut() {
        val t = accessToken
        if (t != null) {
            try {
                http("POST", "$baseUrl/auth/v1/logout", null, mapOf("Authorization" to "Bearer $t"))
            } catch (e: Exception) {
            }
        }
        clearSession()
    }

    // ---- Avatars (Supabase Storage bucket 'avatars', migration 006) ----

    /** Public URL of this user's avatar file. */
    fun avatarPublicUrl(): String =
        "$baseUrl/storage/v1/object/public/avatars/${userId ?: ""}/avatar.jpg"

    /**
     * Upload a downscaled JPEG avatar (upsert). Returns the public URL
     * with a cache-buster so a replaced photo shows at once.
     */
    fun uploadAvatar(bytes: ByteArray): Res<String> {
        if (!ensureAuth()) return Res.Err("You are signed out — please sign in again.")
        val uid = userId ?: return Res.Err("You are signed out — please sign in again.")
        return try {
            val url = URL("$baseUrl/storage/v1/object/avatars/$uid/avatar.jpg")
            val c = url.openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.doOutput = true
            c.setRequestProperty("apikey", anonKey)
            c.setRequestProperty("Authorization", "Bearer $accessToken")
            c.setRequestProperty("Content-Type", "image/jpeg")
            c.setRequestProperty("x-upsert", "true")
            c.outputStream.use { it.write(bytes) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
            c.disconnect()
            if (code !in 200..299) return Res.Err(errMsg(text, "Could not upload that photo."))
            Res.Ok(avatarPublicUrl() + "?v=" + System.currentTimeMillis())
        } catch (e: Exception) {
            Res.Err("Could not upload that photo. Check your connection.")
        }
    }

    /** Delete this user's avatar file (ignores a missing file). */
    fun deleteAvatar(): Res<Unit> {
        if (!ensureAuth()) return Res.Err("You are signed out — please sign in again.")
        val uid = userId ?: return Res.Err("You are signed out — please sign in again.")
        val (code, resp) = http(
            "DELETE", "$baseUrl/storage/v1/object/avatars/$uid/avatar.jpg",
            null, authHeaders()
        )
        if (code == 0) return Res.Err("Could not reach the server. Check your connection.")
        if (code !in 200..299 && code != 404) return Res.Err(errMsg(resp, "Could not remove that photo."))
        return Res.Ok(Unit)
    }

    // ---- PostgREST ----

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /**
     * PostgREST call. query is the raw query string (already encoded where
     * needed). prefer e.g. "return=representation". single adds the
     * object+json Accept header. Returns the raw body on 2xx.
     */
    fun rest(
        method: String, table: String, query: String = "",
        body: String? = null, prefer: String? = null, single: Boolean = false
    ): Res<String> {
        if (!ensureAuth()) return Res.Err("You are signed out — please sign in again.")
        val extra = HashMap<String, String>()
        extra.putAll(authHeaders())
        if (prefer != null) extra["Prefer"] = prefer
        if (single) extra["Accept"] = "application/vnd.pgrst.object+json"
        val url = "$baseUrl/rest/v1/$table" + if (query.isNotEmpty()) "?$query" else ""
        val (code, resp) = http(method, url, body, extra)
        if (code == 0) return Res.Err("Could not reach the server. Check your connection.")
        if (code !in 200..299) return Res.Err(errMsg(resp, "Request failed ($code)."))
        return Res.Ok(resp)
    }

    fun restArr(method: String, table: String, query: String = "", body: String? = null, prefer: String? = null): Res<JSONArray> {
        return when (val r = rest(method, table, query, body, prefer, false)) {
            is Res.Ok -> try { Res.Ok(JSONArray(r.v)) } catch (e: Exception) { Res.Err("Unexpected response from the server.") }
            is Res.Err -> Res.Err(r.msg)
        }
    }

    fun restObj(method: String, table: String, query: String = "", body: String? = null, prefer: String? = null): Res<JSONObject> {
        return when (val r = rest(method, table, query, body, prefer, true)) {
            is Res.Ok -> try { Res.Ok(JSONObject(r.v)) } catch (e: Exception) { Res.Err("Unexpected response from the server.") }
            is Res.Err -> Res.Err(r.msg)
        }
    }

    /** RPC call. Returns the raw JSON body (scalar, object or array). */
    fun rpc(name: String, params: JSONObject): Res<String> {
        if (!ensureAuth()) return Res.Err("You are signed out — please sign in again.")
        val extra = HashMap<String, String>()
        extra.putAll(authHeaders())
        val (code, resp) = http("POST", "$baseUrl/rest/v1/rpc/$name", params.toString(), extra)
        if (code == 0) return Res.Err("Could not reach the server. Check your connection.")
        if (code !in 200..299) return Res.Err(errMsg(resp, "Request failed ($code)."))
        return Res.Ok(resp)
    }

    /** RPC that needs no auth (anon allowed, e.g. group_invite_preview). */
    fun rpcAnon(name: String, params: JSONObject): Res<String> {
        val (code, resp) = http("POST", "$baseUrl/rest/v1/rpc/$name", params.toString(), emptyMap())
        if (code == 0) return Res.Err("Could not reach the server. Check your connection.")
        if (code !in 200..299) return Res.Err(errMsg(resp, "Request failed ($code)."))
        return Res.Ok(resp)
    }

    fun eq(v: String): String = "eq." + enc(v)
    fun inList(vs: List<String>): String = "in.(" + vs.joinToString(",") { enc(it) } + ")"
}
