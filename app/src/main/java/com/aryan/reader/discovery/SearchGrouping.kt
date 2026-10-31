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

/** Marks an edition in a language bedetheque.com does not name, or several ("en langues étrangères"). */
internal const val OTHER_LANGUAGE = "*"

private val languageNames = mapOf(
    "anglais" to "en", "allemand" to "de", "espagnol" to "es", "italien" to "it", "portugais" to "pt",
    "neerlandais" to "nl", "flamand" to "nl", "danois" to "da", "suedois" to "sv", "norvegien" to "no",
    "finnois" to "fi", "islandais" to "is", "polonais" to "pl", "tcheque" to "cs", "slovaque" to "sk",
    "hongrois" to "hu", "roumain" to "ro", "bulgare" to "bg", "grec" to "el", "turc" to "tr",
    "russe" to "ru", "ukrainien" to "uk", "serbe" to "sr", "croate" to "hr", "slovene" to "sl",
    "chinois" to "zh", "japonais" to "ja", "coreen" to "ko", "arabe" to "ar", "hebreu" to "he",
    "indonesien" to "id", "vietnamien" to "vi", "thai" to "th", "hindi" to "hi", "persan" to "fa",
    "latin" to "la", "esperanto" to "eo", "catalan" to "ca", "basque" to "eu", "breton" to "br",
    "occitan" to "oc", "corse" to "co", "alsacien" to "gsw", "wallon" to "wa", "picard" to "pcd",
    "gallo" to "gal", "creole" to "cr",
)
private val languageMark = Regex("\\(en ([^()]+)\\)")
// Translated series that bedetheque.com names by their own title instead: "Tintin (The Adventures of)".
private val translatedTitles = listOf(
    Regex("\\(the adventures of\\)") to "en",
    Regex("\\((las|los) aventuras de\\)") to "es",
    Regex("\\((as|os) aventuras de\\)") to "pt",
    Regex("\\(le avventure di\\)") to "it",
    Regex("\\(die abenteuer von\\)") to "de",
    Regex("\\(de avonturen van\\)") to "nl",
)

/**
 * The language of an edition, from its bedetheque.com series label: "Murena (en portugais)" → pt,
 * "Murena" → fr (the site's default), "Astérix (en langues régionales)" → [OTHER_LANGUAGE].
 * Null when the album did not come from bedetheque.com (an Open Library result).
 */
internal fun editionLanguage(album: ComicAlbum): String? {
    if (album.bedethequeUrl.startsWith(OPEN_LIBRARY_SCHEME)) return null
    return markedLanguage(album.series) ?: guessedLanguage("${album.series} ${album.title}") ?: "fr"
}

/** The language a series label states: "(en portugais)", "(The Adventures of)"; else null. */
private fun markedLanguage(series: String): String? {
    val label = normalized(series)
    languageMark.findAll(label).forEach { mark ->
        val name = mark.groupValues[1].trim()
        return languageNames[name] ?: OTHER_LANGUAGE
    }
    return translatedTitles.firstOrNull { it.first.containsMatchIn(label) }?.second
}

// Words that mark a language and are rare in French titles. "de", "la", "en" are shared: left out.
private val markerWords = mapOf(
    "fr" to setOf("le", "les", "du", "des", "et", "un", "une", "au", "aux", "sur", "dans", "pour", "l", "d"),
    "it" to setOf("il", "della", "delle", "dello", "degli", "dei", "di", "del", "gli", "e", "nel", "nella"),
    "es" to setOf("el", "los", "las", "del", "y", "una", "con"),
    "pt" to setOf("o", "os", "da", "das", "do", "dos", "e", "um", "uma", "em", "com"),
    "en" to setOf("the", "of", "and", "in", "on", "an", "to"),
    "de" to setOf("der", "die", "das", "und", "von", "im", "ein", "eine", "mit"),
    "nl" to setOf("het", "van", "een", "op", "met"),
)

/**
 * A translation bedetheque.com files under its own title without "(en …)", as "Blake e
 * Mortimer (Alessandro Editore) - Il mistero della grande piramide": the language whose marker
 * words appear at least twice and more often than French ones. Null when nothing stands out.
 */
internal fun guessedLanguage(text: String): String? {
    val words = BedethequeParser.words(text)
    val scores = markerWords.mapValues { (_, marks) -> words.count { it in marks } }
    val (best, score) = scores.filterKeys { it != "fr" }.maxByOrNull { it.value } ?: return null
    return best.takeIf { score >= 2 && score > scores.getValue("fr") }
}

/** 0 for the app's language, 1 for French (the site's own), 2 for any other. */
internal fun languageRank(language: String?, appLanguage: String): Int = when (language) {
    null -> 1
    appLanguage -> 0
    "fr" -> 1
    else -> 2
}

/**
 * One album as a search shows it: [editions] of it in any language or printing, [main] the one
 * shown (the library's own, else the best ranked). [owned] is the library's copy, if any.
 */
internal data class AlbumGroup(val main: OwnedAlbum, val editions: List<OwnedAlbum>, val rank: Int) {
    val key: String get() = main.album.bedethequeUrl
    val owned: OwnedAlbum? get() = editions.firstOrNull { it.localBook != null }
}

/** The groups to list first and those in [OTHER_LANGUAGE]s or other languages, each in site order. */
internal data class GroupedResults(val preferred: List<AlbumGroup> = emptyList(), val others: List<AlbumGroup> = emptyList()) {
    val size: Int get() = preferred.size + others.size
}

/**
 * The series of a search hit with its edition qualifiers dropped: "Murena (Le Soir)" and
 * "Murena (en portugais)" are Murena, "Nombrils (Les)" stays Les Nombrils.
 */
internal fun baseSeries(label: String): String {
    var value = label.trim()
    while (true) {
        val article = Regex("^(.+?)\\s*\\((les|la|le|l['’])\\)$", RegexOption.IGNORE_CASE).matchEntire(value)
        if (article != null) return seriesKey(value)
        val next = value.replace(Regex("\\s*\\([^()]*\\)$"), "")
        if (next == value || next.isBlank()) return seriesKey(value)
        value = next
    }
}

/**
 * The language of each unmarked series label whose albums are mostly guessed as one: the albums
 * of "Blake e Mortimer (Alessandro Editore)" are all Italian, "S.O.S. Meteore" too, though its
 * title alone says too little.
 */
internal fun labelLanguages(albums: List<ComicAlbum>): Map<String, String> =
    albums.filter { !it.bedethequeUrl.startsWith(OPEN_LIBRARY_SCHEME) && markedLanguage(it.series) == null }
        .groupBy { it.series }.mapNotNull { (label, members) ->
        val guesses = members.mapNotNull { guessedLanguage("${it.series} ${it.title}") }
        val (language, count) = guesses.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return@mapNotNull null
        // Most titles are too short to tell ("La Trappola Diabolica"): those that tell decide.
        (label to language).takeIf { count >= 2 && count * 2 > guesses.size }
    }.toMap()

/** "1Livre I" → "1", "3R2024" → "3", "INT1" → "int1", "HS" → "hs". */
private fun volumeCode(tome: String): String {
    val code = tome.trim().lowercase().removePrefix("#")
    Regex("^([0-9]+)").find(code)?.let { return it.groupValues[1].trimStart('0').ifEmpty { "0" } }
    return normalizedTome(code) ?: code
}

/**
 * [albums] as one group per album: the editions that share a series (without its edition
 * qualifiers), a volume number and a title. Groups in [appLanguage] or French come first;
 * the order within each part is the site's.
 */
internal fun groupEditions(albums: List<OwnedAlbum>, appLanguage: String): GroupedResults {
    val labelLanguage = labelLanguages(albums.map { it.album })
    fun language(album: ComicAlbum) = labelLanguage[album.series] ?: editionLanguage(album)
    // The main run of a series is the label with the most numbered albums: "Blake et Mortimer
    // (Les Aventures de)" #1-#30 before "(Divers)", dated or "TT", and its printing is shown.
    val labelWeight = albums.groupingBy { it.album.series }
        .fold(0) { count, hit -> if (mainNumber(hit.album.tome.removePrefix("#")) != null) count + 1 else count }
    fun weight(hit: OwnedAlbum) = labelWeight[hit.album.series] ?: 0
    val groups = LinkedHashMap<Triple<String, String, String>, MutableList<IndexedValue<OwnedAlbum>>>()
    albums.withIndex().forEach { entry ->
        val album = entry.value.album
        val key = if (album.bedethequeUrl.startsWith(OPEN_LIBRARY_SCHEME)) Triple(album.bedethequeUrl, "", "")
            else Triple(baseSeries(album.series), volumeCode(album.tome), normalizedSeries(album.title))
        groups.getOrPut(key) { mutableListOf() }.add(entry)
    }
    val built = groups.values.map { members ->
        val ranked = members.sortedWith(compareBy<IndexedValue<OwnedAlbum>> { if (it.value.localBook != null) 0 else 1 }
            .thenBy { languageRank(language(it.value.album), appLanguage) }
            .thenByDescending { weight(it.value) }.thenBy { it.index })
        val rank = members.minOf { languageRank(language(it.value.album), appLanguage) }
        IndexedValue(members.first().index, AlbumGroup(ranked.first().value, ranked.map { it.value }, rank))
    }
    val (preferred, others) = built.partition { it.value.rank < 2 }
    val order = compareBy<IndexedValue<AlbumGroup>> { it.value.rank }
        // By its best edition: an album owned in a small printing keeps its place in the main run.
        .thenByDescending { group -> group.value.editions.maxOf(::weight) }.thenBy { it.index }
    return GroupedResults(preferred.sortedWith(order).map { it.value }, others.sortedWith(order).map { it.value })
}
