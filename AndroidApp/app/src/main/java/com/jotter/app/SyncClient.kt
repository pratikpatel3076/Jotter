package com.jotter.app

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.core.content.edit
import org.json.JSONObject
import java.net.HttpCookie
import java.net.HttpURLConnection
import java.net.URL

// These follow the app's own build type. Build.TYPE describes the phone's Android
// image instead, so a debug build on a real phone would be treated as production.

/** Debug builds talk to the backend on the development computer. */
internal fun defaultServerUrl(debuggable: Boolean, hardware: String): String = when {
    !debuggable -> "https://api.jotter.app/api"
    // The emulator reaches the computer at 10.0.2.2.
    hardware == "ranchu" || hardware == "goldfish" -> "http://10.0.2.2:8000/api"
    // A phone on a cable needs: adb reverse tcp:8000 tcp:8000
    else -> "http://localhost:8000/api"
}

internal fun allowsServerUrl(url: String, debuggable: Boolean): Boolean =
    debuggable || url.startsWith("https://")

/**
 * Pushes notes to the Jotter server.
 *
 * Notes are encrypted with the account master key (the same key and format the
 * web client uses) before they leave the device. The master key is unwrapped
 * from the server's `encrypted_master_key` with the account password at sign-in
 * and kept only in Keystore-encrypted preferences. Without a master key nothing
 * is sent.
 */
class SyncClient(context: Context) {
    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    sealed class SignInResult {
        object Success : SignInResult()
        data class Failure(val message: String) : SignInResult()
    }

    var serverBaseUrl: String
        get() = prefs.getString("server", null) ?: defaultServerUrl(debuggable, Build.HARDWARE)
        set(value) = prefs.edit { putString("server", value.trimEnd('/')) }

    val signedInEmail: String?
        get() = if (masterKey() != null) prefs.getString("email", null) else null

    val isSignedIn: Boolean
        get() = masterKey() != null && accessToken() != null

    private fun api(path: String) = "$serverBaseUrl/v1$path"

    /** Call from a background thread. */
    fun signIn(email: String, password: String): SignInResult {
        val body = JSONObject().put("email", email).put("password", password)
        val resp = request("POST", api("/auth/login"), body, auth = false)
            ?: return SignInResult.Failure("Could not reach the server")
        if (resp.code == 401) return SignInResult.Failure("Wrong email or password")
        if (resp.code !in 200..299) return SignInResult.Failure("Sign-in failed (${resp.code})")

        val access = resp.cookies["access_token"]
            ?: return SignInResult.Failure("Server did not return a session")
        val master = try {
            val wrapped = JSONObject(JSONObject(resp.body).getString("encrypted_master_key"))
            VaultCrypto.unwrapMasterKey(
                password,
                wrapped.getString("salt"),
                wrapped.getString("iv"),
                wrapped.getString("wrapped"),
                wrapped.getInt("kdf_iterations"),
            )
        } catch (_: Exception) {
            return SignInResult.Failure("Signed in, but this password could not unlock your encrypted notes")
        }

        JotterDb.sealSecret(prefs, "master_key", master)
        JotterDb.sealSecret(prefs, "access_token", access.toByteArray())
        JotterDb.sealSecret(prefs, "refresh_token", resp.cookies["refresh_token"]?.toByteArray())
        prefs.edit { putString("email", email) }
        master.fill(0)
        return SignInResult.Success
    }

    fun signOut() {
        JotterDb.sealSecret(prefs, "master_key", null)
        JotterDb.sealSecret(prefs, "access_token", null)
        JotterDb.sealSecret(prefs, "refresh_token", null)
        prefs.edit { remove("email") }
    }

    /** Returns false without sending anything when the vault is not unlocked. */
    fun pushNote(note: Note): Boolean {
        val key = masterKey() ?: return false
        val payload = try {
            JSONObject()
                .put("note_type", note.type)
                .put("encrypted_title", sealedJson(key, note.title))
                .put("encrypted_payload", sealedJson(key, note.content))
                .put("source_url", note.sourceUrl)
                .put("is_pinned", note.isPinned)
                .put("is_archived", note.isArchived)
        } catch (_: Exception) {
            return false
        } finally {
            key.fill(0)
        }
        val body = JSONObject()
            .put("entity_type", "note")
            .put("entity_id", note.id)
            .put("operation", if (note.syncStatus == "pending_delete") "delete" else "create")
            .put("payload", payload)
        return post(api("/sync/push"), body)
    }

    /** Same shape the web client stores: JSON.stringify({ciphertext, iv, algorithm}). */
    private fun sealedJson(key: ByteArray, plaintext: String): String {
        val sealed = VaultCrypto.encrypt(key, plaintext)
        return JSONObject()
            .put("ciphertext", sealed.ciphertext)
            .put("iv", sealed.iv)
            .put("algorithm", VaultCrypto.ALGORITHM_NAME)
            .toString()
    }

    private fun masterKey(): ByteArray? = JotterDb.openSecret(prefs, "master_key")
    private fun accessToken(): String? = JotterDb.openSecret(prefs, "access_token")?.let { String(it) }
    private fun refreshToken(): String? = JotterDb.openSecret(prefs, "refresh_token")?.let { String(it) }

    private fun post(url: String, body: JSONObject): Boolean {
        var resp = request("POST", url, body, auth = true) ?: return false
        if (resp.code == 401 && refreshSession()) {
            resp = request("POST", url, body, auth = true) ?: return false
        }
        return resp.code in 200..299
    }

    private fun refreshSession(): Boolean {
        val refresh = refreshToken() ?: return false
        val resp = request("POST", api("/auth/refresh"), JSONObject().put("refresh_token", refresh), auth = false)
            ?: return false
        val access = resp.cookies["access_token"]
        if (resp.code !in 200..299 || access == null) return false
        JotterDb.sealSecret(prefs, "access_token", access.toByteArray())
        resp.cookies["refresh_token"]?.let { JotterDb.sealSecret(prefs, "refresh_token", it.toByteArray()) }
        return true
    }

    private class Response(val code: Int, val body: String, val cookies: Map<String, String>)

    private fun request(method: String, url: String, body: JSONObject, auth: Boolean): Response? {
        return try {
            if (!allowsServerUrl(url, debuggable)) {
                android.util.Log.e("SyncClient", "Release build rejected non-HTTPS URL: $url")
                return null
            }
            val token = if (auth) accessToken() ?: return null else null
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                if (token != null) setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            val cookies = mutableMapOf<String, String>()
            conn.headerFields.entries
                .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value }
                .forEach { header ->
                    runCatching { HttpCookie.parse(header) }.getOrNull()?.forEach { cookies[it.name] = it.value }
                }
            Response(code, text, cookies)
        } catch (e: Exception) {
            android.util.Log.w("SyncClient", "$method $url failed: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }
}
