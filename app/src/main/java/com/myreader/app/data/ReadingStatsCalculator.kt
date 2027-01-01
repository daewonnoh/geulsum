package com.myreader.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class DailyReadingStat(
    val date: LocalDate,
    val dateKey: String,
    val dayLabelKo: String,
    val shortDateLabel: String,
    val durationSeconds: Long,
    val sentenceCount: Int
)

data class DocumentReadingStat(
    val documentId: String,
    val title: String,
    val format: String,
    val durationSeconds: Long,
    val sentenceCount: Int,
    val lastReadEpochMs: Long
)

data class GrassCell(
    val date: LocalDate,
    val dateKey: String,
    val durationSeconds: Long,
    val sentenceCount: Int,
    val intensityLevel: Int // 0..4
)

data class ReadingStatsSummary(
    val todayDurationSeconds: Long = 0L,
    val todaySentenceCount: Int = 0,
    val currentStreakDays: Int = 0,
    val thisMonthDurationSeconds: Long = 0L,
    val thisMonthSentenceCount: Int = 0,
    val totalDurationSeconds: Long = 0L,
    val totalSentenceCount: Int = 0,
    val last7Days: List<DailyReadingStat> = emptyList(),
    val last30Days: List<DailyReadingStat> = emptyList(),
    val grass12Weeks: List<GrassCell> = emptyList(), // 84 days (12 weeks x 7 days)
    val documentStats: List<DocumentReadingStat> = emptyList()
)

object ReadingStatsCalculator {
    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun formatDateKey(date: LocalDate): String = date.format(dateFormatter)

    fun dayOfWeekKo(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "월"
        DayOfWeek.TUESDAY -> "화"
        DayOfWeek.WEDNESDAY -> "수"
        DayOfWeek.THURSDAY -> "목"
        DayOfWeek.FRIDAY -> "금"
        DayOfWeek.SATURDAY -> "토"
        DayOfWeek.SUNDAY -> "일"
    }

    fun formatDurationKo(totalSeconds: Long): String {
        val safeSec = totalSeconds.coerceAtLeast(0L)
        if (safeSec == 0L) return "0분"
        val totalMinutes = safeSec / 60L
        if (totalMinutes == 0L) return "${safeSec}초"
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0L && minutes > 0L -> "${hours}시간 ${minutes}분"
            hours > 0L -> "${hours}시간"
            else -> "${minutes}분"
        }
    }

    fun calculate(
        logs: List<ReadingLogEntity>,
        today: LocalDate = LocalDate.now()
    ): ReadingStatsSummary {
        val byDate = mutableMapOf<String, Pair<Long, Int>>()
        val byDoc = mutableMapOf<String, DocumentReadingStat>()

        var totalSec = 0L
        var totalSent = 0
        var monthSec = 0L
        var monthSent = 0

        val currentYearMonthPrefix = today.format(DateTimeFormatter.ofPattern("yyyy-MM"))

        for (log in logs) {
            val sec = log.durationSeconds.coerceAtLeast(0L)
            val sent = log.sentenceCount.coerceAtLeast(0)
            if (sec == 0L && sent == 0) continue

            totalSec += sec
            totalSent += sent

            if (log.dateKey.startsWith(currentYearMonthPrefix)) {
                monthSec += sec
                monthSent += sent
            }

            val prevDay = byDate[log.dateKey]
            byDate[log.dateKey] = if (prevDay == null) {
                sec to sent
            } else {
                (prevDay.first + sec) to (prevDay.second + sent)
            }

            val prevDoc = byDoc[log.documentId]
            byDoc[log.documentId] = if (prevDoc == null) {
                DocumentReadingStat(
                    documentId = log.documentId,
                    title = log.documentTitle,
                    format = log.documentFormat,
                    durationSeconds = sec,
                    sentenceCount = sent,
                    lastReadEpochMs = log.updatedAtEpochMs
                )
            } else {
                prevDoc.copy(
                    title = if (log.updatedAtEpochMs >= prevDoc.lastReadEpochMs) log.documentTitle else prevDoc.title,
                    durationSeconds = prevDoc.durationSeconds + sec,
                    sentenceCount = prevDoc.sentenceCount + sent,
                    lastReadEpochMs = maxOf(prevDoc.lastReadEpochMs, log.updatedAtEpochMs)
                )
            }
        }

        val todayKey = formatDateKey(today)
        val todayPair = byDate[todayKey] ?: (0L to 0)

        // 연속 독서일 계산 (오늘 읽었으면 오늘부터, 오늘 아직 안 읽었으면 어제부터 연속일 유지)
        var streak = 0
        var cursor = if (hasActivity(byDate[todayKey])) today else today.minusDays(1)
        while (hasActivity(byDate[formatDateKey(cursor)])) {
            streak++
            cursor = cursor.minusDays(1)
        }

        val last7 = buildDailySeries(today, 7, byDate)
        val last30 = buildDailySeries(today, 30, byDate)

        // 최근 12주(84일) 독서 잔디 그리드
        val grassDays = 84
        val grassStart = today.minusDays((grassDays - 1).toLong())
        val rawGrass = (0 until grassDays).map { offset ->
            val d = grassStart.plusDays(offset.toLong())
            val key = formatDateKey(d)
            val pair = byDate[key] ?: (0L to 0)
            Triple(d, key, pair)
        }
        val maxGrassSec = rawGrass.maxOfOrNull { it.third.first } ?: 0L
        val maxGrassSent = rawGrass.maxOfOrNull { it.third.second } ?: 0
        val grassCells = rawGrass.map { (d, key, pair) ->
            val level = computeIntensityLevel(
                sec = pair.first,
                sent = pair.second,
                maxSec = maxGrassSec,
                maxSent = maxGrassSent
            )
            GrassCell(
                date = d,
                dateKey = key,
                durationSeconds = pair.first,
                sentenceCount = pair.second,
                intensityLevel = level
            )
        }

        val sortedDocs = byDoc.values.sortedWith(
            compareByDescending<DocumentReadingStat> { it.durationSeconds }
                .thenByDescending { it.sentenceCount }
                .thenByDescending { it.lastReadEpochMs }
        )

        return ReadingStatsSummary(
            todayDurationSeconds = todayPair.first,
            todaySentenceCount = todayPair.second,
            currentStreakDays = streak,
            thisMonthDurationSeconds = monthSec,
            thisMonthSentenceCount = monthSent,
            totalDurationSeconds = totalSec,
            totalSentenceCount = totalSent,
            last7Days = last7,
            last30Days = last30,
            grass12Weeks = grassCells,
            documentStats = sortedDocs
        )
    }

    private fun hasActivity(pair: Pair<Long, Int>?): Boolean {
        if (pair == null) return false
        return pair.first > 0L || pair.second > 0
    }

    private fun buildDailySeries(
        today: LocalDate,
        days: Int,
        byDate: Map<String, Pair<Long, Int>>
    ): List<DailyReadingStat> {
        val start = today.minusDays((days - 1).toLong())
        return (0 until days).map { i ->
            val d = start.plusDays(i.toLong())
            val key = formatDateKey(d)
            val pair = byDate[key] ?: (0L to 0)
            DailyReadingStat(
                date = d,
                dateKey = key,
                dayLabelKo = dayOfWeekKo(d.dayOfWeek),
                shortDateLabel = "${d.monthValue}/${d.dayOfMonth}",
                durationSeconds = pair.first,
                sentenceCount = pair.second
            )
        }
    }

    private fun computeIntensityLevel(
        sec: Long,
        sent: Int,
        maxSec: Long,
        maxSent: Int
    ): Int {
        if (sec <= 0L && sent <= 0) return 0
        val ratio = when {
            maxSec > 0L -> sec.toFloat() / maxSec.toFloat()
            maxSent > 0 -> sent.toFloat() / maxSent.toFloat()
            else -> 0f
        }
        return when {
            ratio <= 0.25f -> 1
            ratio <= 0.50f -> 2
            ratio <= 0.75f -> 3
            else -> 4
        }
    }
}
