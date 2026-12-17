package com.dk.assistant

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 3): "100 ग्राहकों का डेटा बनाकर Excel बनाओ" - फ़ोन पर ही असली .xlsx.
 * रंगीन header (गहरा नीला + सफ़ेद मोटे अक्षर), पट्टीदार पंक्तियाँ, border, जमा हुई पहली पंक्ति.
 * पुराना [ComputerOffice.xlsx] (DK कंप्यूटर वाला) नहीं बदला - यह अलग, Android import नहीं = JVM test. कोई library नहीं (सिर्फ़ java.util.zip).
 */
object ExcelMaker {
    const val MAX_ROWS = 5000
    const val HEADER_ARGB = "FF1F4E79"
    const val STRIPE_ARGB = "FFDDEBF7"

    val CUSTOMER_HEAD = listOf("S.No", "Customer Name", "Mobile", "City", "Email", "Orders", "Amount (₹)", "Status")

    private val FIRST = listOf("Rahul", "Priya", "Amit", "Sneha", "Vikas", "Pooja", "Rohit", "Anjali", "Suresh", "Kavita",
        "Manoj", "Neha", "Arjun", "Ritu", "Deepak", "Sunita", "Ajay", "Meena", "Ravi", "Komal", "Sanjay", "Nisha", "Pankaj", "Shalini")
    private val LAST = listOf("Sharma", "Verma", "Singh", "Yadav", "Gupta", "Kumar", "Patel", "Mishra", "Tiwari", "Pandey", "Jha", "Chauhan", "Deshmukh", "Patil")
    private val CITY = listOf("Patna", "Varanasi", "Gorakhpur", "Lucknow", "Akola", "Nagpur", "Pune", "Mumbai", "Delhi", "Ranchi", "Gaya", "Prayagraj")
    private val STATUS = listOf("Active", "Active", "New", "Pending", "VIP")

    /** नकली (dummy) ग्राहक - हर बार एक जैसे ([seed]) ताकि test पक्का हो */
    fun customers(n: Int, seed: Long = 7L): List<List<String>> {
        val r = Random(seed)
        val count = n.coerceIn(1, MAX_ROWS)
        val rows = ArrayList<List<String>>(count + 1)
        rows += CUSTOMER_HEAD
        for (i in 1..count) {
            val f = FIRST[r.nextInt(FIRST.size)]; val l = LAST[r.nextInt(LAST.size)]
            val mob = "9" + (1..9).joinToString("") { r.nextInt(10).toString() }
            rows += listOf(i.toString(), "$f $l", mob, CITY[r.nextInt(CITY.size)],
                "${f.lowercase()}.${l.lowercase()}$i@example.com", (1 + r.nextInt(25)).toString(),
                (500 + r.nextInt(99_500)).toString(), STATUS[r.nextInt(STATUS.size)])
        }
        return rows
    }

    /** "customers" / "ग्राहक" / "client" वाला अनुरोध */
    fun isCustomerKind(kind: String): Boolean = Regex("(?i)custom|client|ग्राहक|कस्टमर|grahak").containsMatchIn(kind)

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        .filter { it == '\t' || it == '\n' || it >= ' ' }

    private val NUM = Regex("^-?\\d{1,15}(\\.\\d+)?$")
    /** मोबाइल नंबर (10 अंक, 0 / + से शुरू) = text, ताकि Excel 9.87E+09 न दिखाए */
    fun isNumber(s: String): Boolean = NUM.matches(s.trim()) && s.trim().length < 10 && !(s.trim().length > 1 && s.trim().startsWith("0"))

    fun sheetXml(rows: List<List<String>>): String {
        val cols = rows.maxOfOrNull { it.size } ?: 1
        val sb = StringBuilder(XML).append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        sb.append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>")
        sb.append("<cols>")
        for (c in 0 until maxOf(1, cols)) {
            val w = ((rows.take(200).maxOfOrNull { it.getOrElse(c) { "" }.length } ?: 8).coerceIn(8, 50)) + 3
            sb.append("<col min=\"${c + 1}\" max=\"${c + 1}\" width=\"$w\" customWidth=\"1\"/>")
        }
        sb.append("</cols><sheetData>")
        rows.forEachIndexed { r, row ->
            sb.append("<row r=\"${r + 1}\"").append(if (r == 0) " ht=\"22\" customHeight=\"1\">" else ">")
            row.forEachIndexed { c, v ->
                val ref = ComputerOffice.col(c) + (r + 1)
                val st = when { r == 0 -> 1; r % 2 == 0 -> 3; else -> 2 }
                if (r > 0 && isNumber(v)) sb.append("<c r=\"$ref\" s=\"$st\"><v>${v.trim()}</v></c>")
                else sb.append("<c r=\"$ref\" t=\"inlineStr\" s=\"$st\"><is><t xml:space=\"preserve\">${esc(v)}</t></is></c>")
            }
            sb.append("</row>")
        }
        if (rows.size > 1 && cols > 0) sb.append("</sheetData><autoFilter ref=\"A1:${ComputerOffice.col(cols - 1)}${rows.size}\"/></worksheet>")
        else sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    fun styles(headerArgb: String = HEADER_ARGB): String = XML + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
        "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"12\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font></fonts>" +
        "<fills count=\"4\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
        "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"$headerArgb\"/><bgColor indexed=\"64\"/></patternFill></fill>" +
        "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"$STRIPE_ARGB\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>" +
        "<borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border>" +
        "<border><left style=\"thin\"><color rgb=\"FFB4C6E7\"/></left><right style=\"thin\"><color rgb=\"FFB4C6E7\"/></right>" +
        "<top style=\"thin\"><color rgb=\"FFB4C6E7\"/></top><bottom style=\"thin\"><color rgb=\"FFB4C6E7\"/></bottom><diagonal/></border></borders>" +
        "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
        "<cellXfs count=\"4\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
        "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>" +
        "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\"/>" +
        "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFill=\"1\" applyBorder=\"1\"/></cellXfs></styleSheet>"

    /** रंगीन .xlsx (एक sheet) */
    fun xlsx(sheetName: String, rows: List<List<String>>, headerArgb: String = HEADER_ARGB): ByteArray {
        val name = esc(ComputerOffice.sheetName(sheetName, 0))
        val parts = listOf(
            "[Content_Types].xml" to XML + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
                "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>",
            "_rels/.rels" to XML + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
            "xl/workbook.xml" to XML + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                "<sheets><sheet name=\"$name\" sheetId=\"1\" r:id=\"rId1\"/></sheets>" +
                (if (rows.size > 1) "<definedNames><definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"0\" hidden=\"1\">'$name'!\$A\$1:\$${ComputerOffice.col((rows.maxOfOrNull { it.size } ?: 1) - 1)}\$${rows.size}</definedName></definedNames>" else "") +
                "</workbook>",
            "xl/_rels/workbook.xml.rels" to XML + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
                "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>",
            "xl/styles.xml" to styles(headerArgb),
            "xl/worksheets/sheet1.xml" to sheetXml(rows),
        )
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> for ((n, t) in parts) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray(Charsets.UTF_8)); z.closeEntry() } }
        return bos.toByteArray()
    }

    /** "red" / "green" / "#FF8800" -> ARGB (न समझे = गहरा नीला) */
    fun color(s: String?): String {
        val t = s.orEmpty().trim().lowercase()
        Regex("^#?([0-9a-f]{6})$").find(t)?.let { return "FF" + it.groupValues[1].uppercase() }
        return when {
            t.contains("green") || t.contains("हरा") -> "FF548235"
            t.contains("red") || t.contains("लाल") -> "FFC00000"
            t.contains("orange") || t.contains("नारंगी") -> "FFED7D31"
            t.contains("purple") || t.contains("बैंगनी") -> "FF7030A0"
            t.contains("black") || t.contains("काला") -> "FF262626"
            else -> HEADER_ARGB
        }
    }

    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
}
