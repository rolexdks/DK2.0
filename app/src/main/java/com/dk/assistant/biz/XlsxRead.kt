package com.dk.assistant.biz

import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * 17 दिसंबर 2026 (Module 5): .xlsx की पहली sheet पढ़ना (कॉल-कतार के लिए) - सिर्फ़ java.util.zip, कोई library नहीं. JVM test.
 * सिर्फ़ text / संख्या चाहिए (सूत्र का बचा मान पढ़ते हैं). 5 MB से बड़ी sheet नहीं.
 */
object XlsxRead {
    private const val MAX = 5 * 1024 * 1024

    fun rows(input: InputStream): List<List<String>> {
        var shared = ""; var sheet = ""
        ZipInputStream(input).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                when (e.name) {
                    "xl/sharedStrings.xml" -> shared = read(z)
                    "xl/worksheets/sheet1.xml" -> sheet = read(z)
                }
            }
        }
        return parse(shared, sheet)
    }

    private fun read(z: ZipInputStream): String {
        val buf = java.io.ByteArrayOutputStream(); val b = ByteArray(8192); var total = 0
        while (true) {
            val n = z.read(b)
            if (n <= 0 || total + n > MAX) break
            total += n
            buf.write(b, 0, n)
        }
        return buf.toString("UTF-8")
    }

    private fun unesc(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private val SI = Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL)
    private val T = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
    private val ROW = Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL)
    private val CELL = Regex("<c([^>]*?)(/>|>(.*?)</c>)", RegexOption.DOT_MATCHES_ALL)
    private val REF = Regex("r=\"([A-Z]+)\\d+\"")
    private val TYPE = Regex("t=\"(\\w+)\"")
    private val V = Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)

    fun colIndex(letters: String): Int = letters.fold(0) { a, ch -> a * 26 + (ch - 'A' + 1) } - 1

    fun parse(sharedXml: String, sheetXml: String): List<List<String>> {
        val strings = SI.findAll(sharedXml).map { m -> T.findAll(m.groupValues[1]).joinToString("") { unesc(it.groupValues[1]) } }.toList()
        return ROW.findAll(sheetXml).map { rm ->
            val cells = ArrayList<String>()
            CELL.findAll(rm.groupValues[1]).forEach { cm ->
                val attrs = cm.groupValues[1]; val inner = cm.groupValues[3]
                val idx = REF.find(attrs)?.groupValues?.get(1)?.let { colIndex(it) } ?: cells.size
                val type = TYPE.find(attrs)?.groupValues?.get(1)
                val v = when (type) {
                    "s" -> V.find(inner)?.groupValues?.get(1)?.trim()?.toIntOrNull()?.let { strings.getOrNull(it) }.orEmpty()
                    "inlineStr" -> T.findAll(inner).joinToString("") { unesc(it.groupValues[1]) }
                    else -> V.find(inner)?.groupValues?.get(1)?.let { unesc(it).removeSuffix(".0") }.orEmpty()
                }
                while (cells.size < idx) cells.add("")
                if (idx < cells.size) cells[idx] = v else cells.add(v)
            }
            cells.toList()
        }.filter { r -> r.any { it.isNotBlank() } }.toList()
    }
}
