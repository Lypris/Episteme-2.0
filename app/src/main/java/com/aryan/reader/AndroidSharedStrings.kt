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
package com.aryan.reader

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.aryan.reader.shared.ui.SharedStringResolver

/**
 * Fork: the shared (multiplatform) screens ask for their text by Android resource name —
 * `readerString("tab_shelves", "Shelves")` — and show their built-in English unless a resolver
 * answers. Upstream provided one only on the settings hub, and only for literals, so on Android
 * most shared screens stayed in English whatever the language. This one answers from the app's
 * own (translated) resources; [literal] maps the English literals a screen passes through
 * `readerLiteral`.
 */
@SuppressLint("DiscouragedApi") // names come from the shared code: there is no R field to use
internal fun androidSharedStringResolver(context: Context, literal: (String) -> Int? = { null }): SharedStringResolver {
    val resources = context.resources
    val ids = HashMap<String, Int>()
    fun id(name: String, type: String): Int? = ids.getOrPut("$type/$name") {
        resources.getIdentifier(name, type, context.packageName)
    }.takeIf { it != 0 }
    return SharedStringResolver(
        resolve = { name -> id(name, "string")?.let(resources::getString) },
        resolveQuantity = { name, quantity -> id(name, "plurals")?.let { resources.getQuantityString(it, quantity) } },
        resolveLiteral = { text ->
            (literal(text) ?: FORK_LITERALS[text]?.let { id(it, "string") })?.let(resources::getString)
        },
    )
}

/** The resolver for the current context; rebuilt when the language (configuration) changes. */
@Composable
internal fun rememberAndroidSharedStringResolver(): SharedStringResolver {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { androidSharedStringResolver(context) }
}

/** English literals of the settings hub (SettingsHubModels) that upstream's map does not cover. */
private val FORK_LITERALS = mapOf(
    "TTS & AI" to "fork_hub_tts_ai",
    "TTS" to "fork_hub_tts",
    "Global voice, speech replacements, keys, and reader AI" to "fork_hub_tts_ai_summary",
    "Global voice, speech behavior, and TTS replacements" to "fork_hub_tts_summary",
    "Sync" to "fork_hub_sync",
    "Cloud sync and folder backup" to "fork_hub_cloud_sync_and_folder_backup",
    "Account" to "fork_hub_account",
    "Sign-in and account management" to "fork_hub_sign_in_and_account_management",
    "Delete account" to "fork_hub_delete_account",
    "Permanently delete your account and cloud data. Purchases are not refunded and credits are lost." to
        "fork_hub_permanently_delete_your_account_and_clou",
)
