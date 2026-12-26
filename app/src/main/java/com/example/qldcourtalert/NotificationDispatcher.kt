package com.example.qldcourtalert

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.example.MainActivity
import com.example.R

class NotificationDispatcher(private val context: Context) {

    suspend fun dispatchAlerts(settings: AppSettings, matches: List<SearchMatch>) {
        if (matches.isEmpty()) return

        val summary = buildSummary(settings, matches)
        val smsBody = buildSmsMessage(settings, matches)

        // Automatic SMS goes only to the number the user entered in settings,
        // and only when they turned SMS alerts on and granted SEND_SMS.
        // If it can't send, the notification keeps the pre-filled draft action.
        val smsSent = if (settings.notifySms) {
            sendSmsAlert(settings.phoneNumber, smsBody)
        } else {
            false
        }

        if (settings.notifyInApp) {
            postLocalNotification(settings, matches, summary, smsBody, smsAlreadySent = smsSent)
        }

        // Email goes through the Courtchkpro backend, which holds the email
        // API key server-side. The app stores no email password or key, and
        // the backend only emails the address this install confirmed.
        if (settings.notifyEmail && settings.emailConfirmed) {
            runCatching { BackendEmailClient.sendAlert(settings, matches) }
        }
    }

    suspend fun sendTestEmail(settings: AppSettings): Result<String> {
        if (!settings.emailConfirmed) {
            return Result.failure(
                IllegalArgumentException("Confirm your email address first (enter your email, tap Send code, then enter the code).")
            )
        }
        return BackendEmailClient.sendAlert(settings, matches = null)
            .map { settings.recipientEmail.trim() }
    }

    /**
     * Sends the alert by SMS from this device. Returns true only if the
     * message was handed to SmsManager. Any problem (SMS alerts off is
     * handled by the caller, invalid number, permission not granted, no
     * telephony) returns false so the caller can fall back to the draft.
     */
    private fun sendSmsAlert(rawPhoneNumber: String, message: String): Boolean {
        val number = normalizeAustralianMobile(rawPhoneNumber) ?: return false
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false

        return runCatching {
            @Suppress("DEPRECATION")
            val smsManager: SmsManager? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            val manager = smsManager ?: return false
            val parts = manager.divideMessage(message)
            if (parts.isNullOrEmpty()) return false
            manager.sendMultipartTextMessage(number, null, parts, null, null)
            true
        }.getOrDefault(false)
    }

    private fun postLocalNotification(
        settings: AppSettings,
        matches: List<SearchMatch>,
        summary: String,
        smsBody: String,
        smsAlreadySent: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureNotificationChannel()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            1001,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val firstMatch = matches.first()
        val firstName = firstMatch.matchedQuery.ifBlank { settings.fullName }
        val firstLoc = firstMatch.matchedLocation.ifBlank { settings.location }
        val titleSuffix = if (matches.size > 1) "${matches.size} matches" else firstLoc

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(
                "${context.getString(R.string.notification_title_match)} ($titleSuffix)"
            )
            .setContentText("\"$firstName\" found in ${firstMatch.listTitle}")
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)

        if (!smsAlreadySent && settings.notifySms && settings.phoneNumber.isNotBlank()) {
            val smsIntent = buildSmsDraftIntent(settings.phoneNumber, smsBody)
            val smsPendingIntent = PendingIntent.getActivity(
                context,
                1002,
                smsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                android.R.drawable.ic_dialog_email,
                context.getString(R.string.action_send_sms_draft),
                smsPendingIntent
            )
        }

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
            }
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "qld_court_alert_matches"
        private const val NOTIFICATION_ID = 4201

        internal fun sanitizeHeaderValue(raw: String): String =
            raw.replace(Regex("[\\r\\n]+"), " ").trim()

        internal fun isLikelyValidEmail(email: String): Boolean {
            val trimmed = email.trim()
            if (trimmed.isEmpty() || trimmed.contains(' ') || trimmed.contains('\r') || trimmed.contains('\n')) {
                return false
            }
            val atIndex = trimmed.indexOf('@')
            val dotIndex = trimmed.lastIndexOf('.')
            return atIndex > 0 && dotIndex > atIndex + 1 && dotIndex < trimmed.lastIndex
        }

        fun buildSummary(settings: AppSettings, matches: List<SearchMatch>): String = buildString {
            append("Found ${matches.size} match(es) in QLD Daily Law Lists:\n\n")
            matches.forEach { match ->
                val name = match.matchedQuery.ifBlank { settings.fullName }
                val loc = match.matchedLocation.ifBlank { settings.location }
                append("• $name ($loc) — ${match.listTitle}\n  Line: ${match.matchingLine}\n  PDF/List: ${match.pdfUrl}\n\n")
            }
        }.trimEnd()

        fun buildSmsMessage(settings: AppSettings, matches: List<SearchMatch>): String {
            val first = matches.firstOrNull()
            val name = first?.matchedQuery?.ifBlank { settings.fullName } ?: settings.fullName
            val loc = first?.matchedLocation?.ifBlank { settings.location } ?: settings.location
            val firstTitle = first?.listTitle ?: "Daily Law List"
            val extra = if (matches.size > 1) " (+${matches.size - 1} more)" else ""
            return "QLD Court Alert ($loc): \"$name\" appeared in $firstTitle$extra."
        }

        /**
         * Loose Australian mobile check. Accepts 04xx xxx xxx or
         * +61 4xx xxx xxx (spaces, dashes and brackets ignored) and
         * returns the normalised +61 form, or null if it doesn't look
         * like an Australian mobile number.
         */
        internal fun normalizeAustralianMobile(raw: String): String? {
            val cleaned = raw.trim().replace(Regex("[\\s\\-()]"), "")
            val national = when {
                cleaned.startsWith("+61") -> "0" + cleaned.removePrefix("+61")
                cleaned.startsWith("61") && cleaned.length == 11 -> "0" + cleaned.removePrefix("61")
                else -> cleaned
            }
            return if (Regex("^04\\d{8}$").matches(national)) {
                "+61" + national.removePrefix("0")
            } else {
                null
            }
        }

        fun buildSmsDraftIntent(phoneNumber: String, message: String): Intent {
            val sanitizedNumber = phoneNumber.trim()
            val uri = "smsto:${Uri.encode(sanitizedNumber)}".toUri()
            return Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra("sms_body", message)
            }
        }
    }
}
