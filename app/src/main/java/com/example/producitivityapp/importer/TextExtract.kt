package com.example.producitivityapp.importer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
import java.util.zip.ZipInputStream
import kotlin.math.abs

/**
 * Plain text out of a course handout, on the phone, with no internet: PDF (typed, not scanned),
 * Word .docx, or plain text. Table cells come out separated by tabs, one table row per line.
 */
object TextExtract {
    fun fromBytes(bytes: ByteArray): String = when {
        bytes.size > 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "%PDF" -> runCatching { pdf(bytes) }.getOrDefault("")
        bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> runCatching { docx(bytes) }.getOrDefault("")
        else -> String(bytes, Charsets.UTF_8)
    }

    // ================================================================ Word

    fun docx(bytes: ByteArray): String {
        var xml: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == "word/document.xml") { xml = z.readBytes().toString(Charsets.UTF_8); break }
            }
        }
        val doc = xml ?: return ""
        val out = StringBuilder()
        var cell = 0
        val tag = Regex("<(/?)w:(p|tc|tr|t|tab|br)\\b[^>]*?(/?)>")
        var i = 0
        var inText = false
        for (m in tag.findAll(doc)) {
            if (inText) out.append(unescape(doc.substring(i, m.range.first)))
            val close = m.groupValues[1] == "/"
            val self = m.groupValues[3] == "/"
            when (m.groupValues[2]) {
                "t" -> inText = !close && !self
                "p" -> if (close) out.append(if (cell > 0) " " else "\n")
                "tc" -> if (close) { cell--; while (out.endsWith(" ")) out.setLength(out.length - 1); out.append('\t') } else if (!self) cell++
                "tr" -> if (close) out.append('\n')
                "tab" -> out.append('\t')
                "br" -> out.append(if (cell > 0) " " else "\n")
            }
            i = m.range.last + 1
        }
        return out.toString().lines().joinToString("\n") { it.replace(Regex("[ ]{2,}"), " ").trim() }
    }

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    // ================================================================ PDF

    private class Obj(val dict: String, val stream: ByteArray?)

    private class Font(val twoByte: Boolean, val map: Map<Int, String>, val widths: Map<Int, Float>, val defaultWidth: Float)

    /** A piece of text on a PDF page: where it starts and ends (x grows right, y grows up) and its size. */
    class Run(val x: Float, val y: Float, val end: Float, val size: Float, val text: String) {
        override fun toString() = "Run($x, $y, \"$text\")"
    }

    fun pdf(bytes: ByteArray): String = pdfPages(bytes).joinToString("\n") { layout(it) } + "\n"

    /** Each page's text pieces with their positions, so tables can be read by column. Empty if not a readable PDF. */
    fun pages(bytes: ByteArray): List<List<Run>> =
        if (bytes.size > 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "%PDF") runCatching { pdfPages(bytes) }.getOrDefault(emptyList()) else emptyList()

    private fun pdfPages(bytes: ByteArray): List<List<Run>> {
        val raw = String(bytes, Charsets.ISO_8859_1)
        val objs = HashMap<Int, Obj>()
        val head = Regex("(\\d+)\\s+\\d+\\s+obj\\b")
        for (m in head.findAll(raw)) {
            val num = m.groupValues[1].toInt()
            val start = m.range.last + 1
            val endObj = raw.indexOf("endobj", start).let { if (it < 0) raw.length else it }
            val s = raw.indexOf("stream", start)
            if (s in start until endObj && !raw.startsWith("endstream", s - 3)) {
                val dict = raw.substring(start, s)
                var d0 = s + 6
                if (raw.getOrNull(d0) == '\r') d0++
                if (raw.getOrNull(d0) == '\n') d0++
                val len = Regex("/Length\\s+(\\d+)(?!\\s+\\d+\\s+R)").find(dict)?.groupValues?.get(1)?.toIntOrNull()
                val end = if (len != null && d0 + len <= raw.length && raw.indexOf("endstream", d0 + len).let { it in 0..(d0 + len + 4) }) d0 + len
                else raw.indexOf("endstream", d0).let { if (it < 0) endObj else it }
                objs[num] = Obj(dict, bytes.copyOfRange(d0, end.coerceAtLeast(d0)))
            } else objs[num] = Obj(raw.substring(start, endObj), null)
        }
        // Objects packed inside object streams.
        for (o in objs.values.toList()) {
            if (o.stream == null || !o.dict.contains("/ObjStm")) continue
            val data = decode(o) ?: continue
            val s = String(data, Charsets.ISO_8859_1)
            val n = int(o.dict, "/N") ?: continue
            val first = int(o.dict, "/First") ?: continue
            val nums = s.substring(0, first.coerceAtMost(s.length)).trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
            for (k in 0 until n) {
                val id = nums.getOrNull(2 * k) ?: break
                val off = nums.getOrNull(2 * k + 1) ?: break
                val next = nums.getOrNull(2 * k + 3)?.let { first + it } ?: s.length
                if (id !in objs) objs[id] = Obj(s.substring((first + off).coerceAtMost(s.length), next.coerceAtMost(s.length)), null)
            }
        }
        fun ref(v: String?): Obj? = v?.let { Regex("^\\s*(\\d+)\\s+\\d+\\s+R").find(it) }?.let { objs[it.groupValues[1].toInt()] }

        // Pages in order: walk the page tree from the catalog; fall back to object order.
        val pages = ArrayList<Obj>()
        fun walk(o: Obj, depth: Int) {
            if (depth > 30) return
            if (Regex("/Type\\s*/Page(?![a-zA-Z])").containsMatchIn(o.dict)) { pages += o; return }
            val kids = value(o.dict, "/Kids") ?: return
            Regex("(\\d+)\\s+\\d+\\s+R").findAll(kids).forEach { m -> objs[m.groupValues[1].toInt()]?.let { walk(it, depth + 1) } }
        }
        objs.values.firstOrNull { Regex("/Type\\s*/Catalog").containsMatchIn(it.dict) }?.let { cat -> ref(value(cat.dict, "/Pages"))?.let { walk(it, 0) } }
        if (pages.isEmpty()) objs.entries.sortedBy { it.key }.map { it.value }.filterTo(pages) { Regex("/Type\\s*/Page(?![a-zA-Z])").containsMatchIn(it.dict) }

        val fontCache = HashMap<String, Font>()
        val out = ArrayList<List<Run>>()
        for (page in pages) {
            // Resources may be inherited from a parent node.
            var res: String? = null
            var node: Obj? = page
            var hops = 0
            while (node != null && res == null && hops++ < 20) {
                res = value(node.dict, "/Resources")?.let { v -> if (v.trimStart().startsWith("<<")) v else ref(v)?.dict }
                node = ref(value(node.dict, "/Parent"))
            }
            val fontDict = res?.let { value(it, "/Font") }?.let { v -> if (v.trimStart().startsWith("<<")) v else ref(v)?.dict } ?: ""
            val fonts = HashMap<String, Font>()
            Regex("/([^\\s/<>\\[\\]()]+)\\s+(\\d+)\\s+\\d+\\s+R").findAll(fontDict).forEach { m ->
                val key = m.groupValues[2]
                val f = fontCache.getOrPut(key) { objs[key.toInt()]?.let { font(it, ::ref) } ?: Font(false, emptyMap(), emptyMap(), 500f) }
                fonts[m.groupValues[1]] = f
            }
            val contents = value(page.dict, "/Contents") ?: continue
            val data = ByteArrayOutputStream()
            Regex("(\\d+)\\s+\\d+\\s+R").findAll(contents).forEach { m ->
                objs[m.groupValues[1].toInt()]?.let { o -> decode(o)?.let { data.write(it); data.write('\n'.code) } }
            }
            out += content(String(data.toByteArray(), Charsets.ISO_8859_1), fonts)
        }
        return out
    }

    private fun int(dict: String, key: String) = Regex(Regex.escape(key) + "\\s+(\\d+)").find(dict)?.groupValues?.get(1)?.toIntOrNull()

    /** The raw value after [key] in a dictionary: a nested dict, an array, a reference or a token. */
    private fun value(dict: String, key: String): String? {
        val m = Regex(Regex.escape(key) + "(?![A-Za-z])").find(dict) ?: return null
        var i = m.range.last + 1
        while (i < dict.length && dict[i].isWhitespace()) i++
        if (i >= dict.length) return null
        return when {
            dict.startsWith("<<", i) -> { var depth = 0; var j = i
                while (j < dict.length - 1) { if (dict.startsWith("<<", j)) { depth++; j += 2; continue }; if (dict.startsWith(">>", j)) { depth--; j += 2; if (depth == 0) break; continue }; j++ }
                dict.substring(i, j) }
            dict[i] == '[' -> { var depth = 0; var j = i
                while (j < dict.length) { if (dict[j] == '[') depth++; if (dict[j] == ']') { depth--; if (depth == 0) { j++; break } }; j++ }
                dict.substring(i, j) }
            else -> Regex("^(\\d+\\s+\\d+\\s+R|/[^\\s/<>\\[\\]]+|[^\\s/<>\\[\\]]+)").find(dict.substring(i))?.value
        }
    }

    private fun decode(o: Obj): ByteArray? {
        val s = o.stream ?: return null
        if (!o.dict.contains("/Filter")) return s
        if (!o.dict.contains("/FlateDecode") && !o.dict.contains("/Fl ") && !o.dict.contains("/Fl]")) return null
        return runCatching {
            val inf = Inflater()
            inf.setInput(s)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var guard = 0
            while (!inf.finished() && guard++ < 100_000) {
                val n = inf.inflate(buf)
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
                out.write(buf, 0, n)
            }
            inf.end()
            out.toByteArray()
        }.getOrNull()
    }

    private val winAnsi = mapOf(0x91 to "‘", 0x92 to "’", 0x93 to "“", 0x94 to "”", 0x95 to "•", 0x96 to "–", 0x97 to "—", 0x85 to "…", 0x80 to "€", 0xA0 to " ")

    private fun font(o: Obj, ref: (String?) -> Obj?): Font {
        val d = o.dict
        val type0 = d.contains("/Type0")
        val map = HashMap<Int, String>()
        ref(value(d, "/ToUnicode"))?.let { cm -> decode(cm)?.let { cmap(String(it, Charsets.ISO_8859_1), map) } }
        val widths = HashMap<Int, Float>()
        var dw = if (type0) 1000f else 500f
        if (type0) {
            val desc = value(d, "/DescendantFonts")?.let { v -> Regex("(\\d+\\s+\\d+\\s+R)").find(v)?.value }?.let(ref)
            desc?.let { cid ->
                Regex("/DW\\s+(\\d+)").find(cid.dict)?.let { dw = it.groupValues[1].toFloat() }
                val w = value(cid.dict, "/W")?.let { v -> if (v.startsWith("[")) v else ref(v)?.dict } ?: ""
                parseW(w, widths)
            }
        } else {
            val first = int(d, "/FirstChar") ?: 0
            val arr = value(d, "/Widths")?.let { v -> if (v.startsWith("[")) v else ref(v)?.dict } ?: ""
            Regex("-?\\d+(?:\\.\\d+)?").findAll(arr).forEachIndexed { k, m -> widths[first + k] = m.value.toFloat() }
            if (widths.isNotEmpty()) dw = widths.values.filter { it > 0 }.average().toFloat()
        }
        return Font(type0, map, widths, dw)
    }

    private fun parseW(w: String, out: HashMap<Int, Float>) {
        val toks = Regex("\\[|\\]|-?\\d+(?:\\.\\d+)?").findAll(w.removePrefix("[").removeSuffix("]")).map { it.value }.toList()
        var i = 0
        while (i < toks.size) {
            val c = toks[i].toFloatOrNull()?.toInt() ?: run { i++; null } ?: continue
            if (toks.getOrNull(i + 1) == "[") {
                var j = i + 2; var k = c
                while (j < toks.size && toks[j] != "]") { toks[j].toFloatOrNull()?.let { out[k++] = it }; j++ }
                i = j + 1
            } else {
                val c2 = toks.getOrNull(i + 1)?.toFloatOrNull()?.toInt(); val wv = toks.getOrNull(i + 2)?.toFloatOrNull()
                if (c2 != null && wv != null && c2 - c < 5000) for (k in c..c2) out[k] = wv
                i += 3
            }
        }
    }

    private fun hex(h: String) = h.filter { it.isLetterOrDigit() }

    private fun utf16(h: String): String {
        val s = hex(h)
        val sb = StringBuilder()
        var i = 0
        while (i + 4 <= s.length) { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
        if (s.length in 1..3) sb.append(s.toInt(16).toChar())
        return sb.toString()
    }

    private fun cmap(s: String, map: HashMap<Int, String>) {
        Regex("beginbfchar(.*?)endbfchar", RegexOption.DOT_MATCHES_ALL).findAll(s).forEach { block ->
            Regex("<([0-9A-Fa-f\\s]+)>\\s*<([0-9A-Fa-f\\s]*)>").findAll(block.groupValues[1]).forEach { m ->
                hex(m.groupValues[1]).toIntOrNull(16)?.let { map[it] = utf16(m.groupValues[2]) }
            }
        }
        Regex("beginbfrange(.*?)endbfrange", RegexOption.DOT_MATCHES_ALL).findAll(s).forEach { block ->
            Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*(<[0-9A-Fa-f\\s]*>|\\[[^\\]]*\\])").findAll(block.groupValues[1]).forEach { m ->
                val lo = m.groupValues[1].toInt(16); val hi = m.groupValues[2].toInt(16)
                if (hi - lo > 20_000 || hi < lo) return@forEach
                val dst = m.groupValues[3]
                if (dst.startsWith("[")) {
                    Regex("<([0-9A-Fa-f\\s]*)>").findAll(dst).forEachIndexed { k, d -> map[lo + k] = utf16(d.groupValues[1]) }
                } else {
                    val base = utf16(dst.trim('<', '>'))
                    if (base.isEmpty()) return@forEach
                    for (c in lo..hi) map[c] = base.dropLast(1) + (base.last() + (c - lo))
                }
            }
        }
    }

    /** Runs of text with their positions, from a page's content stream. */
    private fun content(s: String, fonts: Map<String, Font>): List<Run> {
        val runs = ArrayList<Run>()
        val stack = ArrayList<Any>()
        // Text matrix, line matrix, current transformation matrix (a b c d e f).
        var tm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
        var lm = tm.copyOf()
        var ctm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
        val saved = ArrayList<FloatArray>()
        var font: Font? = null
        var size = 10f
        var leading = 0f
        var charSpace = 0f
        var wordSpace = 0f
        fun mul(a: FloatArray, b: FloatArray) = floatArrayOf(
            a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3],
            a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3],
            a[4] * b[0] + a[5] * b[2] + b[4], a[4] * b[1] + a[5] * b[3] + b[5],
        )
        fun nums(n: Int): FloatArray? {
            if (stack.size < n) return null
            val tail = stack.subList(stack.size - n, stack.size)
            if (tail.any { it !is Float }) return null
            return FloatArray(n) { tail[it] as Float }
        }
        fun show(bytes: String) {
            val f = font
            val codes = ArrayList<Int>()
            if (f?.twoByte == true) { var i = 0; while (i + 1 < bytes.length) { codes += (bytes[i].code shl 8) or bytes[i + 1].code; i += 2 } }
            else bytes.forEach { codes += it.code }
            val text = StringBuilder()
            var w = 0f
            for (c in codes) {
                val u = f?.map?.get(c) ?: if (f?.twoByte == true) "" else winAnsi[c] ?: c.toChar().toString()
                text.append(u)
                val gw = (f?.widths?.get(c) ?: f?.defaultWidth ?: 500f) / 1000f
                w += gw * size + charSpace + if (c == 32 && f?.twoByte != true) wordSpace else 0f
            }
            val m = mul(tm, ctm)
            val scale = kotlin.math.sqrt(m[0] * m[0] + m[1] * m[1]).coerceAtLeast(.01f)
            val x = m[4]; val y = m[5]
            if (text.isNotBlank()) runs += Run(x, y, x + w * scale, size * abs(kotlin.math.sqrt(m[2] * m[2] + m[3] * m[3])).coerceAtLeast(.01f), text.toString())
            tm = mul(floatArrayOf(1f, 0f, 0f, 1f, w, 0f), tm)
        }
        fun newline() { lm = mul(floatArrayOf(1f, 0f, 0f, 1f, 0f, -leading), lm); tm = lm.copyOf() }

        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            when {
                ch.isWhitespace() -> i++
                ch == '%' -> { while (i < n && s[i] != '\n' && s[i] != '\r') i++ }
                ch == '(' -> {
                    val sb = StringBuilder(); var depth = 1; i++
                    while (i < n && depth > 0) {
                        val c = s[i]
                        when {
                            c == '\\' && i + 1 < n -> {
                                val e = s[i + 1]
                                when (e) {
                                    'n' -> { sb.append('\n'); i += 2 }; 'r' -> { sb.append('\r'); i += 2 }; 't' -> { sb.append('\t'); i += 2 }
                                    'b' -> { sb.append('\b'); i += 2 }; 'f' -> { sb.append('\u000c'); i += 2 }
                                    '\r', '\n' -> { i += 2; if (e == '\r' && i < n && s[i] == '\n') i++ }
                                    in '0'..'7' -> { var j = i + 1; var v = 0; var k = 0
                                        while (j < n && k < 3 && s[j] in '0'..'7') { v = v * 8 + (s[j] - '0'); j++; k++ }
                                        sb.append((v and 0xFF).toChar()); i = j }
                                    else -> { sb.append(e); i += 2 }
                                }
                            }
                            c == '(' -> { depth++; sb.append(c); i++ }
                            c == ')' -> { depth--; if (depth > 0) sb.append(c); i++ }
                            else -> { sb.append(c); i++ }
                        }
                    }
                    stack += StringBuilder(sb)
                }
                ch == '<' && i + 1 < n && s[i + 1] == '<' -> { // inline dict (e.g. marked content): skip
                    var depth = 0
                    while (i < n - 1) { if (s.startsWith("<<", i)) { depth++; i += 2; continue }; if (s.startsWith(">>", i)) { depth--; i += 2; if (depth == 0) break; continue }; i++ }
                }
                ch == '<' -> {
                    val end = s.indexOf('>', i).let { if (it < 0) n else it }
                    val h = hex(s.substring(i + 1, end)).let { if (it.length % 2 == 1) it + "0" else it }
                    val sb = StringBuilder()
                    var k = 0
                    while (k + 2 <= h.length) { sb.append(h.substring(k, k + 2).toInt(16).toChar()); k += 2 }
                    stack += StringBuilder(sb); i = end + 1
                }
                ch == '[' -> { stack += "["; i++ }
                ch == ']' -> {
                    val start = stack.lastIndexOf("[")
                    val arr = if (start >= 0) stack.subList(start + 1, stack.size).toList() else emptyList()
                    if (start >= 0) while (stack.size > start) stack.removeAt(stack.size - 1)
                    stack.add(arr)
                    i++
                }
                ch == '/' -> { var j = i + 1; while (j < n && !s[j].isWhitespace() && s[j] !in "/[]()<>{}%") j++; stack += "/" + s.substring(i + 1, j); i = j }
                ch == '-' || ch == '+' || ch == '.' || ch.isDigit() -> {
                    var j = i + 1; while (j < n && (s[j].isDigit() || s[j] == '.')) j++
                    stack += (s.substring(i, j).toFloatOrNull() ?: 0f); i = j
                }
                else -> {
                    var j = i; while (j < n && !s[j].isWhitespace() && s[j] !in "/[]()<>{}%") j++
                    if (j == i) j++
                    val op = s.substring(i, j); i = j
                    when (op) {
                        "q" -> saved += ctm.copyOf()
                        "Q" -> if (saved.isNotEmpty()) ctm = saved.removeAt(saved.size - 1)
                        "cm" -> nums(6)?.let { ctm = mul(it, ctm) }
                        "BT" -> { tm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f); lm = tm.copyOf() }
                        "Tf" -> { (stack.getOrNull(stack.size - 2) as? String)?.let { font = fonts[it.removePrefix("/")] }; (stack.lastOrNull() as? Float)?.let { size = it } }
                        "TL" -> nums(1)?.let { leading = it[0] }
                        "Tc" -> nums(1)?.let { charSpace = it[0] }
                        "Tw" -> nums(1)?.let { wordSpace = it[0] }
                        "Td" -> nums(2)?.let { lm = mul(floatArrayOf(1f, 0f, 0f, 1f, it[0], it[1]), lm); tm = lm.copyOf() }
                        "TD" -> nums(2)?.let { leading = -it[1]; lm = mul(floatArrayOf(1f, 0f, 0f, 1f, it[0], it[1]), lm); tm = lm.copyOf() }
                        "Tm" -> nums(6)?.let { tm = it; lm = it.copyOf() }
                        "T*" -> newline()
                        "Tj" -> (stack.lastOrNull() as? StringBuilder)?.let { show(it.toString()) }
                        "'" -> { newline(); (stack.lastOrNull() as? StringBuilder)?.let { show(it.toString()) } }
                        "\"" -> { nums(3)?.let { wordSpace = it[0]; charSpace = it[1] }; newline(); (stack.lastOrNull() as? StringBuilder)?.let { show(it.toString()) } }
                        "TJ" -> (stack.lastOrNull() as? List<*>)?.forEach { e ->
                            when (e) {
                                is StringBuilder -> show(e.toString())
                                is Float -> tm = mul(floatArrayOf(1f, 0f, 0f, 1f, -e / 1000f * size, 0f), tm)
                            }
                        }
                        "BI" -> { val e = s.indexOf("EI", i); i = if (e < 0) n else e + 2 }
                    }
                    stack.clear()
                }
            }
        }
        return runs
    }

    /** Runs into lines, top to bottom: small gaps become spaces, wide ones (table columns) tabs. */
    private fun layout(runs: List<Run>): String {
        if (runs.isEmpty()) return ""
        val lines = ArrayList<MutableList<Run>>()
        for (r in runs.sortedWith(compareBy({ -it.y }, { it.x }))) {
            val line = lines.lastOrNull()
            if (line != null && abs(line[0].y - r.y) <= maxOf(2f, minOf(line[0].size, r.size) * .45f)) line += r else lines += mutableListOf(r)
        }
        return lines.joinToString("\n") { line ->
            val sorted = line.sortedBy { it.x }
            val sb = StringBuilder()
            var end = Float.NaN
            for (r in sorted) {
                if (!end.isNaN()) {
                    val gap = r.x - end
                    when {
                        gap > r.size * 1.6f -> sb.append('\t')
                        gap > r.size * .18f && !sb.endsWith(" ") && !r.text.startsWith(" ") -> sb.append(' ')
                    }
                }
                sb.append(r.text)
                end = maxOf(if (end.isNaN()) r.end else end, r.end)
            }
            sb.toString().replace(Regex("[ ]{2,}"), " ").trim()
        }
    }
}
