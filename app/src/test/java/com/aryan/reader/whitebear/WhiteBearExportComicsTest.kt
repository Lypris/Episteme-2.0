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
package com.aryan.reader.whitebear

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
class WhiteBearExportComicsTest {

    @Test
    fun `the backup brings back the favourite pages, the journal and the ratings`() {
        val context: Application = RuntimeEnvironment.getApplication()
        val comics = File(context.filesDir, "comics").apply { mkdirs() }
        val files = mapOf("favorites.json" to "[1]", "journal.jsonl" to "{}\n{}\n", "ratings.json" to "{\"a\":4}")
        files.forEach { (name, text) -> File(comics, name).writeText(text) }
        val category = setOf(WhiteBearExport.Cat.LIBRARY_ANNOTATIONS)

        val zip = ByteArrayOutputStream()
        WhiteBearExport.export(context, category, zip)
        comics.deleteRecursively()
        WhiteBearExport.import(context, { zip.toByteArray().inputStream() }, category)

        assertEquals(files, comics.listFiles().orEmpty().associate { it.name to it.readText() })
    }
}
