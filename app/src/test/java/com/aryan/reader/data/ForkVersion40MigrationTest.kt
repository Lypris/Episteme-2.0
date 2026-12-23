package com.aryan.reader.data

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.aryan.reader.discovery.ComicAlbum
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

/**
 * Until 1.0.57+012 the fork's own database version 40 held the wishlist and the comic columns;
 * upstream gave the same number to its narration table. Such an installed database must reach the
 * current version with everything in it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ForkVersion40MigrationTest {
    @Test fun forkVersion40KeepsLibraryWishlistAndComicMetadata() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val name = "fork-40-${UUID.randomUUID()}"
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(
                AppDatabase.MIGRATION_40_41, AppDatabase.MIGRATION_41_42,
                AppDatabase.MIGRATION_42_43, AppDatabase.MIGRATION_43_44,
            ).allowMainThreadQueries().build()
        val original = open()
        original.openHelper.writableDatabase.execSQL("""
            INSERT INTO recent_files (bookId, type, displayName, timestamp, title, isRecent, isAvailable,
                lastModifiedTimestamp, isDeleted, isReflowPreferred, fileSize, lastPage, progressPercentage,
                seriesNumber, publicationDate, publisher, writer, penciller)
            VALUES ('comic', 'CBZ', 'comic', 123, 'Keep title', 1, 1, 123, 0, 0, 456, 12, 42.5,
                '32Pub', '1998-05', 'Dupuis', 'A writer', 'A penciller')
        """)
        val wish = WishlistEntity.fromAlbum(ComicAlbum("https://www.bedetheque.com/BD-Test-100.html", "Saved"))
        original.wishlistDao().add(wish)
        original.close()

        // Back to the fork's version 40: no table or index of upstream's 40..43.
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            listOf("media_overlay_narration_progress", "reading_progress", "audiobook_chapters", "audiobook_parts", "audiobooks")
                .forEach { table -> it.execSQL("DROP TABLE `$table`") }
            listOf("isDeleted_timestamp", "uriString", "sourceFolderUri")
                .forEach { index -> it.execSQL("DROP INDEX `index_recent_files_$index`") }
            it.execSQL("""
                CREATE TABLE audiobooks (bookId TEXT NOT NULL PRIMARY KEY, filePath TEXT NOT NULL, format TEXT NOT NULL,
                    title TEXT NOT NULL, author TEXT, album TEXT, narrator TEXT, durationMs INTEGER NOT NULL,
                    positionMs INTEGER NOT NULL, playbackSpeed REAL NOT NULL, coverPath TEXT, addedAt INTEGER NOT NULL)
            """)
            it.version = 40
            it.execSQL("UPDATE room_master_table SET identity_hash = 'fork-version-40'")
        }

        // Room checks every table against the entities here, and fails if one is missing or differs.
        val db = open()
        try {
            val comic = requireNotNull(db.recentFileDao().getFileByBookId("comic"))
            assertEquals("Keep title", comic.title)
            assertEquals(12, comic.lastPage)
            assertEquals(42.5f, comic.progressPercentage)
            assertEquals("32Pub", comic.seriesNumber)
            assertEquals("1998-05", comic.publicationDate)
            assertEquals("Dupuis", comic.publisher)
            assertEquals("A writer", comic.writer)
            assertEquals("A penciller", comic.penciller)
            assertEquals(wish, db.wishlistDao().observeAll().first().single())
            assertTrue(db.readingProgressDao().getAll().size <= 1)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
