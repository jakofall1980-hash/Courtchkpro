package com.example.qldcourtalert

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DailySearchWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val repo = SettingsRepository(applicationContext)
        val settings = repo.settingsFlow.first()
        val activeSearches = settings.activeSearches()

        if (activeSearches.isEmpty()) {
            repo.updateLastScanResult(
                status = "Skipped: Add and enable at least one search (full name and court location).",
                matches = emptyList()
            )
            return Result.success()
        }

        return try {
            val searcher = CourtListSearcher(applicationContext)
            val result = searcher.searchDailyListsBatch(activeSearches)

            val formatter = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault())
            val timestamp = formatter.format(Date())
            val locationsSummary = activeSearches
                .map { it.location.trim() }
                .distinct()
                .joinToString(", ")
            val searchCountLabel = if (activeSearches.size == 1) {
                "1 search"
            } else {
                "${activeSearches.size} searches"
            }
            val scanSummary = "${result.totalPdfsScanned} PDFs & ${result.totalHtmlScanned} HTML lists ($searchCountLabel in $locationsSummary)" +
                if (result.failedDownloads > 0) " (${result.failedDownloads} failed)" else ""

            if (result.matches.isNotEmpty()) {
                NotificationDispatcher(applicationContext).dispatchAlerts(settings, result.matches)
                val matchDetails = result.matches.joinToString("\n") { match ->
                    val target = match.matchedQuery.ifBlank { settings.fullName }
                    val loc = match.matchedLocation.ifBlank { settings.location }
                    "• [$target — $loc] ${match.listTitle}: ${match.matchingLine}"
                }
                repo.updateLastScanResult(
                    status = "[$timestamp] MATCH FOUND (${result.matches.size} across $scanSummary):\n$matchDetails",
                    matches = result.matches
                )
            } else {
                val namesSummary = activeSearches.joinToString(", ") { "\"${it.fullName}\"" }
                repo.updateLastScanResult(
                    status = "[$timestamp] Scanned $scanSummary. No matches for $namesSummary.",
                    matches = emptyList()
                )
            }
            Result.success()
        } catch (e: Exception) {
            val message = if (e is UnknownHostException) {
                "Couldn't reach the Queensland courts website. " +
                    "Check your internet connection and try again."
            } else {
                e.localizedMessage ?: "Network error"
            }
            repo.updateLastStatus("Error during search: $message")
            Result.retry()
        }
    }
}
