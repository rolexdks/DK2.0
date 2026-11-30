package com.dk.assistant

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 30 नवंबर 2026 (मालिक: "Word में हिंदी के अक्षर न टूटें - देवनागरी फ़ॉन्ट भीतर जोड़ो"): लंबे टेक्स्ट की .docx.
 * शरीर (शीर्षक, पैराग्राफ़, markdown) [ComputerOffice.docxBody] वाला ही; फ़र्क: सारे runs का फ़ॉन्ट Noto Sans Devanagari, और वही
 * फ़ॉन्ट फ़ाइल के अंदर embed (Office का "obfuscated font": पहले 32 bytes GUID key से XOR).
 *
 * Android-free -> JVM test.
 */
object LongDocx {
    const val FONT = "Noto Sans Devanagari"
    /** embed वाले फ़ॉन्ट की key (कोई भी GUID चलता है - यहाँ तय, ताकि test पक्का रहे) */
    const val FONT_KEY = "{4F6A2B1C-8D3E-4A5B-9C7D-1E2F3A4B5C6D}"
    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    /** pure: GUID key -> 16 bytes (string के क्रम में) */
    fun keyBytes(guid: String): ByteArray {
        val hex = guid.filter { it.isLetterOrDigit() }
        require(hex.length == 32) { "GUID 32 hex अंक" }
        return ByteArray(16) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    /** pure: TTF -> .odttf (पहले 32 bytes उलटी key से XOR; दोबारा चलाओ = वापस वही TTF) */
    fun obfuscate(font: ByteArray, guid: String = FONT_KEY): ByteArray {
        val k = keyBytes(guid)
        val out = font.copyOf()
        for (i in 0 until minOf(32, out.size)) out[i] = (out[i].toInt() xor k[k.size - 1 - (i % 16)].toInt()).toByte()
        return out
    }

    /** pure: body के सारे फ़ॉन्ट -> Noto Sans Devanagari (Latin + देवनागरी दोनों उसी में) */
    fun body(title: String, text: String): String =
        ComputerOffice.docxBody(title, text)
            .replace("w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Nirmala UI\"", "w:ascii=\"$FONT\" w:hAnsi=\"$FONT\" w:cs=\"$FONT\"")

    /** pure: पूरी .docx ([font] = TTF bytes; null = embed नहीं, सिर्फ़ नाम) */
    fun build(title: String, text: String, font: ByteArray?): ByteArray {
        val files = ArrayList<Pair<String, ByteArray>>()
        fun add(n: String, s: String) { files += n to s.toByteArray(Charsets.UTF_8) }
        add("[Content_Types].xml", XML + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Default Extension=\"odttf\" ContentType=\"application/vnd.openxmlformats-officedocument.obfuscatedFont\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
            "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
            "<Override PartName=\"/word/settings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml\"/>" +
            "<Override PartName=\"/word/fontTable.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.fontTable+xml\"/></Types>")
        add("_rels/.rels", XML + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"$R/officeDocument\" Target=\"word/document.xml\"/></Relationships>")
        add("word/_rels/document.xml.rels", XML + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"$R/styles\" Target=\"styles.xml\"/>" +
            "<Relationship Id=\"rId2\" Type=\"$R/settings\" Target=\"settings.xml\"/>" +
            "<Relationship Id=\"rId3\" Type=\"$R/fontTable\" Target=\"fontTable.xml\"/></Relationships>")
        add("word/styles.xml", XML + "<w:styles xmlns:w=\"$W\"><w:docDefaults><w:rPrDefault><w:rPr>" +
            "<w:rFonts w:ascii=\"$FONT\" w:hAnsi=\"$FONT\" w:eastAsia=\"$FONT\" w:cs=\"$FONT\"/><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/>" +
            "<w:lang w:val=\"hi-IN\" w:bidi=\"hi-IN\"/></w:rPr></w:rPrDefault></w:docDefaults></w:styles>")
        add("word/settings.xml", XML + "<w:settings xmlns:w=\"$W\">" + (if (font != null) "<w:embedTrueTypeFonts/><w:saveSubsetFonts/>" else "") + "</w:settings>")
        add("word/fontTable.xml", XML + "<w:fonts xmlns:w=\"$W\" xmlns:r=\"$R\"><w:font w:name=\"$FONT\"><w:charset w:val=\"00\"/><w:family w:val=\"swiss\"/>" +
            "<w:pitch w:val=\"variable\"/>" + (if (font != null) "<w:embedRegular r:id=\"rIdF1\" w:fontKey=\"$FONT_KEY\"/>" else "") + "</w:font></w:fonts>")
        if (font != null) {
            add("word/_rels/fontTable.xml.rels", XML + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rIdF1\" Type=\"$R/font\" Target=\"fonts/font1.odttf\"/></Relationships>")
            files += "word/fonts/font1.odttf" to obfuscate(font)
        }
        add("word/document.xml", XML + "<w:document xmlns:w=\"$W\" xmlns:r=\"$R\"><w:body>" + body(title, text) +
            "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"0\" w:footer=\"0\" w:gutter=\"0\"/></w:sectPr>" +
            "</w:body></w:document>")
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return bo.toByteArray()
    }
}
