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

/** A finished book: the read-status filters, badges, statistics and series all test for this. */
const val READ_COMPLETE_PERCENT = 100f

/**
 * From this progress on, the reader offers to mark the book as read: the last pages of an album are
 * often not story pages (ads, extras, back matter), so reaching the very last one is not required.
 */
const val MARK_AS_READ_MIN_PERCENT = 90f

/** Whether the reader should offer "mark as read": far enough in, and not already finished. */
fun canMarkAsRead(progressPercentage: Float?): Boolean {
    val progress = progressPercentage ?: return false
    return progress >= MARK_AS_READ_MIN_PERCENT && progress < READ_COMPLETE_PERCENT
}

/**
 * The progress to store when the reader moves to a page worth [newProgress]. A book already finished
 * (read to the end, or marked as read) stays finished while its last pages are browsed, so a mark made
 * at 90% is not undone by the next page turn; going back under [MARK_AS_READ_MIN_PERCENT] stores the
 * page's own progress, as before.
 */
fun progressKeepingFinished(storedProgress: Float?, newProgress: Float): Float {
    val finished = (storedProgress ?: 0f) >= READ_COMPLETE_PERCENT
    return if (finished && newProgress >= MARK_AS_READ_MIN_PERCENT) READ_COMPLETE_PERCENT else newProgress
}
