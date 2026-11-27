package com.aryan.reader.shared

/** Below this, a comic has only been glanced at (cover, title page): it does not count as started. */
const val COMIC_STARTED_MIN_PERCENT = 7f

/**
 * The progress that decides whether a book is unread, being read or finished: 0 for a comic or manga
 * archive under [COMIC_STARTED_MIN_PERCENT]. The stored reading position is not affected, so such a
 * book still reopens where it was left.
 */
fun readingStatusProgress(type: FileType, progressPercentage: Float?): Float {
    val progress = progressPercentage ?: 0f
    return if (type in SharedFileCapabilities.comicArchiveTypes && progress < COMIC_STARTED_MIN_PERCENT) 0f else progress
}
