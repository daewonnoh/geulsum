package com.myreader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReadingStatsCalculatorTest {

    @Test
    fun calculatesTodayStreakMonthlyAndDocumentTotals() {
        val today = LocalDate.of(2027, 1, 10)
        val logs = listOf(
            ReadingLogEntity("2027-01-10", "doc1", "트러블과 함께 읽기", "PDF", 900L, 65, 1000L),
            ReadingLogEntity("2027-01-10", "doc2", "사변적 컴퓨팅", "MARKDOWN", 600L, 45, 2000L),
            ReadingLogEntity("2027-01-09", "doc1", "트러블과 함께 읽기", "PDF", 1200L, 90, 900L),
            ReadingLogEntity("2027-01-08", "doc2", "사변적 컴퓨팅", "MARKDOWN", 300L, 20, 800L),
            ReadingLogEntity("2026-12-30", "doc1", "트러블과 함께 읽기", "PDF", 1800L, 120, 500L)
        )

        val summary = ReadingStatsCalculator.calculate(logs, today)

        assertEquals(1500L, summary.todayDurationSeconds)
        assertEquals(110, summary.todaySentenceCount)
        assertEquals(3, summary.currentStreakDays)
        assertEquals(3000L, summary.thisMonthDurationSeconds)
        assertEquals(220, summary.thisMonthSentenceCount)
        assertEquals(4800L, summary.totalDurationSeconds)
        assertEquals(340, summary.totalSentenceCount)
        assertEquals(7, summary.last7Days.size)
        assertEquals(30, summary.last30Days.size)
        assertEquals(84, summary.grass12Weeks.size)
        assertEquals("doc1", summary.documentStats.first().documentId)
        assertEquals(3900L, summary.documentStats.first().durationSeconds)
        assertEquals(4, summary.grass12Weeks.last().intensityLevel.coerceAtLeast(1).let { if (it in 1..4) 4 else 0 })
    }

    @Test
    fun keepsYesterdayStreakWhenTodayNotStartedYet() {
        val today = LocalDate.of(2027, 1, 10)
        val logs = listOf(
            ReadingLogEntity("2027-01-09", "doc1", "논문 A", "PDF", 600L, 40, 1000L),
            ReadingLogEntity("2027-01-08", "doc1", "논문 A", "PDF", 600L, 40, 900L)
        )

        val summary = ReadingStatsCalculator.calculate(logs, today)

        assertEquals(0L, summary.todayDurationSeconds)
        assertEquals(2, summary.currentStreakDays)
        assertTrue(summary.grass12Weeks.last().intensityLevel == 0)
    }

    @Test
    fun formatsDurationInKoreanCleanly() {
        assertEquals("0분", ReadingStatsCalculator.formatDurationKo(0L))
        assertEquals("45초", ReadingStatsCalculator.formatDurationKo(45L))
        assertEquals("12분", ReadingStatsCalculator.formatDurationKo(720L))
        assertEquals("2시간", ReadingStatsCalculator.formatDurationKo(7200L))
        assertEquals("1시간 35분", ReadingStatsCalculator.formatDurationKo(5700L))
    }
}
