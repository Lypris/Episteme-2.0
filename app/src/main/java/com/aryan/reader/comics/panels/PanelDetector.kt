package com.aryan.reader.comics.panels

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A panel of a comic page, normalized to 0..1 of the page. */
data class PanelRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Finds the panels of a comic page by looking for its gutters.
 *
 * The page is cut recursively along straight bands of the gutter colour. White speech bubbles that cross a gutter only
 * interrupt such a band by their outline and lettering, so they do not hide it; in exchange a band must have panel
 * borders along its sides, or white areas inside the drawings would be taken for gutters.
 */
internal object PanelDetector {
    private const val MAX_SIDE = 1200
    private const val MAX_PANELS = 24
    private const val TOLERANCE = 34
    private const val BRIDGE = 2
    private val SLANTS = intArrayOf(0, 2, -2, 4, -4, 7, -7, 10, -10, 14, -14, 18, -18)
    private const val RIDGE_TOLERANCE = 110
    private const val RIDGE: Short = 65 // one pixel on both sides, see findWalls

    /**
     * ARGB pixels, any size (about 700-1000 px on the long side). Panels in reading order; empty = no reliable panels,
     * show the full page.
     */
    fun detect(pixels: IntArray, width: Int, height: Int, rightToLeft: Boolean): List<PanelRect> {
        if (width < 48 || height < 48 || pixels.size < width.toLong() * height) return emptyList()
        val step = (max(width, height) + MAX_SIDE - 1) / MAX_SIDE
        val w = width / step
        val h = height / step
        val source = if (step == 1) pixels else shrink(pixels, width, w, h, step)

        var single = emptyList<Box>()
        for (color in backgroundColors(source, w, h)) {
            // Null: the page is mostly bare paper, a drawing without panels or a page of text.
            val boxes = PageCutter(source, w, h, color, rightToLeft).panels() ?: return emptyList()
            if (boxes.size > 1) return boxes.map { it.normalized(w, h) }
            if (single.isEmpty()) single = boxes
        }
        return single.map { it.normalized(w, h) }
    }

    private fun Box.normalized(w: Int, h: Int): PanelRect {
        val pad = max(w, h) * 0.004f
        return PanelRect(
            ((left - pad) / w).coerceIn(0f, 1f),
            ((top - pad) / h).coerceIn(0f, 1f),
            ((right + pad) / w).coerceIn(0f, 1f),
            ((bottom + pad) / h).coerceIn(0f, 1f),
        )
    }

    private fun shrink(pixels: IntArray, stride: Int, w: Int, h: Int, step: Int): IntArray {
        val out = IntArray(w * h)
        val area = step * step
        for (y in 0 until h) for (x in 0 until w) {
            var r = 0
            var g = 0
            var b = 0
            for (sy in y * step until (y + 1) * step) {
                val row = sy * stride
                for (sx in x * step until (x + 1) * step) {
                    val p = pixels[row + sx]
                    r += p shr 16 and 255
                    g += p shr 8 and 255
                    b += p and 255
                }
            }
            out[y * w + x] = (r / area shl 16) or (g / area shl 8) or (b / area)
        }
        return out
    }

    /** The paper colour read on the page edges, then the other usual gutter colours when the edges are not conclusive. */
    private fun backgroundColors(pixels: IntArray, w: Int, h: Int): List<Background> {
        val ring = max(3, min(w, h) / 60)
        val counts = IntArray(4096)
        var total = 0
        for (y in 0 until h) {
            val edgeRow = y < ring || y >= h - ring
            var x = 0
            while (x < w) {
                if (!edgeRow && x == ring) x = w - ring
                counts[bin(pixels[y * w + x])]++
                total++
                x++
            }
        }
        // A colour sits near a bin limit half of the time: count the neighbour bins with it.
        var best = 0
        var bestCount = -1
        for (i in counts.indices) {
            if (counts[i] * 8 < total / 20) continue
            val n = around(counts, i)
            if (n > bestCount) { bestCount = n; best = i }
        }
        val result = ArrayList<Background>(3)
        val share = bestCount.toFloat() / total
        val main = if (bestCount > 0) refine(pixels, best) else null
        if (main != null && share > 0.12f) result += main
        if (share < 0.5f) {
            for (c in intArrayOf(0xFFFFFF, 0x000000)) {
                val b = refine(pixels, bin(c)) ?: continue
                if (result.none { it.distance(b) < 40 }) result += b
            }
        }
        return result
    }

    private fun bin(p: Int) = (p shr 20 and 15 shl 8) or (p shr 12 and 15 shl 4) or (p shr 4 and 15)

    private fun around(counts: IntArray, i: Int): Int {
        val r = i shr 8
        val g = i shr 4 and 15
        val b = i and 15
        var n = 0
        for (rr in max(0, r - 1)..min(15, r + 1)) for (gg in max(0, g - 1)..min(15, g + 1))
            for (bb in max(0, b - 1)..min(15, b + 1)) n += counts[(rr shl 8) or (gg shl 4) or bb]
        return n
    }

    /** Mean and spread of the pixels of the page close to this histogram bin. */
    private fun refine(pixels: IntArray, bin: Int): Background? {
        val r0 = (bin shr 8) * 17
        val g0 = (bin shr 4 and 15) * 17
        val b0 = (bin and 15) * 17
        var n = 0
        var r = 0L
        var g = 0L
        var b = 0L
        var spread = 0L
        for (p in pixels) {
            val pr = p shr 16 and 255
            val pg = p shr 8 and 255
            val pb = p and 255
            if (abs(pr - r0) > 24 || abs(pg - g0) > 24 || abs(pb - b0) > 24) continue
            n++
            r += pr
            g += pg
            b += pb
            spread += abs(pr - r0) + abs(pg - g0) + abs(pb - b0)
        }
        if (n < pixels.size / 200) return null
        return Background((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    private class Background(val r: Int, val g: Int, val b: Int) {
        fun distance(o: Background) = max(abs(r - o.r), max(abs(g - o.g), abs(b - o.b)))
    }

    private class Box(var left: Int, var top: Int, var right: Int, var bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
        val area get() = width.toLong() * height
        fun copy() = Box(left, top, right, bottom)
        fun include(o: Box) {
            left = min(left, o.left)
            top = min(top, o.top)
            right = max(right, o.right)
            bottom = max(bottom, o.bottom)
        }
        fun contains(o: Box, slack: Int) =
            o.left >= left - slack && o.top >= top - slack && o.right <= right + slack && o.bottom <= bottom + slack
        /** True when [o] is a smaller box laid over this one. */
        fun holds(o: Box) = o !== this && area > o.area && overlap(o) >= o.area * 0.92f
        fun overlap(o: Box): Long =
            max(0, min(right, o.right) - max(left, o.left)).toLong() * max(0, min(bottom, o.bottom) - max(top, o.top))
    }

    private class Gutter(val vertical: Boolean, val start: Int, val end: Int, val score: Float, val sure: Boolean) {
        /** True when the gutter runs through the middle of the box. */
        fun slices(b: Box): Boolean {
            val low = if (vertical) b.left else b.top
            val high = if (vertical) b.right else b.bottom
            val margin = (high - low) * 0.08f
            return start > low + margin && end < high - margin
        }
    }

    private class PageCutter(
        pixels: IntArray, private val w: Int, private val h: Int, bg: Background, private val rtl: Boolean,
    ) {
        // Distance to the gutter colour, and the pixels too far from it.
        private val distance = IntArray(w * h)
        private val ink = BooleanArray(w * h)
        // Gutter colour reached from the margins: the inside of closed panels and bubbles is not.
        private val outside = BooleanArray(w * h)
        // Running sums of the ink pixels along the rows and along the columns.
        private val rowInk = IntArray((w + 1) * h)
        private val colInk = IntArray(w * (h + 1))
        private val queue = IntArray(w * h)
        private val mask = BooleanArray(w * h)
        private val long = max(w, h)
        private val lightGutter = bg.r + bg.g + bg.b > 3 * 150
        private val minGutter = max(2, long / 500)
        private val maxWall = min(60, max(5, Math.round(long * 0.014f)))
        private val maxBubble = (long * 0.17f).toInt()
        private val sideDepth = max(3, Math.round(long * 0.006f))
        private val minPanel = max(16, Math.round(long * 0.055f))
        private val minPanelArea = (w.toLong() * h * 0.0125f).toLong()

        init {
            for (i in ink.indices) {
                val p = pixels[i]
                val d = max(max(abs((p shr 16 and 255) - bg.r), abs((p shr 8 and 255) - bg.g)), abs((p and 255) - bg.b) - 8)
                distance[i] = d
                ink[i] = d > TOLERANCE
            }
        }

        private fun sumInk() {
            for (y in 0 until h) {
                val row = y * w
                var sum = 0
                for (x in 0 until w) {
                    val n = if (ink[row + x]) 1 else 0
                    sum += n
                    rowInk[row + y + x + 1] = sum
                    colInk[row + w + x] = colInk[row + x] + n
                }
            }
        }

        private fun inkInRow(y: Int, x0: Int, x1: Int) = rowInk[y * (w + 1) + x1] - rowInk[y * (w + 1) + x0]
        private fun inkInCol(x: Int, y0: Int, y1: Int) = colInk[y1 * w + x] - colInk[y0 * w + x]

        fun panels(): List<Box>? {
            val scraps = ArrayList<Box>()
            val content = findContent(scraps) ?: return emptyList()
            sumInk()
            floodOutside()
            openWalls(content)
            sumInk()
            val page = trim(content) ?: return emptyList()
            val leaves = ArrayList<Box>()
            cut(page, leaves, 0)
            val panels = ArrayList<Box>()
            for (leaf in leaves) if (isPanelSized(leaf)) panels += leaf else scraps += leaf
            if (panels.isEmpty()) return emptyList()
            attach(scraps, panels)
            // Letters and strokes trimmed off the sides of panels without a border.
            attach(components(page, uncovered(page, panels)).filter { it.area >= 12 }, panels)
            if (panels.size > MAX_PANELS || !isReliable(panels)) return null
            return order(panels)
        }

        /** Panels hold nearly all the ink, and little bare paper. */
        private fun isReliable(panels: List<Box>): Boolean {
            val covered = mask
            covered.fill(false)
            for (p in panels) for (y in p.top until p.bottom) covered.fill(true, y * w + p.left, y * w + p.right)
            var inside = 0
            var bare = 0
            var lost = 0
            var drawn = 0
            for (i in covered.indices) {
                if (covered[i]) {
                    inside++
                    if (outside[i]) bare++
                }
                if (ink[i]) {
                    drawn++
                    if (!covered[i]) lost++
                }
            }
            return bare <= inside * 0.4f && lost <= drawn * 0.02f
        }

        private fun isPanelSized(b: Box) = b.width >= minPanel && b.height >= minPanel && b.area >= minPanelArea

        // ---- Page content ----

        /**
         * The box of everything drawn, without what stands alone in the margins: page numbers and vignettes are erased,
         * wider notes and captions go to [scraps].
         */
        private fun findContent(scraps: MutableList<Box>): Box? {
            val parts = components(Box(0, 0, w, h), ink)
            val big = parts.filter { it.area >= w.toLong() * h * 0.02f }
            if (big.isEmpty()) return null
            val content = big[0].copy()
            big.forEach { content.include(it) }
            val margins = arrayOfNulls<Box>(4)
            for (p in parts) {
                val side = when {
                    p.bottom <= content.top -> 0
                    p.top >= content.bottom -> 1
                    p.right <= content.left -> 2
                    p.left >= content.right -> 3
                    else -> continue
                }
                if (p.width * p.height < 12) continue
                val m = margins[side]
                if (m == null) margins[side] = p.copy() else m.include(p)
            }
            for (m in margins) {
                if (m == null) continue
                val gap = max(max(content.top - m.bottom, m.top - content.bottom), max(content.left - m.right, m.left - content.right))
                if (gap < long * 0.008f || m.width > w * 0.25f || m.height > h * 0.12f) scraps += m
            }
            for (y in 0 until h) for (x in 0 until w) {
                if (y < content.top || y >= content.bottom || x < content.left || x >= content.right) ink[y * w + x] = false
            }
            return content
        }

        /** Boxes of the connected areas of [area] in [r]: runs of each row, joined to those they touch in the row above. */
        private fun components(r: Box, area: BooleanArray): List<Box> {
            val boxes = ArrayList<Box>()
            val parent = ArrayList<Int>()
            fun root(label: Int): Int {
                var l = label
                while (parent[l] != l) {
                    parent[l] = parent[parent[l]]
                    l = parent[l]
                }
                return l
            }
            // Start, end and label of the runs of the row above and of this one.
            var above = IntArray(3 * (r.width / 2 + 1))
            var current = IntArray(above.size)
            var aboveCount = 0
            for (y in r.top until r.bottom) {
                val row = y * w
                var count = 0
                var a = 0
                var x = r.left
                while (x < r.right) {
                    if (!area[row + x]) { x++; continue }
                    val start = x
                    while (x < r.right && area[row + x]) x++
                    var label = -1
                    while (a < aboveCount && above[a + 1] <= start) a += 3
                    var t = a
                    while (t < aboveCount && above[t] < x) {
                        val other = root(above[t + 2])
                        if (label < 0) label = other else if (other != label) {
                            parent[other] = label
                            boxes[label].include(boxes[other])
                        }
                        t += 3
                    }
                    if (label < 0) {
                        label = boxes.size
                        parent += label
                        boxes += Box(start, y, x, y + 1)
                    } else {
                        val b = boxes[label]
                        b.left = min(b.left, start)
                        b.right = max(b.right, x)
                        b.bottom = y + 1
                    }
                    current[count] = start
                    current[count + 1] = x
                    current[count + 2] = label
                    count += 3
                }
                val swap = above
                above = current
                current = swap
                aboveCount = count
            }
            return boxes.filterIndexed { index, _ -> parent[index] == index }
        }

        private fun floodOutside() {
            var head = 0
            var tail = 0
            val ring = max(2, min(w, h) / 40)
            for (y in 0 until h) for (x in 0 until w) {
                if (y in ring until h - ring && x in ring until w - ring) continue
                val i = y * w + x
                if (!ink[i]) { outside[i] = true; queue[tail++] = i }
            }
            while (head < tail) {
                val i = queue[head++]
                val x = i % w
                if (x > 0) tail = reach(i - 1, tail)
                if (x < w - 1) tail = reach(i + 1, tail)
                if (i >= w) tail = reach(i - w, tail)
                if (i < w * (h - 1)) tail = reach(i + w, tail)
            }
        }

        private fun reach(i: Int, tail: Int): Int {
            if (ink[i] || outside[i]) return tail
            outside[i] = true
            queue[tail] = i
            return tail + 1
        }

        /** Shrinks the box to its ink, ignoring specks. */
        private fun trim(b: Box): Box? {
            val r = b.copy()
            var changed = true
            while (changed) {
                changed = false
                val nx = max(1, r.width / 150)
                val ny = max(1, r.height / 150)
                while (r.top < r.bottom && inkInRow(r.top, r.left, r.right) <= nx) { r.top++; changed = true }
                while (r.top < r.bottom && inkInRow(r.bottom - 1, r.left, r.right) <= nx) { r.bottom--; changed = true }
                while (r.left < r.right && inkInCol(r.left, r.top, r.bottom) <= ny) { r.left++; changed = true }
                while (r.left < r.right && inkInCol(r.right - 1, r.top, r.bottom) <= ny) { r.right--; changed = true }
            }
            return if (r.width < 3 || r.height < 3) null else r
        }

        // ---- Straight gutters crossing a whole region ----

        private fun cut(region: Box, out: MutableList<Box>, depth: Int) {
            val g = if (depth > 24) null else bestGutter(region)
            if (g == null || !g.sure) {
                val frames = ArrayList<Box>()
                val parts = if (depth > 24) listOf(region) else split(region, frames)
                if (parts.size > 1 && (g == null || frames.any { g.slices(it) })) {
                    for (p in parts) {
                        if (parts.any { it !== p && it.overlap(p) > p.area * 0.04f }) out += p else cut(p, out, depth + 1)
                    }
                    return
                }
                if (g == null) {
                    out += region
                    return
                }
            }
            val a = region.copy()
            val b = region.copy()
            if (g.vertical) { a.right = g.start; b.left = g.end } else { a.bottom = g.start; b.top = g.end }
            trim(a)?.let { cut(it, out, depth + 1) }
            trim(b)?.let { cut(it, out, depth + 1) }
        }

        private fun bestGutter(r: Box): Gutter? {
            var best: Gutter? = null
            for (slant in SLANTS) {
                // Tilted lines are only worth a look when no upright gutter is obvious.
                if (best != null && best.score > 1.7f) break
                for (vertical in booleanArrayOf(false, true)) {
                    if (abs(slant) > (if (vertical) r.height else r.width) * 0.03f + 1) continue
                    for (g in gutters(r, vertical, slant)) {
                        if (best == null || g.score > best.score + (if (slant == 0) 0f else 0.05f)) best = g
                    }
                }
            }
            return best
        }

        private fun gutters(r: Box, vertical: Boolean, slant: Int): List<Gutter> {
            val from = if (vertical) r.left else r.top
            var to = if (vertical) r.right else r.bottom
            val length = if (vertical) r.height else r.width
            if (length < minPanel || to - from < minPanel) return emptyList()
            val limit = length * 0.18f
            val found = ArrayList<Gutter>()
            var i = from
            if (slant > 0) to -= slant else i -= slant
            while (i < to) {
                if (inkOnLine(r, vertical, i, slant) > limit) { i++; continue }
                val start = i
                var least = Int.MAX_VALUE
                var line = i
                while (i < to) {
                    val n = inkOnLine(r, vertical, i, slant)
                    if (n > limit) break
                    if (n < least) { least = n; line = i }
                    i++
                }
                if (i - start < minGutter || start == from || i >= to) continue
                if (start - from < minPanel || to - i < minPanel) continue
                judge(r, vertical, slant, start, i, line, 1f - least.toFloat() / length)?.let { found += it }
            }
            return found
        }

        /** Ink on the line that starts at [i] on one side of the region and ends at [i] + [slant] on the other side. */
        private fun inkOnLine(r: Box, vertical: Boolean, i: Int, slant: Int): Int {
            if (slant == 0) return if (vertical) inkInCol(i, r.top, r.bottom) else inkInRow(i, r.left, r.right)
            val low = if (vertical) r.top else r.left
            val length = (if (vertical) r.bottom else r.right) - low
            val steps = abs(slant) + 1
            var sum = 0
            for (s in 0 until steps) {
                val a = low + length * s / steps
                val b = low + length * (s + 1) / steps
                val at = if (slant > 0) i + s else i - s
                sum += if (vertical) inkInCol(at, a, b) else inkInRow(at, a, b)
            }
            return sum
        }

        /** A band of gutter colour is a gutter when it comes from the margins and has panel edges along it. */
        private fun judge(
            r: Box, vertical: Boolean, slant: Int, start: Int, end: Int, line: Int, clear: Float,
        ): Gutter? {
            if (clear < 0.86f) return null
            val from = if (vertical) r.top else r.left
            val to = if (vertical) r.bottom else r.right
            val lo = if (vertical) r.left else r.top
            val hi = if (vertical) r.right else r.bottom
            var lines = 0
            var before = 0
            var after = 0
            var open = 0
            var closed = 0
            var longestClosed = 0
            for (i in from until to) {
                if ((if (vertical) inkInRow(i, lo, hi) else inkInCol(i, lo, hi)) == 0) continue
                lines++
                val shift = slant * (i - from) / (to - from)
                val s = start + shift
                val e = end + shift
                val b0 = max(lo, s - sideDepth)
                val a1 = min(hi, e + sideDepth)
                if (outside[if (vertical) i * w + line + shift else (line + shift) * w + i]) {
                    open++
                    closed = 0
                } else {
                    closed++
                    longestClosed = max(longestClosed, closed)
                }
                if ((if (vertical) inkInRow(i, b0, s) else inkInCol(i, b0, s)) > 0) before++
                if ((if (vertical) inkInRow(i, e, a1) else inkInCol(i, e, a1)) > 0) after++
            }
            if (lines == 0 || open < lines * 0.4f || longestClosed > maxBubble) return null
            val b = before.toFloat() / lines
            val a = after.toFloat() / lines
            val weak = min(a, b)
            val strong = max(a, b)
            val wide = end - start >= long / 200
            val free = open.toFloat() / lines
            val ok = weak >= 0.62f && clear >= 0.86f || strong >= 0.8f && weak >= 0.2f && free >= 0.9f && clear >= 0.96f || strong >= 0.8f && weak >= 0.3f && clear >= 0.97f ||
                wide && clear >= 0.99f && strong >= 0.6f && weak >= 0.3f
            // On black, the shadows of the drawings look like gutters.
            if (!ok || !lightGutter && (weak < 0.5f || clear < 0.95f)) return null
            return Gutter(
                vertical, start + max(0, slant), end + min(0, slant),
                clear + 0.5f * weak + 0.2f * strong + 0.3f * free - abs(slant) * 0.005f,
                clear >= 0.97f && free >= 0.95f && weak >= 0.6f,
            )
        }

        // ---- Panels laid over each other or in a pinwheel: no gutter crosses the region ----

        private fun split(leaf: Box, frames: MutableList<Box>): List<Box> {
            val whole = listOf(leaf)
            if (leaf.area < minPanelArea * 2) return whole
            val panels = ArrayList<Box>()
            val rest = ArrayList<Box>()
            for (c in components(leaf, solid(leaf))) {
                c.left -= BRIDGE
                c.top -= BRIDGE
                c.right += BRIDGE
                c.bottom += BRIDGE
                if (isPanelSized(c) && (drawnSides(c) >= 3 || c.area > w.toLong() * h / 8)) panels += c else rest += c
            }
            // An inset must be a real frame: lettering and objects ringed with white are not.
            panels.removeAll { p -> panels.any { it.holds(p) } && !(isFrame(p) && isRinged(p)) }
            // Pieces that do not have the shape of a panel are several panels still joined: no guess, they stay together.
            var i = 0
            while (i < panels.size) {
                val a = panels[i]
                val b = panels.firstOrNull {
                    it !== a && !it.holds(a) && !a.holds(it) && a.overlap(it) > min(a.area, it.area) * 0.04f &&
                        (drawnSides(a) < 3 || drawnSides(it) < 3)
                }
                if (b == null) i++ else {
                    a.include(b)
                    panels.remove(b)
                    i = 0
                }
            }
            if (panels.size < 2) return whole
            for (p in panels) if (isFrame(p)) frames += p.copy()
            rest += components(leaf, uncovered(leaf, panels)).filter { it.area >= 12 }
            for (c in rest) {
                if (panels.any { it.contains(c, 6) }) continue
                adopt(c, panels)
            }
            return panels
        }

        /** What is inside the panels, without the lines thin enough to be a bubble or its tail crossing a gutter. */
        private fun solid(r: Box): BooleanArray {
            val out = mask
            for (y in r.top until r.bottom) out.fill(false, y * w + r.left, y * w + r.right)
            // Length of the run of non-gutter pixels that ends at each column, then the same along the columns.
            val size = 2 * BRIDGE + 1
            val runs = IntArray(r.width)
            for (y in r.top until r.bottom) {
                var run = 0
                for (x in r.left until r.right) {
                    run = if (outside[y * w + x]) 0 else run + 1
                    val c = x - r.left
                    runs[c] = if (run >= size) runs[c] + 1 else 0
                    if (runs[c] >= size) out[(y - BRIDGE) * w + x - BRIDGE] = true
                }
            }
            return out
        }

        private fun uncovered(r: Box, panels: List<Box>): BooleanArray {
            val out = mask
            for (y in r.top until r.bottom) ink.copyInto(out, y * w + r.left, y * w + r.left, y * w + r.right)
            for (p in panels) for (y in p.top until p.bottom) out.fill(false, y * w + p.left, y * w + p.right)
            return out
        }

        /** Widens the panel that can take the piece with the least disturbance to the others. */
        private fun adopt(piece: Box, panels: List<Box>) {
            val target = panels.minByOrNull { p ->
                val wider = p.copy().also { it.include(piece) }
                var cost = wider.area - p.area
                for (o in panels) if (o !== p && !p.holds(o)) cost += 3 * (wider.overlap(o) - p.overlap(o))
                cost
            }
            target?.include(piece)
        }

        /**
         * Opens the thin straight lines of gutter colour that separate panels laid over each other: they are often
         * blurred, and bubbles interrupt them.
         */
        private fun openWalls(r: Box) {
            val open = BooleanArray(w * h)
            val rows = findBands(r, false)
            val columns = findBands(r, true)
            // Twice, since a wall may end on one of the other direction.
            repeat(2) {
                findWalls(r, rows, open, false)
                findWalls(r, columns, open, true)
            }
            var tail = 0
            for (i in open.indices) if (open[i]) queue[tail++] = i
            // What is left of a thin frame that leans a little.
            var head = 0
            while (head < tail) {
                val i = queue[head++]
                val x = i % w
                val y = i / w
                for (ny in max(r.top, y - 1)..min(r.bottom - 1, y + 1)) for (nx in max(r.left, x - 1)..min(r.right - 1, x + 1)) {
                    val n = ny * w + nx
                    if (open[n] || !isHairline(rows[n]) && !isHairline(columns[n])) continue
                    open[n] = true
                    queue[tail++] = n
                }
            }
            for (i in open.indices) if (open[i]) { ink[i] = false; outside[i] = true }
        }

        private fun isHairline(edges: Short): Boolean {
            val e = edges.toInt()
            return e != 0 && (e shr 6) + (e and 63) <= 4
        }

        /**
         * Points of the thin bands of gutter colour, measured across them; a blurred line is only a ridge. The edges of
         * the band are kept as distances: 1 + pixels before the point, 1 + pixels after it (0 = not in a band).
         */
        private fun findBands(r: Box, vertical: Boolean): ShortArray {
            val from = if (vertical) r.left else r.top
            val to = if (vertical) r.right else r.bottom
            val low = if (vertical) r.top else r.left
            val high = if (vertical) r.bottom else r.right
            val step = if (vertical) w else 1
            val across = if (vertical) 1 else w
            val reach = max(2, Math.round(long * 0.003f))
            val edges = ShortArray(w * h)
            for (i in low until high) {
                var k = from
                while (k < to) {
                    val at = i * step + k * across
                    if (ink[at]) {
                        val d = distance[at]
                        if (lightGutter && d <= RIDGE_TOLERANCE && k - reach >= from && k + reach < to &&
                            distance[at - reach * across] >= d + 45 && distance[at + reach * across] >= d + 45
                        ) edges[at] = RIDGE
                        k++
                        continue
                    }
                    val start = k
                    while (k < to && !ink[i * step + k * across]) k++
                    if (k - start <= maxWall) for (j in start until k) {
                        edges[i * step + j * across] = ((j - start + 1 shl 6) or (k - j)).toShort()
                    }
                }
            }
            return edges
        }

        private fun findWalls(r: Box, edges: ShortArray, open: BooleanArray, vertical: Boolean) {
            val from = if (vertical) r.left else r.top
            val to = if (vertical) r.right else r.bottom
            val low = if (vertical) r.top else r.left
            val high = if (vertical) r.bottom else r.right
            val step = if (vertical) w else 1
            val across = if (vertical) 1 else w
            val shortest = (long * 0.06f).toInt()
            for (k in from until to) {
                var start = -1
                var end = -1
                var seeds = 0
                for (i in low..high) {
                    if (i < high && edges[i * step + k * across].toInt() == 0) continue
                    if (start >= 0 && (i == high || !isBubble(k, end, i, vertical))) {
                        if (end - start >= shortest && seeds >= (end - start) * 0.5f &&
                            isStraight(edges, start, end, step, k * across, seeds) &&
                            hasSolidSide(k, start, end, -1, vertical, seeds) && hasSolidSide(k, start, end, 1, vertical, seeds)
                        ) {
                            val first = extend(k, start, -1, low, vertical, open)
                            val last = extend(k, end - 1, 1, high - 1, vertical, open)
                            for (j in first..last) open[j * step + k * across] = true
                        }
                        start = -1
                        seeds = 0
                    }
                    if (start < 0) start = i
                    seeds++
                    end = i + 1
                }
            }
        }

        /**
         * True when a bubble may cover the line [k] between [from] and [to]: the line itself may run through lettering, but
         * the space between two lines of text is always near.
         */
        private fun isBubble(k: Int, from: Int, to: Int, vertical: Boolean): Boolean {
            val size = if (vertical) w else h
            val limit = max(3f, (to - from) * 0.15f)
            val near = if (to - from <= 4) 0 else long / 100
            for (at in max(0, k - near)..min(size - 1, k + near)) {
                if ((if (vertical) inkInCol(at, from, to) else inkInRow(at, from, to)) <= limit) return true
            }
            return false
        }

        /** Carries a wall on from [at] through a bubble when the gutter it leads to is just behind. */
        private fun extend(k: Int, at: Int, direction: Int, last: Int, vertical: Boolean, open: BooleanArray): Int {
            var i = at
            var n = 0
            while (i != last && n < maxBubble) {
                i += direction
                n++
                val p = if (vertical) i * w + k else k * w + i
                if (!outside[p] && !open[p]) continue
                // The tip of an object may cross the gutter too.
                return if (n <= long / 80 || isBubble(k, min(at, i), max(at, i) + 1, vertical)) i else at
            }
            return at
        }

        /** Lines of text leave straight white bands too, but their edges are broken between the letters. */
        private fun isStraight(edges: ShortArray, start: Int, end: Int, step: Int, base: Int, seeds: Int): Boolean {
            val before = IntArray(64)
            val after = IntArray(64)
            val wordGap = long / 50
            var spaces = 0
            var last = start - 1
            for (i in start until end) {
                val e = edges[i * step + base].toInt()
                if (e == 0) continue
                if (i - last - 1 <= wordGap) spaces += i - last - 1
                last = i
                before[e shr 6]++
                after[e and 63]++
            }
            return spaces <= seeds * 0.06f && steady(before) >= seeds * 0.85f && steady(after) >= seeds * 0.85f
        }

        /** A panel border or a drawing runs along the band, not letters. */
        private fun hasSolidSide(k: Int, start: Int, end: Int, direction: Int, vertical: Boolean, seeds: Int): Boolean {
            val size = if (vertical) w else h
            for (d in 1..maxWall + 4) {
                val at = k + d * direction
                if (at < 0 || at >= size) return false
                if ((if (vertical) inkInCol(at, start, end) else inkInRow(at, start, end)) >= seeds * 0.88f) return true
            }
            return false
        }

        private fun steady(counts: IntArray): Int {
            var best = 0
            for (i in 1 until counts.size - 1) best = max(best, counts[i - 1] + counts[i] + counts[i + 1])
            return best
        }

        private fun drawnSides(b: Box) = (0 until 4).count { sideInk(b, it, sideDepth) >= 0.6f }

        private fun isFrame(b: Box) = (0 until 4).all { sideInk(b, it, sideDepth) >= 0.8f }

        /** True when a line of gutter colour runs all around the box. */
        private fun isRinged(b: Box): Boolean = (0 until 4).all { side ->
            val vertical = side >= 2
            val from = if (vertical) b.top else b.left
            val to = if (vertical) b.bottom else b.right
            val edge = when (side) { 0 -> b.top - 1; 1 -> b.bottom; 2 -> b.left - 1; else -> b.right }
            val direction = if (side == 0 || side == 2) -1 else 1
            val size = if (vertical) w else h
            var hits = 0
            for (i in from until to) for (d in -1..3) {
                val k = edge + d * direction
                if (k !in 0 until size || outside[if (vertical) i * w + k else k * w + i]) { hits++; break }
            }
            hits >= (to - from) * 0.7f
        }

        /** Share of a side of the box with ink at most [depth] pixels away from it. */
        private fun sideInk(b: Box, side: Int, depth: Int): Float {
            val vertical = side >= 2
            val from = if (vertical) b.top else b.left
            val to = if (vertical) b.bottom else b.right
            var hits = 0
            for (i in from until to) {
                val n = when (side) {
                    0 -> inkInCol(i, b.top, min(b.bottom, b.top + depth))
                    1 -> inkInCol(i, max(b.top, b.bottom - depth), b.bottom)
                    2 -> inkInRow(i, b.left, min(b.right, b.left + depth))
                    else -> inkInRow(i, max(b.left, b.right - depth), b.right)
                }
                if (n > 0) hits++
            }
            return hits.toFloat() / (to - from)
        }

        // ---- Final list ----

        /** Gives every piece too small to be a panel to the panel it stands next to. */
        private fun attach(scraps: List<Box>, panels: MutableList<Box>) {
            for (s in scraps) {
                if (panels.any { it.contains(s, 0) }) continue
                adopt(s, panels)
            }
        }

        private fun order(panels: List<Box>): List<Box> {
            if (panels.size < 2) return panels
            // Insets come after the panel that holds them.
            val outer = panels.filter { p -> panels.none { it.holds(p) } }
            if (outer.size < panels.size) {
                val out = ArrayList<Box>()
                val left = panels.toMutableList()
                left.removeAll(outer)
                for (o in order(outer)) {
                    out += o
                    val inner = left.filter { o.holds(it) }
                    left.removeAll(inner)
                    out += order(inner)
                }
                return out + left
            }
            divide(panels, false)?.let { return order(it.first) + order(it.second) }
            divide(panels, true)?.let { return order(it.first) + order(it.second) }
            val first = panels.minByOrNull { it.top * 2L + if (rtl) w - it.right else it.left } ?: return panels
            return listOf(first) + order(panels.filter { it !== first })
        }

        /** Splits the panels in two groups, above/below or first/second column, that barely overlap. */
        private fun divide(panels: List<Box>, vertical: Boolean): Pair<List<Box>, List<Box>>? {
            val flip = vertical && rtl
            fun start(b: Box) = if (!vertical) b.top else if (flip) w - b.right else b.left
            fun end(b: Box) = if (!vertical) b.bottom else if (flip) w - b.left else b.right
            val sorted = panels.sortedBy { start(it) + end(it) }
            for (n in 1 until sorted.size) {
                val a = sorted.subList(0, n)
                val b = sorted.subList(n, sorted.size)
                val clear = a.all { p ->
                    b.all { q -> end(p) - start(q) <= min(end(p) - start(p), end(q) - start(q)) * 0.3f }
                }
                if (clear) return a to b
            }
            return null
        }
    }
}
