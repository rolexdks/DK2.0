package com.dk.assistant.plus.tools

import android.Manifest
import android.content.ContentProviderOperation
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.dk.assistant.ComputerOffice
import com.dk.assistant.ComputerTools
import com.dk.assistant.DKLog
import com.dk.assistant.ExcelMaker
import com.dk.assistant.plus.FeatureFlags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 3): बोलकर Excel बनाना + नया नंबर contact में सेव.
 * दोनों मुफ़्त, फ़ोन पर ही (कोई API नहीं). शुरू में बंद (Setting में स्विच) - [PlusToolsTest] का नियम.
 */
object MakeExcelTool : PlusTool {
    override val name = "make_excel"
    override val flag = FeatureFlags.MAKE_EXCEL
    override fun declaration() = PlusTools.decl(name,
        "Creates a REAL colorful .xlsx Excel file on the phone (styled colored header, striped rows, filters), saves it in DK files and opens it. " +
            "For dummy data like '100 customers ka data bana ke excel banao' pass kind='customers' and count=100 (no rows needed). " +
            "For the user's own table pass csv (first line = headers). After the result tell the user in one short Hinglish line that the file is saved and opened.",
        JSONObject()
            .put("kind", PlusTools.str("'customers' for ready dummy customer records, or 'custom' when csv is given"))
            .put("count", JSONObject().put("type", "INTEGER").put("description", "how many dummy rows (1-5000), default 100"))
            .put("csv", PlusTools.str("optional table as CSV text, first line headers"))
            .put("file_name", PlusTools.str("file name without extension, e.g. customers_100"))
            .put("header_color", PlusTools.str("optional header color: blue/green/red/orange/purple/black or #RRGGBB"))
            .put("open", JSONObject().put("type", "BOOLEAN").put("description", "open the file after saving, default true")))

    override suspend fun run(c: Context, args: JSONObject): String {
        val csv = args.optString("csv").trim()
        val count = args.optInt("count", 100).coerceIn(1, ExcelMaker.MAX_ROWS)
        val rows = if (csv.isNotBlank() && !ExcelMaker.isCustomerKind(args.optString("kind"))) ComputerOffice.csv(csv).take(ExcelMaker.MAX_ROWS + 1)
            else ExcelMaker.customers(count, System.currentTimeMillis())
        if (rows.isEmpty()) return "ERROR: table खाली है - csv दें या kind='customers'"
        val fname = args.optString("file_name").ifBlank { if (csv.isBlank()) "customers_$count" else "dk_table" }
        val f = withContext(Dispatchers.IO) {
            ComputerTools.writeBytes(c, fname, ".xlsx", ExcelMaker.xlsx("Data", rows, ExcelMaker.color(args.optString("header_color"))))
        }
        val opened = if (args.optBoolean("open", true)) try { ComputerTools.open(c, f); true } catch (e: Exception) { DKLog.caught("make_excel.open", e); false } else false
        return "DONE: saved ${f.name} (${rows.size - 1} rows, ${f.length() / 1024} KB) in DK files${if (opened) " and opened it" else " (no Excel/Sheets app to open it - tell the user to install Google Sheets or WPS)"}."
    }
}

object SaveContactTool : PlusTool {
    override val name = "save_contact"
    override val flag = FeatureFlags.SAVE_CONTACT
    override fun declaration() = PlusTools.decl(name,
        "Saves a NEW phone contact (name + number) in the phone's Contacts. Use when the user asks to call someone who is NOT in contacts: " +
            "first ask the user for the number and the name, repeat them back, then call this, then make the call. Confirm with one short line after saving.",
        JSONObject().put("name", PlusTools.str("contact name")).put("number", PlusTools.str("phone number, digits, may start with +91")),
        listOf("name", "number"))

    /** साफ़ नंबर (+ और अंक), 6 से कम अंक = गलत */
    fun cleanNumber(s: String): String? {
        val t = s.trim().let { if (it.startsWith("+")) "+" + it.drop(1).filter(Char::isDigit) else it.filter(Char::isDigit) }
        return t.takeIf { it.count(Char::isDigit) in 6..15 }
    }

    override suspend fun run(c: Context, args: JSONObject): String {
        val name = args.optString("name").trim().take(60)
        val num = cleanNumber(args.optString("number")) ?: return "ERROR: number सही नहीं - user से फिर पूछो"
        if (name.isBlank()) return "ERROR: नाम चाहिए - user से पूछो"
        val can = ContextCompat.checkSelfPermission(c, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (!can) {
            // इजाज़त नहीं = Contacts ऐप का "नया contact" भरा हुआ खोलो (बिना इजाज़त चलता है) - user सिर्फ़ Save दबाए
            return try {
                c.startActivity(Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
                    .putExtra(ContactsContract.Intents.Insert.NAME, name).putExtra(ContactsContract.Intents.Insert.PHONE, num)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "PARTLY DONE: Contacts app opened with $name / $num filled in - tell the user to tap Save (DK has no contacts-write permission yet)."
            } catch (e: Exception) { "ERROR: Contacts ऐप नहीं खुला: ${e.message}" }
        }
        return withContext(Dispatchers.IO) {
            try {
                val ops = arrayListOf(
                    ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build(),
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name).build(),
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, num)
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build())
                c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
                "DONE: contact saved - $name ($num). Confirm to the user in one short line."
            } catch (e: Exception) { DKLog.caught("save_contact", e); "ERROR: contact सेव नहीं हुआ: ${e.message}" }
        }
    }
}

/** Module 6: कमरे की आवाज़ (3 s, फ़ोन पर ही) - typing / पंखा / TV / शांत / शोर. आवाज़ सेव नहीं होती. */
object RoomSenseTool : PlusTool {
    override val name = "room_sense"
    override val flag = FeatureFlags.ROOM_SENSE
    override fun declaration() = PlusTools.decl(name,
        "Listens to the room for 3 seconds ON-DEVICE (nothing saved or uploaded) and tells what kind of background sound is there: " +
            "quiet / typing / fan or AC / TV or people talking / very noisy, with approx dB. Use when the user asks 'kamre me kya awaaz hai', " +
            "'shor hai kya', or before deciding how loud/short to speak. Do NOT call during an ongoing conversation more than once in a few minutes.",
        JSONObject())

    override suspend fun run(c: Context, args: JSONObject): String {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return "ERROR: mic permission नहीं है"
        val pcm = com.dk.assistant.onboard.CalibAudio.capture(3000)
        if (pcm.size < 8000) return "ERROR: mic busy - room sound not available right now (Live mic in use). Say you can't check right now."
        val r = com.dk.assistant.awareness.AmbientSound.classify(pcm)
        return "ROOM: ${r.kind.en} (~${r.db} dB). " + com.dk.assistant.awareness.AmbientSound.line(r)
    }
}
