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
package com.aryan.reader.discovery

import java.time.YearMonth

/** Why a volume of a series the user collects is suggested. */
internal enum class GapKind { MISSING, NEW, UPCOMING }

internal data class SeriesGap(val album: ComicAlbum, val kind: GapKind)

/** The numbered volumes of a series absent from the library; [owned] of [total] are present. */
internal data class SeriesGaps(val gaps: List<SeriesGap>, val owned: Int, val total: Int)

/** "05/2018" (bedetheque.com's dépôt légal) → 2018-05. */
internal fun albumMonth(date: String): YearMonth? = Regex("^(\\d{1,2})/(\\d{4})").find(date.trim())?.let {
    runCatching { YearMonth.of(it.groupValues[2].toInt(), it.groupValues[1].toInt()) }.getOrNull()
}

/**
 * The place of a tome in the series' numbered run: "7" → 7, "2'" (a variant) → 2. Specials
 * ("HS01", "INT01", "32Pub") are not part of it: an integrale or a hors-série is easily held
 * under another number, and suggesting them would mostly be noise.
 */
internal fun mainNumber(tome: String): Int? = Regex("^([0-9]+)'*$").matchEntire(tome.trim())?.groupValues?.get(1)?.toIntOrNull()

/**
 * The numbered volumes of [albums] (a series' bedetheque.com list) that the library lacks, given
 * the normalized tome codes it holds ([ownedTomes], see [ComicOwnershipIndex.ownedSeries]).
 * With an [omnibus] of the series in the library, the tomes before the first owned one count as
 * held by it ("Lady S." Intégrales 1-3 + tomes 14-17). A volume dated after [today] is upcoming,
 * one from the last twelve months new. Null when no numbered volume is owned: then the library's
 * numbering can't be trusted to tell what is missing.
 */
internal fun seriesGaps(albums: List<ComicAlbum>, ownedTomes: Set<String>, today: YearMonth, omnibus: Boolean = false): SeriesGaps? {
    val owned = ownedTomes.mapNotNull { Regex("^[0-9]+").find(it)?.value?.toIntOrNull() }.toSet()
    val numbered = albums.mapNotNull { album -> mainNumber(album.tome)?.let { it to album } }.distinctBy { it.first }
    if (owned.isEmpty() || numbered.none { it.first in owned }) return null
    val covered = if (omnibus) owned.min() else Int.MIN_VALUE
    val gaps = numbered.filter { it.first !in owned && it.first > covered }.map { (_, album) ->
        val month = albumMonth(album.date)
        SeriesGap(album, when {
            month == null -> GapKind.MISSING
            month > today -> GapKind.UPCOMING
            month >= today.minusMonths(12) -> GapKind.NEW
            else -> GapKind.MISSING
        })
    }
    return SeriesGaps(gaps, owned = numbered.size - gaps.size, total = numbered.size)
}

/**
 * The check kept for the series [name] under [key] ([seriesKey]), else the one saved under its
 * plain [normalizedSeries] before an article inside the name ("Tueur (Le) - Affaires d'État")
 * moved in the key: it stays usable while the site cannot be asked again.
 */
internal fun <T : Any> storedCheck(checks: Map<String, T>, key: String, name: String, answered: (T) -> Boolean): T? =
    checks[key]?.takeIf(answered) ?: checks[normalizedSeries(name)]?.takeIf(answered) ?: checks[key]

/**
 * Whether a library series name and a bedetheque.com series label are the same series, also
 * when one moved its article or prefix to the end: "Les Nombrils" / "Nombrils (Les)",
 * "Affaires D'État - Extrême Droite" / "Affaires d'État - Extrême droite".
 */
internal fun sameSeries(name: String, label: String): Boolean {
    val key = normalizedSeries(name)
    if (key.isBlank()) return false
    return key == normalizedSeries(label) || key == normalizedSeries(prefixFirst(label)) ||
        normalizedSeries(prefixFirst(name)) == normalizedSeries(label)
}

/**
 * The [labels] entry naming the series the library calls [name]: an exact [sameSeries] one,
 * else the only label made of the same words in another order ("Le tueur - Affaires d'état" /
 * "Tueur (Le) - Affaires d'État"). Several such labels are ambiguous: none is chosen.
 */
internal fun matchSeries(name: String, labels: List<String>): String? {
    labels.firstOrNull { sameSeries(name, it) }?.let { return it }
    val words = normalizedSeries(name).split(' ').filter(String::isNotBlank).sorted()
    if (words.isEmpty()) return null
    return labels.filter { normalizedSeries(it).split(' ').filter(String::isNotBlank).sorted() == words }.singleOrNull()
}

/** "Nombrils (Les)" → "Les Nombrils", "Blake et Mortimer (Les Aventures de)" → "Les Aventures de Blake et Mortimer". */
private fun prefixFirst(label: String): String =
    Regex("^(.+?)\\s*\\(([^()]{1,24})\\)$").matchEntire(label.trim())?.let { "${it.groupValues[2]} ${it.groupValues[1]}" } ?: label

/**
 * Terms for the site's series lookup, a prefix match that lists "Les Nombrils" as "Nombrils (Les)":
 * the name without its leading article, then — for "Buck Danny - L'Intégrale", which the site calls
 * "Buck Danny (L'intégrale)" — only what precedes the first " - " or " (".
 */
internal fun seriesLookupTerms(name: String): List<String> {
    val term = name.trim().replace(Regex("^((les|la|le)\\s+|l['’]\\s*)", RegexOption.IGNORE_CASE), "").trim()
    val head = term.split(" - ", " (").first().trim()
    return listOf(term, head).filter(String::isNotBlank).distinct()
}
