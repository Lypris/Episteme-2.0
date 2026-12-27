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
package com.aryan.reader.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.aryan.reader.R

@OptIn(ExperimentalTextApi::class)
private fun variableFamily(font: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(font, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

/** Titles: a narrow grotesque, the lettering of a comic's credits. */
val TitleFontFamily = variableFamily(R.font.archivo_narrow, 400, 500, 600, 700)

/** Everything else: Libre Franklin, the free Franklin Gothic. */
val BodyFontFamily = variableFamily(R.font.libre_franklin, 300, 400, 500, 600, 700, 800)

private fun TextStyle.title(size: TextUnit = fontSize) =
    copy(fontFamily = TitleFontFamily, fontWeight = FontWeight.SemiBold, fontSize = size, letterSpacing = 0.sp)

// Libre Franklin is wider than Roboto: without Material's tracking a line holds as much.
private fun TextStyle.body() = copy(fontFamily = BodyFontFamily, letterSpacing = 0.sp)

/** The app's own lettering; the font chosen in the settings replaces both families. */
val AppTypography = Typography().run {
    copy(
        displayLarge = displayLarge.title(),
        displayMedium = displayMedium.title(),
        displaySmall = displaySmall.title(),
        headlineLarge = headlineLarge.title(),
        headlineMedium = headlineMedium.title(),
        headlineSmall = headlineSmall.title(),
        titleLarge = titleLarge.title(24.sp),
        titleMedium = titleMedium.title(17.sp),
        titleSmall = titleSmall.title(15.sp),
        bodyLarge = bodyLarge.body(),
        bodyMedium = bodyMedium.body(),
        bodySmall = bodySmall.body(),
        labelLarge = labelLarge.body(),
        labelMedium = labelMedium.body(),
        labelSmall = labelSmall.body(),
    )
}
