package com.aryan.reader.whitebear

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.aryan.reader.FileType
import com.aryan.reader.PublicationYearBadge
import com.aryan.reader.data.RecentFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import timber.log.Timber
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipFile

/**
 * shiroikuma-custom: scan resolution of a comic archive — the median page, measured from the
 * image headers of a few interior pages (the cover is often a different scan). [width] and
 * [height] are 0 when no page could be measured. [fileSize] and [modified] identify the file
 * version that was measured, so a replaced file is measured again.
 */
@Serializable
data class ComicResolution(
    val width: Int,
    val height: Int,
    val fileSize: Long,
    val modified: Long,
) {
    val isKnown: Boolean get() = width > 0 && height > 0
    val tier: ComicResolutionTier? get() = if (isKnown) ComicResolutionTier.of(width, height) else null
    val dimensionsLabel: String get() = "$width × $height px"
}

/**
 * Quality classes named after screen definitions: a page belongs to a class when its long side
 * reaches that screen's long side (5 % tolerance), i.e. it shows at native resolution on a
 * screen of that class held upright.
 */
enum class ComicResolutionTier(val label: String, val minLongSide: Int) {
    SD("SD", 0),
    HD("HD", 1216),    // 1280 × 720
    FHD("FHD", 1824),  // 1920 × 1080
    QHD("QHD", 2432),  // 2560 × 1440
    UHD("UHD", 3648);  // 3840 × 2160 (4K)

    companion object {
        fun of(width: Int, height: Int): ComicResolutionTier {
            val longSide = maxOf(width, height)
            return entries.last { longSide >= it.minLongSide }
        }
    }
}

/** Measures every comic archive of the library in the background and keeps the results in
 *  app storage, so the cover badges show at once on the next launch. */
object ComicResolutions {
    private const val TAG = "ComicResolution"
    private const val SAMPLE_PAGES = 7
    private val COMIC_TYPES = setOf(FileType.CBZ, FileType.CBR, FileType.CB7, FileType.CBT)
    private val IMAGE_NAME = Regex(""".*\.(jpe?g|png|webp|bmp|gif|avif|heic|heif|jxl)$""", RegexOption.IGNORE_CASE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow<Map<String, ComicResolution>>(emptyMap())
    val state: StateFlow<Map<String, ComicResolution>> = _state

    init {
        // The library's "Resolution" sort orders read the measured long side from here.
        com.aryan.reader.shared.BookResolutionSort.longSideOf = { bookId ->
            _state.value[bookId]?.takeIf { it.isKnown }?.let { maxOf(it.width, it.height) }
        }
    }

    private val loadLock = Mutex()
    private val measureLock = Mutex()
    @Volatile private var loaded = false

    fun isComic(item: RecentFileItem): Boolean = item.type in COMIC_TYPES

    private fun storeFile(context: Context) = File(context.filesDir, "whitebear/comic-resolutions.json")

    /** Loads the stored results at startup, so badges and sorting have them at once. */
    suspend fun preload(context: Context) = ensureLoaded(context)

    private suspend fun ensureLoaded(context: Context) {
        if (loaded) return
        loadLock.withLock {
            if (loaded) return
            val stored = withContext(Dispatchers.IO) {
                runCatching {
                    val file = storeFile(context)
                    if (!file.exists()) emptyMap()
                    else json.decodeFromString<Map<String, ComicResolution>>(file.readText())
                }.getOrElse {
                    Timber.tag(TAG).w(it, "Resolution store unreadable, starting over")
                    emptyMap()
                }
            }
            _state.update { stored + it }
            loaded = true
        }
    }

    private fun save(context: Context) {
        runCatching {
            val file = storeFile(context)
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(json.encodeToString(_state.value))
            if (!temp.renameTo(file)) { file.delete(); temp.renameTo(file) }
        }.onFailure { Timber.tag(TAG).w(it, "Resolution store not written") }
    }

    private fun needsMeasure(item: RecentFileItem, known: ComicResolution?): Boolean =
        known == null || known.fileSize != item.fileSize || known.modified != item.fileContentModifiedTimestamp

    private fun isMeasurable(item: RecentFileItem): Boolean =
        isComic(item) && item.isAvailable && !item.isDeleted &&
            item.uriString?.let { it.startsWith("content:") || it.startsWith("file:") } == true

    /** Loads the stored results, then measures, one by one, the comics not measured yet.
     *  Cancellable between two books; what was measured so far is kept. */
    suspend fun scan(context: Context, items: List<RecentFileItem>) = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        val pending = items.filter { isMeasurable(it) && needsMeasure(it, _state.value[it.bookId]) }
        if (pending.isEmpty()) return@withContext
        Timber.tag(TAG).d("Measuring ${pending.size} comics")
        var unsaved = 0
        try {
            for (item in pending) {
                ensureActive()
                if (measure(context, item) != null) unsaved++
                if (unsaved >= 20) { save(context); unsaved = 0 }
            }
        } finally {
            if (unsaved > 0) withContext(NonCancellable) { save(context) }
        }
    }

    /** The details dialog's entry point: measures [item] now if it has no result yet. */
    suspend fun ensureMeasured(context: Context, item: RecentFileItem): ComicResolution? = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        val known = _state.value[item.bookId]
        if (!isMeasurable(item) || !needsMeasure(item, known)) return@withContext known
        measure(context, item)?.also { save(context) }
    }

    private suspend fun measure(context: Context, item: RecentFileItem): ComicResolution? = measureLock.withLock {
        // The dialog and the background scan may both reach the same book.
        _state.value[item.bookId]?.takeUnless { needsMeasure(item, it) }?.let { return@withLock it }
        val uri = Uri.parse(item.uriString ?: return@withLock null)
        val started = System.currentTimeMillis()
        // An unreadable file is stored as 0 × 0 too, and measured again once the file changes.
        val pages = runCatching { measurePages(context, uri) }
            .onFailure { Timber.tag(TAG).w(it, "Could not measure ${item.displayName}") }
            .getOrDefault(emptyList())
        val median = pages.sortedBy { maxOf(it.first, it.second) }.getOrNull(pages.size / 2)
        val result = ComicResolution(
            width = median?.first ?: 0,
            height = median?.second ?: 0,
            fileSize = item.fileSize,
            modified = item.fileContentModifiedTimestamp,
        )
        Timber.tag(TAG).d("${item.displayName}: ${result.dimensionsLabel} ${result.tier?.label} (${pages.size} pages, ${System.currentTimeMillis() - started} ms)")
        _state.update { it + (item.bookId to result) }
        result
    }

    private fun openDescriptor(context: Context, uri: Uri): ParcelFileDescriptor? =
        if (uri.scheme.equals("file", ignoreCase = true)) {
            uri.path?.let { ParcelFileDescriptor.open(File(it), ParcelFileDescriptor.MODE_READ_ONLY) }
        } else {
            context.contentResolver.openFileDescriptor(uri, "r")
        }

    /** Sizes (width, height) of the sampled pages. */
    private fun measurePages(context: Context, uri: Uri): List<Pair<Int, Int>> {
        val descriptor = openDescriptor(context, uri) ?: error("cannot open $uri")
        return descriptor.use { pfd ->
            val path = "/proc/self/fd/${pfd.fd}"
            // ZIP (nearly every CBZ): the central directory gives random access to any page.
            runCatching { measureZip(path) }.getOrNull()?.takeIf { it.isNotEmpty() }
                ?: measureWithLibarchive(context, uri, path)
        }
    }

    private fun isPage(name: String): Boolean {
        val base = name.substringAfterLast('/')
        return IMAGE_NAME.matches(name) && !base.startsWith(".") && !name.startsWith("__MACOSX/")
    }

    /** Interior pages spread evenly over the album; small archives use every page. */
    private fun sampleIndices(count: Int): List<Int> {
        if (count <= 3) return (0 until count).toList()
        val interior = count - 2
        return (1..SAMPLE_PAGES).map { 1 + interior * it / (SAMPLE_PAGES + 1) }.distinct()
    }

    private fun measureZip(path: String): List<Pair<Int, Int>> = ZipFile(path).use { zip ->
        val pages = zip.entries().asSequence().filter { !it.isDirectory && isPage(it.name) }
            .sortedBy { it.name.lowercase() }.toList()
        sampleIndices(pages.size).mapNotNull { index ->
            runCatching { zip.getInputStream(pages[index]).use(::decodeBounds) }.getOrNull()
        }
    }

    /** RAR, 7z, tar: read in archive order, skipping the cover, until enough pages are measured. */
    private fun measureWithLibarchive(context: Context, uri: Uri, path: String): List<Pair<Int, Int>> {
        runCatching { return readArchive(context, path) }
            .onFailure { Timber.tag(TAG).d(it, "Direct archive read failed, copying $uri") }
        val copy = File(context.cacheDir, "resolution_${UUID.randomUUID()}.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                copy.outputStream().use { input.copyTo(it) }
            } ?: return emptyList()
            return readArchive(context, copy.absolutePath)
        } finally {
            copy.delete()
        }
    }

    private fun readArchive(context: Context, path: String): List<Pair<Int, Int>> {
        val sizes = mutableListOf<Pair<Int, Int>>()
        var archive = 0L
        try {
            archive = Archive.readNew()
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            Archive.readOpenFileName(archive, path.toByteArray(), 10240)
            var pageIndex = 0
            while (sizes.size < SAMPLE_PAGES) {
                val entry = try {
                    Archive.readNextHeader(archive)
                } catch (e: ArchiveException) {
                    if (e.code == Archive.ERRNO_EOF) break
                    throw e
                }
                if (entry == 0L) break
                val name = ArchiveEntry.pathnameUtf8(entry)
                if (name == null || !isPage(name) || pageIndex++ == 0) {
                    Archive.readDataSkip(archive)
                    continue
                }
                val page = File(context.cacheDir, "resolution_${UUID.randomUUID()}.img")
                try {
                    ParcelFileDescriptor.open(page, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE)
                        .use { Archive.readDataIntoFd(archive, it.fd) }
                    page.inputStream().use(::decodeBounds)?.let(sizes::add)
                } finally {
                    page.delete()
                }
            }
        } finally {
            if (archive != 0L) Archive.readFree(archive)
        }
        return sizes
    }

    /** Reads only the image header (the whole page for JPEG XL, which BitmapFactory can't read). */
    internal fun decodeBounds(input: InputStream): Pair<Int, Int>? {
        val buffered = input.buffered(64 * 1024)
        buffered.mark(JxlImages.SIGNATURE_LENGTH)
        val head = ByteArray(JxlImages.SIGNATURE_LENGTH)
        var read = 0
        while (read < head.size) {
            val n = buffered.read(head, read, head.size - read)
            if (n < 0) break
            read += n
        }
        buffered.reset()
        if (JxlImages.isJxl(head, read)) return JxlImages.size(buffered.readBytes())
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(buffered, null, options)
        return if (options.outWidth > 0 && options.outHeight > 0) options.outWidth to options.outHeight else null
    }
}

/** The stored resolution of [bookId]; recomposes only when that book's entry changes. */
@Composable
fun rememberComicResolution(bookId: String): ComicResolution? {
    val flow = remember(bookId) { ComicResolutions.state.map { it[bookId] }.distinctUntilChanged() }
    return flow.collectAsState(initial = ComicResolutions.state.value[bookId]).value
}

/** Pill with the scan quality (SD / HD / FHD / QHD / UHD), styled like the year badge. */
@Composable
fun ComicResolutionBadge(
    item: RecentFileItem,
    modifier: Modifier = Modifier,
    overlay: Boolean = false,
    compact: Boolean = false,
) {
    if (!ComicResolutions.isComic(item)) return
    val tier = rememberComicResolution(item.bookId)?.tier ?: return
    PublicationYearBadge(year = tier.label, modifier = modifier, overlay = overlay, compact = compact)
}
