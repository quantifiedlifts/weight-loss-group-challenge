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

/** Result of ensuring a usable session. OFFLINE means "try again later" — the saved
 * login is kept. Only SIGNED_OUT means the session is genuinely dead. */
enum class AuthCheck { OK, SIGNED_OUT, OFFLINE }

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
    // The login token is the source of truth for the user id: the `sub`
    // claim inside the JWT. A separately stored id can drift from the
    // token (Bug 3 — group creation rejected by RLS because admin_id no
    // longer matched the signed-in user), so every read of userId decodes
    // the live token first and only falls back to the stored id when
    // there is no token (e.g. a legacy session before a refresh).
    private var storedUserId: String? = prefs.getString("user_id", null)
    val userId: String? get() = jwtSub(accessToken) ?: storedUserId
    var email: String? = prefs.getString("email", null)
        private set

    /** Decode the `sub` claim from a JWT access token (base64url middle
     * segment — no crypto needed, the signature is not verified here). */
    fun jwtSub(token: String?): String? {
        if (token.isNullOrBlank()) return null
        return try {
            val parts = token.split(".")
            if (parts.size < 2) return null
            var b64 = parts[1].replace('-', '+').replace('_', '/')
            while (b64.length % 4 != 0) b64 += "="
            val json = String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), Charsets.UTF_8)
            JSONObject(json).optString("sub", null)?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    val signedIn: Boolean get() = accessToken != null && userId != null

    private fun saveSession() {
        prefs.edit()
            .putString("access_token", accessToken)
            .putString("refresh_token", refreshToken)
            .putLong("expires_at_ms", expiresAtMs)
            .putString("user_id", storedUserId)
            .putString("email", email)
            .apply()
    }

    fun clearSession() {
        accessToken = null; refreshToken = null; expiresAtMs = 0; storedUserId = null; email = null
        prefs.edit().clear().apply()
    }

    private fun applySessionJson(j: JSONObject) {
        accessToken = j.optString("access_token", null)
        refreshToken = j.optString("refresh_token", null)
        val expiresIn = j.optLong("expires_in", 3600)
        expiresAtMs = System.currentTimeMillis() + expiresIn * 1000
        val u = j.optJSONObject("user")
        if (u != null) {
            storedUserId = jwtSub(accessToken) ?: u.optString("id", null)
            email = u.optString("email", null)
        } else {
            storedUserId = jwtSub(accessToken) ?: storedUserId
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

    /** Ensure a non-expired access token. Refreshes if needed.
     * The saved session is wiped ONLY when the server rejects the refresh token
     * (400/401). A network failure, rate limit or server error keeps the tokens,
     * so a flaky connection can no longer log the user out. */
    @Synchronized
    fun ensureAuth(): AuthCheck {
        if (accessToken == null || userId == null) return AuthCheck.SIGNED_OUT
        if (System.currentTimeMillis() < expiresAtMs - 60_000) return AuthCheck.OK
        val rt = refreshToken ?: return AuthCheck.SIGNED_OUT
        val (code, body) = http(
            "POST", "$baseUrl/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", rt).toString(), emptyMap()
        )
        if (code in 200..299) {
            return try {
                val j = JSONObject(body)
                if (j.optString("access_token", "").isBlank()) return AuthCheck.OFFLINE
                applySessionJson(j)
                AuthCheck.OK
            } catch (e: Exception) {
                AuthCheck.OFFLINE
            }
        }
        if (code == 400 || code == 401) {
            clearSession()
            return AuthCheck.SIGNED_OUT
        }
        return AuthCheck.OFFLINE
    }

    /** Null when auth is fine; otherwise the message to surface for this call. */
    fun authError(): String? = when (ensureAuth()) {
        AuthCheck.OK -> null
        AuthCheck.OFFLINE -> "Couldn't reach the server — check your connection and try again."
        AuthCheck.SIGNED_OUT -> "You are signed out — please sign in again."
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
        authError()?.let { return Res.Err(it) }
        val body = JSONObject().put("password", newPassword)
        val (code, resp) = http("PUT", "$baseUrl/auth/v1/user", body.toString(), authHeaders())
        if (code !in 200..299) return Res.Err(errMsg(resp, "Could not change the password."))
        return Res.Ok(Unit)
    }

    fun resetPassword(emailIn: String): Res<Unit> {
        val body = JSONObject().put("email", emailIn)
            .put("redirect_to", "https://weightlossgroupchallenge.com/reset-password")
        val (code, resp) = http("POST", "$baseUrl/auth/v1/recover", body.toString(), emptyMap())
        if (code !in 200..299) return Res.Err(errMsg(resp, "Could not send the reset email."))
        return Res.Ok(Unit)
    }

    /** Set the session from a password-recovery link's tokens (implicit
     * flow: #access_token / #refresh_token, type=recovery). The user id
     * comes from the token's `sub` claim, as everywhere else. */
    fun setRecoverySession(accessTokenIn: String, refreshTokenIn: String?): Boolean {
        return try {
            val sub = jwtSub(accessTokenIn) ?: return false
            accessToken = accessTokenIn
            refreshToken = refreshTokenIn
            expiresAtMs = System.currentTimeMillis() + 3600 * 1000
            storedUserId = sub
            saveSession()
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Exchange a PKCE `?code=` recovery code for a session. Returns
     * false when no verifier was registered for the code (e.g. the link
     * was requested from another client) — the caller then shows the
     * recovery error instead of silently dropping the user. */
    fun exchangeRecoveryCode(code: String): Res<Unit> {
        val body = JSONObject().put("auth_code", code)
        val (httpCode, resp) = http(
            "POST", "$baseUrl/auth/v1/token?grant_type=pkce", body.toString(), emptyMap()
        )
        if (httpCode !in 200..299) return Res.Err(errMsg(resp, "That reset link could not be used — request a new reset email."))
        return try {
            applySessionJson(JSONObject(resp))
            Res.Ok(Unit)
        } catch (e: Exception) {
            Res.Err("That reset link could not be used — request a new reset email.")
        }
    }

    /** Exact row count for a PostgREST query (Prefer: count=exact, read
     * the total off the Content-Range header). No row cap, unlike
     * fetching a page and taking .size. */
    fun countRows(table: String, query: String): Res<Int> {
        authError()?.let { return Res.Err(it) }
        return try {
            val url = URL("$baseUrl/rest/v1/$table" + if (query.isNotEmpty()) "?$query" else "")
            val c = url.openConnection() as HttpURLConnection
            c.requestMethod = "GET"
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("apikey", anonKey)
            c.setRequestProperty("Authorization", "Bearer $accessToken")
            c.setRequestProperty("Prefer", "count=exact")
            val code = c.responseCode
            val range = c.getHeaderField("Content-Range") ?: ""
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
            c.disconnect()
            if (code !in 200..299) return Res.Err(errMsg(text, "Request failed ($code)."))
            val total = range.substringAfter("/", "").toIntOrNull()
            if (total != null) Res.Ok(total)
            else Res.Err("Unexpected response from the server.")
        } catch (e: Exception) {
            Res.Err("Could not reach the server. Check your connection.")
        }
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
        authError()?.let { return Res.Err(it) }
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
        authError()?.let { return Res.Err(it) }
        val uid = userId ?: return Res.Err("You are signed out — please sign in again.")
        val (code, resp) = http(
            "DELETE", "$baseUrl/storage/v1/object/avatars/$uid/avatar.jpg",
            null, authHeaders()
        )
        if (code == 0) return Res.Err("Could not reach the server. Check your connection.")
        if (code !in 200..299 && code != 404) return Res.Err(errMsg(resp, "Could not remove that photo."))
        return Res.Ok(Unit)
    }

    // ---- Group pictures (same 'avatars' bucket, migration 013) ----
    // Stored under groups/<groupId>/avatar.jpg. The storage policy only
    // lets the group's admin write there; groups RLS already gates the
    // avatar_url update to the admin too.

    /** Public URL of a group's picture file. */
    fun groupAvatarPublicUrl(groupId: String): String =
        "$baseUrl/storage/v1/object/public/avatars/groups/$groupId/avatar.jpg"

    /** Upload a downscaled JPEG group picture (upsert). Returns the public URL with a cache-buster. */
    fun uploadGroupAvatar(groupId: String, bytes: ByteArray): Res<String> {
        authError()?.let { return Res.Err(it) }
        return try {
            val url = URL("$baseUrl/storage/v1/object/avatars/groups/$groupId/avatar.jpg")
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
            Res.Ok(groupAvatarPublicUrl(groupId) + "?v=" + System.currentTimeMillis())
        } catch (e: Exception) {
            Res.Err("Could not upload that photo. Check your connection.")
        }
    }

    /** Delete a group's picture file (ignores a missing file). */
    fun deleteGroupAvatar(groupId: String): Res<Unit> {
        authError()?.let { return Res.Err(it) }
        val (code, resp) = http(
            "DELETE", "$baseUrl/storage/v1/object/avatars/groups/$groupId/avatar.jpg",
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
        authError()?.let { return Res.Err(it) }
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
        authError()?.let { return Res.Err(it) }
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
