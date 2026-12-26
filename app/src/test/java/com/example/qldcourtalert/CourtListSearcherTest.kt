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
    fun `daily law lists use apex host with www fallback`() {
        assertEquals(
            "https://courts.qld.gov.au/daily-law-lists/daily-law-lists",
            CourtListSearcher.DAILY_LAW_LISTS_URL
        )
        assertEquals(
            "https://www.courts.qld.gov.au/daily-law-lists/daily-law-lists",
            CourtListSearcher.alternateCourtsUrl(CourtListSearcher.DAILY_LAW_LISTS_URL)
        )
        assertEquals(
            "https://courts.qld.gov.au/list.pdf",
            CourtListSearcher.alternateCourtsUrl("https://www.courts.qld.gov.au/list.pdf")
        )
        assertNull(CourtListSearcher.alternateCourtsUrl("https://example.com/list.pdf"))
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
    fun `BackendEmailClient only accepts https backend addresses`() {
        assertEquals(
            "https://courtchkpro-backend.onrender.com",
            BackendEmailClient.normalizeBackendUrl(" https://courtchkpro-backend.onrender.com/ ")
        )
        assertNull(BackendEmailClient.normalizeBackendUrl("http://insecure.example.com"))
        assertNull(BackendEmailClient.normalizeBackendUrl(""))
    }

    @Test
    fun `NotificationDispatcher sanitizes header newlines and validates emails`() {
        assertEquals("Alert Subject", NotificationDispatcher.sanitizeHeaderValue("Alert\r\nSubject"))
        assertTrue(NotificationDispatcher.isLikelyValidEmail("alerts@gmail.com"))
        assertFalse(NotificationDispatcher.isLikelyValidEmail("bad\nemail@gmail.com"))
        assertFalse(NotificationDispatcher.isLikelyValidEmail("not-an-email"))
    }

    @Test
    fun `normalizeAustralianMobile accepts local and international mobiles only`() {
        assertEquals("+61412345678", NotificationDispatcher.normalizeAustralianMobile("0412 345 678"))
        assertEquals("+61412345678", NotificationDispatcher.normalizeAustralianMobile("+61 412 345 678"))
        assertEquals("+61412345678", NotificationDispatcher.normalizeAustralianMobile("61412345678"))
        assertEquals(null, NotificationDispatcher.normalizeAustralianMobile("07 3456 7890"))
        assertEquals(null, NotificationDispatcher.normalizeAustralianMobile("0412 345"))
        assertEquals(null, NotificationDispatcher.normalizeAustralianMobile(""))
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
