package com.example.qldcourtalert

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Email alerts via the Courtchkpro backend.
 *
 * The app holds NO email password or API key. The backend (which holds the
 * Resend key in its server environment) sends the email. Each install
 * registers the user's own email address, proves ownership with a 6-digit
 * code emailed to that address, and stores the per-install token the
 * backend returns. Alert requests can only email that confirmed address.
 */
object BackendEmailClient {

    data class Registration(val installId: String, val token: String)

    fun normalizeBackendUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (!trimmed.startsWith("https://")) return null
        return trimmed.ifBlank { null }
    }

    /** Step 1: ask the backend to email a confirmation code. */
    suspend fun register(backendUrl: String, email: String): Result<Registration> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizeBackendUrl(backendUrl)
                    ?: throw IllegalArgumentException("Enter the backend address (starts with https://).")
                val json = postJson(
                    "$base/app/register",
                    JSONObject().put("email", email.trim()),
                    token = null
                )
                Registration(
                    installId = json.getString("installId"),
                    token = json.getString("token")
                )
            }
        }

    /** Step 2: confirm the emailed code. */
    suspend fun confirm(settings: AppSettings, code: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizeBackendUrl(settings.backendUrl)
                    ?: throw IllegalArgumentException("Enter the backend address (starts with https://).")
                postJson(
                    "$base/app/confirm",
                    JSONObject()
                        .put("installId", settings.emailInstallId)
                        .put("code", code.trim()),
                    token = settings.emailInstallToken
                )
                Unit
            }
        }

    /** Ask the backend to email an alert (or a test) to the confirmed address. */
    suspend fun sendAlert(settings: AppSettings, matches: List<SearchMatch>?): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizeBackendUrl(settings.backendUrl)
                    ?: throw IllegalArgumentException("Email alerts need the backend address in settings.")
                check(settings.emailConfirmed && settings.emailInstallId.isNotBlank()) {
                    "Confirm your email address in settings first."
                }
                val body = JSONObject().put("installId", settings.emailInstallId)
                if (matches.isNullOrEmpty()) {
                    body.put("kind", "test")
                } else {
                    val first = matches.first()
                    body.put("name", first.matchedQuery.ifBlank { settings.fullName })
                    body.put("listTitle", first.listTitle)
                    body.put("url", first.pdfUrl)
                    body.put("line", first.matchingLine)
                }
                postJson("$base/app/email-alert", body, token = settings.emailInstallToken)
                Unit
            }
        }

    private fun postJson(url: String, body: JSONObject, token: String?): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (!token.isNullOrBlank()) setRequestProperty("x-install-token", token)
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            if (status !in 200..299) {
                throw IllegalStateException(
                    json.optString("error").ifBlank { "Backend returned HTTP $status." }
                )
            }
            return json
        } finally {
            connection.disconnect()
        }
    }
}
