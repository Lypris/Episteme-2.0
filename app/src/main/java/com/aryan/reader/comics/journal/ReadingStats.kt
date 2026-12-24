/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader.comics.journal

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.ceil

/** The reading time of the days [start]..[end]. */
internal data class JournalPeriod(val start: LocalDate, val end: LocalDate, val ms: Long)

internal data class HeatDay(val date: LocalDate, val ms: Long)

internal data class SeriesReading(val name: String, val ms: Long, val albums: Int)

/** The time spent on one book, over [sessions] sittings. */
internal data class BookReading(val ms: Long, val sessions: Int)

internal fun bookReading(sessions: List<ReadingSession>, bookId: String): BookReading {
    val own = sessions.filter { it.bookId == bookId }
    return BookReading(own.sumOf { it.durationMs }, own.size)
}

/** Weeks start on Monday in French, also when the app's language carries no country. */
internal fun firstDayOfWeek(locale: Locale): DayOfWeek =
    if (locale.language == "fr" && locale.country.isEmpty()) DayOfWeek.MONDAY else WeekFields.of(locale).firstDayOfWeek

/**
 * A session's time shared between the days it spans, in proportion to the part of its span that
 * falls on each: only the start, the end and the active total are known.
 */
internal fun ReadingSession.msPerDay(zone: ZoneId): List<Pair<LocalDate, Long>> {
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val firstDay = day(startedAt)
    val lastDay = day(maxOf(startedAt, endedAt))
    // A span of days means the device's clock was changed: the start is the best guess.
    if (firstDay == lastDay || endedAt - startedAt > MAX_SPAN_MS) return listOf(firstDay to durationMs)
    var left = durationMs
    return generateSequence(firstDay) { it.plusDays(1) }.takeWhile { !it.isAfter(lastDay) }.map { date ->
        val from = maxOf(startedAt, date.atStartOfDay(zone).toInstant().toEpochMilli())
        val to = minOf(endedAt, date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        val share = if (date == lastDay) left else (durationMs.toDouble() * (to - from) / (endedAt - startedAt)).toLong()
        left -= share
        date to share
    }.filter { it.second > 0 }.toList()
}

private const val MAX_SPAN_MS = 48 * 60 * 60_000L
/** An album counts in the average when the journal saw at least this part of it. */
private const val SEEN_WHOLE = 0.8

/** The figures of the journal, as seen at [now] in [zone]. Pages and finished albums belong to the day a session ends. */
internal class ReadingStats(
    private val sessions: List<ReadingSession>,
    private val zone: ZoneId,
    now: Instant,
    private val firstDayOfWeek: DayOfWeek,
) {
    val today: LocalDate = now.atZone(zone).toLocalDate()
    private val perDay: Map<LocalDate, Long> = HashMap<LocalDate, Long>().apply {
        sessions.forEach { session -> session.msPerDay(zone).forEach { (day, ms) -> merge(day, ms) { a, b -> a + b } } }
    }

    private fun endDay(session: ReadingSession) = Instant.ofEpochMilli(session.endedAt).atZone(zone).toLocalDate()
    private fun weekOf(day: LocalDate) = day.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))

    fun msOn(day: LocalDate): Long = perDay[day] ?: 0L
    fun msBetween(from: LocalDate, to: LocalDate): Long = perDay.entries.sumOf { (day, ms) -> if (day in from..to) ms else 0L }
    private fun period(from: LocalDate, to: LocalDate) = JournalPeriod(from, to, msBetween(from, to))

    /** The last [count] days, weeks or months, the current one last. */
    fun days(count: Int): List<JournalPeriod> = (count - 1 downTo 0).map { today.minusDays(it.toLong()).let { day -> period(day, day) } }
    fun weeks(count: Int): List<JournalPeriod> = (count - 1 downTo 0).map {
        val start = weekOf(today).minusWeeks(it.toLong())
        period(start, start.plusDays(6))
    }
    fun months(count: Int): List<JournalPeriod> = (count - 1 downTo 0).map {
        val start = today.withDayOfMonth(1).minusMonths(it.toLong())
        period(start, start.plusMonths(1).minusDays(1))
    }

    val readToday: Boolean get() = msOn(today) > 0

    /** Days read in a row up to today, or to yesterday while today can still go on with them. */
    fun currentStreak(): Int {
        val last = if (readToday) today else today.minusDays(1)
        return generateSequence(last) { it.minusDays(1) }.takeWhile { msOn(it) > 0 }.count()
    }

    fun longestStreak(): Int {
        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        perDay.filterValues { it > 0 }.keys.sorted().forEach { day ->
            run = if (previous?.plusDays(1) == day) run + 1 else 1
            longest = maxOf(longest, run)
            previous = day
        }
        return longest
    }

    /** Different albums finished in the days [from]..[to]: finishing one again soon after does not count twice. */
    fun finishedBetween(from: LocalDate, to: LocalDate): Int =
        sessions.filter { it.finished && endDay(it) in from..to }.distinctBy { it.bookId }.size
    fun finishedThisWeek(): Int = finishedBetween(weekOf(today), today)
    fun finishedThisMonth(): Int = finishedBetween(today.withDayOfMonth(1), today)
    fun finishedThisYear(): Int = finishedBetween(today.withDayOfYear(1), today)

    fun pagesThisYear(): Int = today.withDayOfYear(1).let { from -> sessions.filter { endDay(it) in from..today }.sumOf { it.pagesSeen } }

    /** The time an album takes until first finished; those mostly read before the journal began are left out. */
    fun averageAlbumMs(): Long? = sessions.groupBy { it.bookId }.values.mapNotNull { own ->
        val byDate = own.sortedBy { it.startedAt }
        val end = byDate.indexOfFirst { it.finished }
        if (end < 0) return@mapNotNull null
        val reading = byDate.subList(0, end + 1)
        reading.sumOf { it.durationMs }.takeIf { reading.sumOf { it.pagesSeen } >= reading.last().pageCount * SEEN_WHOLE }
    }.takeIf { it.isNotEmpty() }?.average()?.toLong()

    fun msPerPage(): Long? {
        val pages = sessions.sumOf { it.pagesSeen }
        return if (pages == 0) null else sessions.sumOf { it.durationMs } / pages
    }

    /** The series read the longest. */
    fun topSeries(count: Int): List<SeriesReading> = sessions.filter { !it.series.isNullOrBlank() }
        .groupBy { it.series.orEmpty().trim().lowercase() }.values
        .map { own ->
            SeriesReading(own.last().series.orEmpty().trim(), own.sumOf { it.durationMs }, own.distinctBy { it.bookId }.size)
        }
        .sortedWith(compareByDescending<SeriesReading> { it.ms }.thenBy { it.name }).take(count)

    /** The last [count] weeks, one list of seven days each; null for the days to come. */
    fun heatMap(count: Int): List<List<HeatDay?>> = weeks(count).map { week ->
        (0L..6L).map { offset -> week.start.plusDays(offset).takeIf { !it.isAfter(today) }?.let { HeatDay(it, msOn(it)) } }
    }
}

/** Everything the journal's screen and card show, computed once off the main thread. */
internal data class JournalSummary(
    val today: LocalDate,
    val days: List<JournalPeriod>,
    val weeks: List<JournalPeriod>,
    val months: List<JournalPeriod>,
    val heatMap: List<List<HeatDay?>>,
    val readToday: Boolean,
    val streak: Int,
    val longestStreak: Int,
    val finishedThisWeek: Int,
    val finishedThisMonth: Int,
    val finishedThisYear: Int,
    val pagesThisYear: Int,
    val averageAlbumMs: Long?,
    val msPerPage: Long?,
    val topSeries: List<SeriesReading>,
) {
    val weekMs: Long get() = weeks.last().ms
    val previousWeekMs: Long get() = weeks[weeks.size - 2].ms
}

internal const val HEAT_WEEKS = 26

internal fun journalSummary(sessions: List<ReadingSession>, zone: ZoneId, now: Instant, firstDayOfWeek: DayOfWeek): JournalSummary {
    val stats = ReadingStats(sessions, zone, now, firstDayOfWeek)
    return JournalSummary(
        today = stats.today, days = stats.days(7), weeks = stats.weeks(4), months = stats.months(12),
        heatMap = stats.heatMap(HEAT_WEEKS), readToday = stats.readToday, streak = stats.currentStreak(),
        longestStreak = stats.longestStreak(), finishedThisWeek = stats.finishedThisWeek(),
        finishedThisMonth = stats.finishedThisMonth(), finishedThisYear = stats.finishedThisYear(),
        pagesThisYear = stats.pagesThisYear(), averageAlbumMs = stats.averageAlbumMs(), msPerPage = stats.msPerPage(),
        topSeries = stats.topSeries(5),
    )
}

/** The chart's time axis: [lines] steps of [step] minutes above zero. */
internal data class JournalAxis(val step: Int, val lines: Int) {
    val max: Int get() = step * lines
}

private val AXIS_STEPS = listOf(5, 10, 15, 30, 60, 120, 180, 300, 600)

internal fun journalAxis(maxMs: Long): JournalAxis {
    val minutes = ceil(maxMs / 60_000.0).toInt().coerceAtLeast(1)
    val step = AXIS_STEPS.firstOrNull { it * 4 >= minutes } ?: (ceil(minutes / 2400.0).toInt() * 600)
    return JournalAxis(step, ceil(minutes / step.toDouble()).toInt())
}

/** 0 for no reading, then 1..4 by quarter hours up to an hour. */
internal fun heatLevel(ms: Long): Int = when {
    ms <= 0 -> 0
    ms < 15 * 60_000L -> 1
    ms < 30 * 60_000L -> 2
    ms < 60 * 60_000L -> 3
    else -> 4
}
