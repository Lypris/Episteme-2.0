package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The brush-drawn icons of the app. Material's own names (`Icons.Default.Search`) already lead to
 * these through [inkIcon]; here are the ones Material has no name for.
 */
object InkIcons {
    val Panels: ImageVector by lazy { ink("Panels") }
    val WholePage: ImageVector by lazy { ink("WholePage") }
    val Image: ImageVector by lazy { ink("Contrast") }
    val Tools: ImageVector by lazy { ink("Brush") }
    val Library: ImageVector by lazy { ink("LibraryBooks", autoMirror = true) }
    val Mosaic: ImageVector by lazy { ink("MosaicPage") }
    val Journal: ImageVector by lazy { ink("Journal") }
    val Missing: ImageVector by lazy { ink("Missing") }
    val Keep: ImageVector by lazy { ink("BookmarkBorder") }
    val Kept: ImageVector by lazy { ink("Bookmark") }
    val StarBorder: ImageVector by lazy { ink("StarBorder") }
    // The readers' option menus.
    val Sidebar: ImageVector by lazy { ink("Sidebar") }
    val Nib: ImageVector by lazy { ink("Nib") }
    val Toolbox: ImageVector by lazy { ink("Toolbox") }
    val ClosedEye: ImageVector by lazy { ink("ClosedEye") }
    val Spectacles: ImageVector by lazy { ink("Spectacles") }
    val StripDown: ImageVector by lazy { ink("StripDown") }
    val PageRibbon: ImageVector by lazy { ink("PageRibbon") }
    val PageAdd: ImageVector by lazy { ink("PageAdd") }
    val PageText: ImageVector by lazy { ink("PageText") }
    val PageInfo: ImageVector by lazy { ink("PageInfo") }
    val OpenOutside: ImageVector by lazy { ink("OpenOutside") }

    private fun ink(name: String, autoMirror: Boolean = false) = checkNotNull(inkIcon(name, autoMirror)) { name }
}

private val WordStart = Regex("(?<=[a-z0-9])(?=[A-Z])")

/** The path of the icon Material calls [name] (`ArrowBack`), on a 960 x 960 grid. */
internal fun inkIconPath(name: String): String? {
    val key = name.replace(WordStart, "_").lowercase()
    return InkIconPaths[InkIconAliases[key] ?: key]
}

/** The ink drawing of the icon Material calls [name], or null when the set has none. */
fun inkIcon(name: String, autoMirror: Boolean = false): ImageVector? {
    val path = inkIconPath(name) ?: return null
    return ImageVector.Builder(
        name = "Ink.$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 960f,
        viewportHeight = 960f,
        autoMirror = autoMirror,
    ).addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black)).build()
}
