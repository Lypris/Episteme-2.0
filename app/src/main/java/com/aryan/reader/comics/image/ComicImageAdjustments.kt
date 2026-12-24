package com.aryan.reader.comics.image

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import kotlin.math.abs

/**
 * How the pages of a comic are drawn. Everything is 0 when the scan is left alone; [brightness], [contrast],
 * [saturation] and [warmth] go from -1 to 1, [paperCleaning] (whitens yellowed paper) from 0 to 1.
 */
data class ComicImageAdjustments(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val paperCleaning: Float = 0f,
) {
    val isNeutral: Boolean
        get() = listOf(brightness, contrast, saturation, warmth, paperCleaning).all { abs(it) < 0.005f }

    fun toColorFilter(): ColorFilter? =
        if (isNeutral) null else ColorFilter.colorMatrix(ColorMatrix(comicImageColorMatrix(this)))

    internal fun encode(): String = listOf(brightness, contrast, saturation, warmth, paperCleaning).joinToString(";")

    internal companion object {
        /** Null when [text] is missing or damaged. */
        fun decode(text: String?): ComicImageAdjustments? {
            val values = text?.split(';')?.map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return null } ?: return null
            if (values.size != 5) return null
            return ComicImageAdjustments(
                brightness = values[0].coerceIn(-1f, 1f),
                contrast = values[1].coerceIn(-1f, 1f),
                saturation = values[2].coerceIn(-1f, 1f),
                warmth = values[3].coerceIn(-1f, 1f),
                paperCleaning = values[4].coerceIn(0f, 1f),
            )
        }
    }
}

internal enum class ComicImagePreset(val adjustments: ComicImageAdjustments) {
    ORIGINAL(ComicImageAdjustments()),
    YELLOWED(ComicImageAdjustments(contrast = 0.1f, saturation = 0.05f, paperCleaning = 0.8f)),
    VIVID(ComicImageAdjustments(contrast = 0.2f, saturation = 0.35f)),
    MONOCHROME(ComicImageAdjustments(contrast = 0.12f, saturation = -1f)),
    EVENING(ComicImageAdjustments(brightness = -0.35f, warmth = 0.55f)),
}

// Typical paper and ink of an old scan, 0..255: cleaning brings them to white and black.
private val YELLOWED_PAPER = floatArrayOf(240f, 226f, 194f)
private const val FADED_INK = 14f

/** The 4 x 5 colour matrix (rows R, G, B, A; offsets in 0..255) of [adjustments]. */
internal fun comicImageColorMatrix(adjustments: ComicImageAdjustments): FloatArray {
    val cleaning = adjustments.paperCleaning.coerceIn(0f, 1f)
    val black = FADED_INK * cleaning
    val gains = FloatArray(3) { 255f / (255f + (YELLOWED_PAPER[it] - 255f) * cleaning - black) }
    var matrix = channelMatrix(gains, FloatArray(3) { -black * gains[it] })

    matrix = saturationMatrix(1f + adjustments.saturation.coerceIn(-1f, 1f)).after(matrix)

    // Only ever darkens a channel, so that white paper is tinted instead of clipped.
    val warm = adjustments.warmth.coerceIn(0f, 1f)
    val cool = -adjustments.warmth.coerceIn(-1f, 0f)
    matrix = channelMatrix(
        floatArrayOf(1f - 0.22f * cool, 1f - 0.10f * warm - 0.06f * cool, 1f - 0.40f * warm),
    ).after(matrix)

    val contrast = adjustments.contrast.coerceIn(-1f, 1f)
    val slope = 1f + contrast * if (contrast > 0f) 0.8f else 0.6f
    matrix = uniformMatrix(slope, 127.5f * (1f - slope)).after(matrix)

    // Darkening keeps blacks black; brightening also lifts them a little, to open up a dark scan.
    val brightness = adjustments.brightness.coerceIn(-1f, 1f)
    val gain = 1f + brightness * if (brightness > 0f) 0.5f else 0.75f
    return uniformMatrix(gain, 25f * brightness.coerceAtLeast(0f)).after(matrix)
}

private fun uniformMatrix(gain: Float, offset: Float) = channelMatrix(FloatArray(3) { gain }, FloatArray(3) { offset })

private fun channelMatrix(gains: FloatArray, offsets: FloatArray = FloatArray(3)): FloatArray = floatArrayOf(
    gains[0], 0f, 0f, 0f, offsets[0],
    0f, gains[1], 0f, 0f, offsets[1],
    0f, 0f, gains[2], 0f, offsets[2],
    0f, 0f, 0f, 1f, 0f,
)

private fun saturationMatrix(saturation: Float): FloatArray {
    val rest = 1f - saturation
    val r = 0.213f * rest
    val g = 0.715f * rest
    val b = 0.072f * rest
    return floatArrayOf(
        r + saturation, g, b, 0f, 0f,
        r, g + saturation, b, 0f, 0f,
        r, g, b + saturation, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
}

/** The matrix that applies [first], then this one. */
private fun FloatArray.after(first: FloatArray): FloatArray {
    val second = this
    return FloatArray(20) { index ->
        val row = index / 5 * 5
        val column = index % 5
        var sum = if (column == 4) second[row + 4] else 0f
        for (k in 0..3) sum += second[row + k] * first[k * 5 + column]
        sum
    }
}
