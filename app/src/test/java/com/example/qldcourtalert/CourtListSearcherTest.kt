package com.example.qldcourtalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourtListSearcherTest {

    @Test
    fun `matchesLocationFilter matches regional groups and all queensland`() {
        assertTrue(CourtListSearcher.matchesLocationFilter("Brisbane Magistrates Court", "https://courts.qld.gov.au/brisbane.pdf", "Brisbane"))
        assertTrue(CourtListSearcher.matchesLocationFilter("Land Court Daily List", "https://courts.qld.gov.au/land-court.pdf", "Brisbane"))
        assertTrue(CourtListSearcher.matchesLocationFilter("Southport District Court", "https://courts.qld.gov.au/southport.pdf", "Gold Coast"))
        assertTrue(CourtListSearcher.matchesLocationFilter("Maroochydore Magistrates", "https://courts.qld.gov.au/maroochydore.pdf", "Sunshine Coast"))
        assertTrue(CourtListSearcher.matchesLocationFilter("Cairns Supreme Court", "https://courts.qld.gov.au/cairns.pdf", "All Queensland Courts"))
        assertFalse(CourtListSearcher.matchesLocationFilter("Cairns Supreme Court", "https://courts.qld.gov.au/cairns.pdf", "Brisbane"))
        assertFalse(CourtListSearcher.matchesLocationFilter("Brisbane Magistrates Court", "https://courts.qld.gov.au/brisbane.pdf", ""))
    }

    @Test
    fun `findMatchInText handles standard and inverted court docket names`() {
        val sampleDocket = """
            09:00 AM | Court 4 | SMITH, Jane Marie | Mention
            10:30 AM | Court 7 | Johnathan Doe | Hearing
        """.trimIndent()

        val match1 = CourtListSearcher.findMatchInText(sampleDocket, "Jane Smith")
        assertNotNull(match1)
        assertTrue(match1!!.contains("SMITH, Jane Marie"))

        val noPartialMatch = CourtListSearcher.findMatchInText(sampleDocket, "John Doe")
        assertNull(noPartialMatch)
    }

    @Test
    fun `SettingsRepository encodes and decodes matches losslessly`() {
        val matches = listOf(
            SearchMatch("Brisbane Magistrates", "https://courts.qld.gov.au/b.pdf", "09:00 SMITH, Jane"),
            SearchMatch("Southport District", "https://courts.qld.gov.au/s.pdf", "10:15 Jane Smith")
        )
        val encoded = SettingsRepository.encodeMatches(matches)
        val decoded = SettingsRepository.decodeMatches(encoded)
        assertEquals(matches, decoded)
    }

    @Test
    fun `NotificationDispatcher rejects placeholders and falls back to build secrets`() {
        assertNull(
            NotificationDispatcher.getConfiguredBuildSecretSender(
                secretEmail = "YOUR_GMAIL_SENDER_ADDRESS",
                secretPassword = "YOUR_GMAIL_APP_PASSWORD"
            )
        )

        val secretSender = NotificationDispatcher.resolveSenderCredentials(
            settings = AppSettings(),
            secretEmail = "alerts.sender@gmail.com",
            secretPassword = "abcd efgh ijkl mnop"
        )
        assertNotNull(secretSender)
        assertTrue(secretSender!!.fromBuildSecrets)
        assertEquals("alerts.sender@gmail.com", secretSender.email)
        assertEquals("abcdefghijklmnop", secretSender.appPassword)

        val overrideSender = NotificationDispatcher.resolveSenderCredentials(
            settings = AppSettings(
                smtpEmail = "custom@gmail.com",
                smtpPassword = "zyxw vuts rqpo nmlk"
            ),
            secretEmail = "alerts.sender@gmail.com",
            secretPassword = "abcd efgh ijkl mnop"
        )
        assertNotNull(overrideSender)
        assertFalse(overrideSender!!.fromBuildSecrets)
        assertEquals("custom@gmail.com", overrideSender.email)
    }

    @Test
    fun `NotificationDispatcher sanitizes header newlines and validates emails`() {
        assertEquals("Alert Subject", NotificationDispatcher.sanitizeHeaderValue("Alert\r\nSubject"))
        assertTrue(NotificationDispatcher.isLikelyValidEmail("alerts@gmail.com"))
        assertFalse(NotificationDispatcher.isLikelyValidEmail("bad\nemail@gmail.com"))
        assertFalse(NotificationDispatcher.isLikelyValidEmail("not-an-email"))
    }

    @Test
    fun `SettingsRepository encodes and decodes multiple saved searches`() {
        val searches = listOf(
            SavedSearch(id = "s1", fullName = "Jane Smith", location = "Brisbane", enabled = true),
            SavedSearch(id = "s2", fullName = "John Citizen", location = "Southport", enabled = false),
            SavedSearch(id = "s3", fullName = "Alex Taylor", location = "All Queensland Courts", enabled = true)
        )
        val encoded = SettingsRepository.encodeSavedSearches(searches)
        val decoded = SettingsRepository.decodeSavedSearches(encoded)
        assertEquals(searches, decoded)

        val settings = AppSettings(savedSearches = decoded)
        assertEquals(2, settings.activeSearches().size)
        assertEquals(listOf("Jane Smith", "Alex Taylor"), settings.activeSearches().map { it.fullName })
    }
}
