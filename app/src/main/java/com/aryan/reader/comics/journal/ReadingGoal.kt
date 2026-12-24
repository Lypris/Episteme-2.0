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

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class GoalKind { MINUTES, ALBUMS }

/** What the user wants to read each week. */
internal data class ReadingGoal(val kind: GoalKind, val target: Int) {
    fun done(summary: JournalSummary): Int = when (kind) {
        GoalKind.MINUTES -> (summary.weekMs / 60_000).toInt()
        GoalKind.ALBUMS -> summary.finishedThisWeek
    }
}

internal class ReadingGoalStore(private val prefs: SharedPreferences) {
    private val _goal = MutableStateFlow(read())
    val goal: StateFlow<ReadingGoal?> = _goal.asStateFlow()

    fun set(goal: ReadingGoal?) {
        prefs.edit {
            if (goal == null) {
                remove(KEY_KIND)
                remove(KEY_TARGET)
            } else {
                putString(KEY_KIND, goal.kind.name)
                putInt(KEY_TARGET, goal.target)
            }
        }
        _goal.value = goal
    }

    private fun read(): ReadingGoal? = runCatching {
        val kind = GoalKind.entries.firstOrNull { it.name == prefs.getString(KEY_KIND, null) } ?: return null
        ReadingGoal(kind, prefs.getInt(KEY_TARGET, 0)).takeIf { it.target > 0 }
    }.getOrNull()

    companion object {
        private const val KEY_KIND = "comics_goal_kind"
        private const val KEY_TARGET = "comics_goal_target"

        @Volatile private var instance: ReadingGoalStore? = null

        fun get(context: Context): ReadingGoalStore = instance ?: synchronized(this) {
            instance ?: ReadingGoalStore(context.applicationContext.getSharedPreferences("reader_user_prefs", Context.MODE_PRIVATE))
                .also { instance = it }
        }
    }
}
