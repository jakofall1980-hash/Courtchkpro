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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

data class SenderCredentials(
    val email: String,
    val appPassword: String,
    val fromBuildSecrets: Boolean
)

class NotificationDispatcher(private val context: Context) {

    suspend fun dispatchAlerts(settings: AppSettings, matches: List<SearchMatch>) {
        if (matches.isEmpty()) return

        val summary = buildSummary(settings, matches)
        val smsBody = buildSmsMessage(settings, matches)

        if (settings.notifyInApp) {
            postLocalNotification(settings, matches, summary, smsBody)
        }

        val sender = resolveSenderCredentials(settings)
        if (settings.notifyEmail &&
            settings.recipientEmail.isNotBlank() &&
            sender != null
        ) {
            val matchedNames = matches.map { it.matchedQuery.ifBlank { settings.fullName } }.distinct()
            val subjectSuffix = if (matchedNames.size == 1) {
                matchedNames.first()
            } else {
                "${matchedNames.size} saved searches"
            }
            runCatching {
                sendEmailViaSmtp(
                    senderEmail = sender.email,
                    appPassword = sender.appPassword,
                    recipientEmail = settings.recipientEmail.trim(),
                    subject = "QLD Court Alert: $subjectSuffix",
                    body = summary
                )
            }
        }
    }

    suspend fun sendTestEmail(settings: AppSettings): Result<String> {
        val recipient = settings.recipientEmail.trim()
        val sender = resolveSenderCredentials(settings)
        if (!isLikelyValidEmail(recipient) || sender == null) {
            return Result.failure(
                IllegalArgumentException("Enter a valid recipient email and Google sender account credentials.")
            )
        }

        return runCatching {
            val active = settings.activeSearches()
            val monitoredSummary = if (active.isNotEmpty()) {
                active.joinToString("\n") { "• ${it.fullName} (${it.location})" }
            } else {
                "• ${settings.fullName.trim().ifBlank { "Monitored Name" }} (${settings.location.trim().ifBlank { "Queensland Courts" }})"
            }
            sendEmailViaSmtp(
                senderEmail = sender.email,
                appPassword = sender.appPassword,
                recipientEmail = recipient,
                subject = "Court List Alert — Test Email",
                body = buildString {
                    append("Your Google sender account (${sender.email}) is connected to Court List Alert.\n\n")
                    append("Saved Daily Searches:\n$monitoredSummary\n\n")
                    append("Daily alerts will be delivered from this sender whenever a match is detected.")
                }
            )
            recipient
        }
    }

    private fun postLocalNotification(
        settings: AppSettings,
        matches: List<SearchMatch>,
        summary: String,
        smsBody: String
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

        if (settings.notifySms && settings.phoneNumber.isNotBlank()) {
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

    private suspend fun sendEmailViaSmtp(
        senderEmail: String,
        appPassword: String,
        recipientEmail: String,
        subject: String,
        body: String
    ) = withContext(Dispatchers.IO) {
        val cleanSender = sanitizeHeaderValue(senderEmail)
        val cleanRecipient = sanitizeHeaderValue(recipientEmail)
        val cleanSubject = sanitizeHeaderValue(subject)
        val cleanPassword = appPassword.replace(" ", "").trim()

        require(isLikelyValidEmail(cleanSender)) { "Invalid sender email address." }
        require(isLikelyValidEmail(cleanRecipient)) { "Invalid recipient email address." }
        require(cleanPassword.isNotBlank()) { "Gmail App Password is required." }

        val props = Properties().apply {
            put("mail.smtp.auth", "true")
            put("mail.smtp.starttls.enable", "true")
            put("mail.smtp.starttls.required", "true")
            put("mail.smtp.ssl.checkserveridentity", "true")
            put("mail.smtp.ssl.protocols", "TLSv1.2 TLSv1.3")
            put("mail.smtp.host", "smtp.gmail.com")
            put("mail.smtp.port", "587")
            put("mail.smtp.connectiontimeout", "15000")
            put("mail.smtp.timeout", "15000")
            put("mail.smtp.writetimeout", "15000")
        }

        val session = Session.getInstance(
            props,
            object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication {
                    return PasswordAuthentication(cleanSender, cleanPassword)
                }
            }
        )

        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(cleanSender))
            setRecipients(Message.RecipientType.TO, InternetAddress.parse(cleanRecipient, true))
            this.subject = cleanSubject
            setText(body, Charsets.UTF_8.name())
        }

        Transport.send(message)
    }

    companion object {
        private const val CHANNEL_ID = "qld_court_alert_matches"
        private const val NOTIFICATION_ID = 4201
        private const val PLACEHOLDER_EMAIL = "YOUR_GMAIL_SENDER_ADDRESS"
        private const val PLACEHOLDER_PASSWORD = "YOUR_GMAIL_APP_PASSWORD"

        const val GOOGLE_SIGNUP_URL = "https://accounts.google.com/signup"
        const val GOOGLE_APP_PASSWORDS_URL = "https://myaccount.google.com/apppasswords"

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

        fun getConfiguredBuildSecretSender(
            secretEmail: String = BuildConfig.SMTP_SENDER_EMAIL,
            secretPassword: String = BuildConfig.SMTP_APP_PASSWORD
        ): SenderCredentials? {
            val email = secretEmail.trim()
            val password = secretPassword.replace(" ", "").trim()
            val validEmail = email.isNotBlank() &&
                !email.equals(PLACEHOLDER_EMAIL, ignoreCase = true) &&
                isLikelyValidEmail(email)
            val validPassword = password.isNotBlank() &&
                !password.equals(PLACEHOLDER_PASSWORD, ignoreCase = true)
            return if (validEmail && validPassword) {
                SenderCredentials(email = email, appPassword = password, fromBuildSecrets = true)
            } else {
                null
            }
        }

        fun resolveSenderCredentials(
            settings: AppSettings,
            secretEmail: String = BuildConfig.SMTP_SENDER_EMAIL,
            secretPassword: String = BuildConfig.SMTP_APP_PASSWORD
        ): SenderCredentials? {
            val manualEmail = settings.smtpEmail.trim()
            val manualPassword = settings.smtpPassword.replace(" ", "").trim()
            if (isLikelyValidEmail(manualEmail) && manualPassword.isNotBlank()) {
                return SenderCredentials(
                    email = manualEmail,
                    appPassword = manualPassword,
                    fromBuildSecrets = false
                )
            }
            return getConfiguredBuildSecretSender(secretEmail, secretPassword)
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

        fun buildSmsDraftIntent(phoneNumber: String, message: String): Intent {
            val sanitizedNumber = phoneNumber.trim()
            val uri = "smsto:${Uri.encode(sanitizedNumber)}".toUri()
            return Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra("sms_body", message)
            }
        }
    }
}
