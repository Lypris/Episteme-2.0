package com.aryan.reader.comics.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class ReadingStatsTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val minute = 60_000L
    private var ids = 0

    private fun at(text: String) = LocalDateTime.parse(text).atZone(paris).toInstant()

    private fun session(
        start: String, minutes: Long, end: String? = null, book: String = "book", series: String? = null,
        finished: Boolean = false, pages: String = "0-9", count: Int = 48,
    ): ReadingSession {
        val from = at(start).toEpochMilli()
        return ReadingSession("s${ids++}", book, book, series, from, end?.let { at(it).toEpochMilli() } ?: (from + minutes * minute),
            minutes * minute, 0, 9, pages, count, finished)
    }

    private fun stats(now: String, vararg sessions: ReadingSession, first: DayOfWeek = DayOfWeek.MONDAY) =
        ReadingStats(sessions.toList(), paris, at(now), first)

    private fun day(text: String) = LocalDate.parse(text)

    @Test fun aSessionAcrossMidnightIsSharedBetweenTheDays() {
        val stats = stats("2026-12-24T12:00", session("2026-12-23T23:30", 40, end = "2026-12-24T00:30"))
        assertEquals(20 * minute, stats.msOn(day("2026-12-23")))
        assertEquals(20 * minute, stats.msOn(day("2026-12-24")))
        assertEquals(2, stats.currentStreak())
        val justBefore = stats("2026-12-23T23:59", session("2026-12-23T23:00", 59))
        assertEquals(59 * minute, justBefore.msOn(day("2026-12-23")))
        assertEquals(0L, justBefore.msOn(day("2026-12-24")))
    }

    @Test fun daysOfTwentyThreeAndTwentyFiveHoursStayWhole() {
        // Paris moves to summer time on 29 March 2026 and back on 25 October 2026.
        listOf("2026-03-28", "2026-03-29", "2026-10-24", "2026-10-25").forEach { date ->
            val night = session("${date}T23:50", 20, end = "${day(date).plusDays(1)}T00:10")
            assertEquals(date, listOf(day(date) to 10 * minute, day(date).plusDays(1) to 10 * minute), night.msPerDay(paris))
        }
        val spring = stats("2026-03-30T10:00", session("2026-03-28T10:00", 5), session("2026-03-29T10:00", 5), session("2026-03-30T00:01", 5))
        assertEquals(3, spring.currentStreak())
        assertEquals(15 * minute, spring.days(3).sumOf { it.ms })
    }

    @Test fun anAbsurdSpanGoesToItsFirstDay() {
        val odd = session("2020-01-01T10:00", 5, end = "2026-12-24T10:00")
        assertEquals(listOf(day("2020-01-01") to 5 * minute), odd.msPerDay(paris))
    }

    @Test fun weeksStartOnTheGivenDay() {
        // 20 December 2026 is a Sunday.
        val sunday = session("2026-12-20T15:00", 30)
        val monday = session("2026-12-21T15:00", 10)
        val french = stats("2026-12-24T12:00", sunday, monday).weeks(2)
        assertEquals(day("2026-12-21"), french.last().start)
        assertEquals(day("2026-12-27"), french.last().end)
        assertEquals(listOf(30 * minute, 10 * minute), french.map { it.ms })
        val american = stats("2026-12-24T12:00", sunday, monday, first = DayOfWeek.SUNDAY).weeks(2)
        assertEquals(listOf(0L, 40 * minute), american.map { it.ms })
        assertEquals(DayOfWeek.MONDAY, firstDayOfWeek(Locale.FRENCH))
        assertEquals(DayOfWeek.MONDAY, firstDayOfWeek(Locale.FRANCE))
        assertEquals(DayOfWeek.SUNDAY, firstDayOfWeek(Locale.US))
    }

    @Test fun monthsAreCalendarMonths() {
        val months = stats("2026-03-31T12:00", session("2026-02-28T10:00", 7), session("2026-03-01T10:00", 9)).months(12)
        assertEquals(12, months.size)
        assertEquals(day("2025-04-01"), months.first().start)
        assertEquals(day("2026-02-01") to day("2026-02-28"), months[10].let { it.start to it.end })
        assertEquals(listOf(7 * minute, 9 * minute), months.takeLast(2).map { it.ms })
    }

    @Test fun aStreakLivesUntilADayIsMissed() {
        val read = arrayOf(session("2026-12-10T10:00", 5), session("2026-12-11T10:00", 5), session("2026-12-12T10:00", 5),
            session("2026-12-21T10:00", 5), session("2026-12-22T10:00", 5))
        assertEquals(2, stats("2026-12-22T23:00", *read).currentStreak())
        val next = stats("2026-12-23T08:00", *read)
        assertEquals(2, next.currentStreak())
        assertFalse(next.readToday)
        assertEquals(0, stats("2026-12-24T08:00", *read).currentStreak())
        assertEquals(3, next.longestStreak())
        assertEquals(0, stats("2026-12-24T08:00").longestStreak())
    }

    @Test fun finishedAlbumsCountOncePerPeriod() {
        val stats = stats("2026-12-24T12:00",
            session("2025-12-31T10:00", 30, book = "old", finished = true),
            session("2026-02-01T10:00", 30, book = "a", finished = true),
            session("2026-12-02T10:00", 30, book = "b", finished = true),
            session("2026-12-23T10:00", 30, book = "c", finished = true),
            session("2026-12-23T11:00", 1, book = "c", finished = true),
            session("2026-12-24T10:00", 30, book = "d"))
        assertEquals(1, stats.finishedThisWeek())
        assertEquals(2, stats.finishedThisMonth())
        assertEquals(3, stats.finishedThisYear())
        assertEquals(50, stats.pagesThisYear())
    }

    @Test fun theAverageAlbumLeavesOutThoseTheJournalDidNotSeeWhole() {
        val whole = arrayOf(
            session("2026-12-01T10:00", 20, book = "a", pages = "0-23"),
            session("2026-12-02T10:00", 30, book = "a", pages = "23-47", finished = true),
            session("2026-12-03T10:00", 99, book = "a"))
        val tail = session("2026-12-04T10:00", 2, book = "b", pages = "44-47", finished = true)
        assertEquals(50 * minute, stats("2026-12-24T12:00", *whole, tail).averageAlbumMs())
        assertNull(stats("2026-12-24T12:00", tail).averageAlbumMs())
        assertNull(stats("2026-12-24T12:00").msPerPage())
        assertEquals(minute / 2, stats("2026-12-24T12:00", session("2026-12-01T10:00", 5)).msPerPage())
    }

    @Test fun seriesAreRankedByTime() {
        val top = stats("2026-12-24T12:00",
            session("2026-12-01T10:00", 20, book = "a", series = "Blacksad"),
            session("2026-12-02T10:00", 25, book = "b", series = "blacksad "),
            session("2026-12-03T10:00", 40, book = "c", series = "Gaston"),
            session("2026-12-04T10:00", 90, book = "d")).topSeries(5)
        assertEquals(listOf(SeriesReading("blacksad", 45 * minute, 2), SeriesReading("Gaston", 40 * minute, 1)), top)
        assertEquals(BookReading(20 * minute, 1), bookReading(listOf(session("2026-12-01T10:00", 20, book = "a")), "a"))
    }

    @Test fun theHeatMapEndsToday() {
        val weeks = stats("2026-12-24T12:00", session("2026-12-24T10:00", 20)).heatMap(12)
        assertEquals(12, weeks.size)
        assertTrue(weeks.dropLast(1).all { week -> week.all { it != null } })
        assertEquals(HeatDay(day("2026-12-24"), 20 * minute), weeks.last()[3])
        assertEquals(listOf(null, null, null), weeks.last().drop(4))
        assertEquals(listOf(0, 1, 2, 3, 4), listOf(0L, 1L, 15 * minute, 30 * minute, 60 * minute).map(::heatLevel))
    }

    @Test fun theAxisCoversTheLongestBarInAtMostFourSteps() {
        assertEquals(JournalAxis(5, 1), journalAxis(0))
        assertEquals(JournalAxis(5, 4), journalAxis(20 * minute))
        assertEquals(JournalAxis(10, 3), journalAxis(20 * minute + 1))
        assertEquals(JournalAxis(60, 3), journalAxis(150 * minute))
        assertEquals(JournalAxis(1200, 3), journalAxis(3000 * minute))
        assertTrue((1L..3000L).all { journalAxis(it * minute).let { axis -> axis.max >= it && axis.lines <= 4 } })
    }

    @Test fun theSummaryComparesWithTheWeekBefore() {
        val summary = journalSummary(listOf(session("2026-12-18T10:00", 30), session("2026-12-22T10:00", 45)),
            paris, at("2026-12-24T12:00"), DayOfWeek.MONDAY)
        assertEquals(45 * minute, summary.weekMs)
        assertEquals(30 * minute, summary.previousWeekMs)
        assertEquals(45, ReadingGoal(GoalKind.MINUTES, 60).done(summary))
        assertEquals(0, ReadingGoal(GoalKind.ALBUMS, 2).done(summary))
    }
}
