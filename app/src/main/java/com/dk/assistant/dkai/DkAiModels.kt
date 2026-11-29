package com.dk.assistant.dkai

import android.content.Context
import com.dk.assistant.AiRouter
import com.dk.assistant.DKLog
import com.dk.assistant.Prefs

/**
 * 28 नवंबर 2026 (मालिक): "एक key से सब" (ऑल-राउंडर) वाली key लगी हो = चिप की सूची में सिर्फ़ उसी एक कंपनी के मॉडल आते थे.
 * अब DK सर्वर (backend) के सारे चलने लायक मॉडल भी - नाम "DK AI ..." ([DkAiNames]), सबसे ताकतवर ऊपर.
 * चुना = सर्वर पर वही मॉडल पहले; न चले = चुपचाप बाकी (अपनी keys → One AI → सर्वर की बाकी कड़ी). असली id अंदर ही.
 */
object DkAiModels {
    /** चिप में सेव कंपनी की id (= [AiRouter.PROVIDER_ID]) */
    const val ID = AiRouter.PROVIDER_ID
    const val TITLE = "DK AI • DK सर्वर के मॉडल"
    private const val PREF = "dk_server_models"
    private const val PREF_AT = "dk_server_models_at"
    private const val CACHE_MS = 30 * 60_000L
    /** 29 नवंबर 2026: paid मॉडल (कड़ी|मॉडल, हर लाइन एक) और नापी रफ़्तार (कड़ी|मॉडल|ms) */
    private const val PREF_PAID = "dk_server_models_paid"
    private const val PREF_MS = "dk_server_models_ms"
    /** सूची किस प्लान पर आई (प्लान बदला = तुरंत नई सूची, ताकि Premium में Paid फ़ौरन दिखें) */
    private const val PREF_LV = "dk_server_models_level"
    /** Paid मॉडल के नाम के आगे */
    const val PAID_TAG = " (Paid)"

    /**
     * सूची दिखे? 29 नवंबर 2026 (मालिक): "बैकएंड के हर API का हर मॉडल चैट के मॉडल पिकर में हर प्लान में दिखे - Basic, Premium,
     * Boss / All-rounder और बिना लाइसेंस की वाले को भी" = बस DK सर्वर चालू हो (पहले: सिर्फ़ ऑल-राउंडर key + सर्वर की AI).
     */
    fun show(c: Context): Boolean = AiRouter.backendReady()

    /** Paid मॉडल इस प्लान में? सिर्फ़ Premium और Boss (मालिक) */
    fun paidAllowed(c: Context): Boolean = com.dk.assistant.backend.Plan.level(c).n >= com.dk.assistant.backend.Plan.Level.PREMIUM.n

    private fun lines(c: Context, pref: String) = Prefs.raw(c, pref).split('\n').filter { it.isNotBlank() }

    /** paid वाले (कड़ी, मॉडल) */
    fun paidSet(c: Context): Set<Pair<String, String>> = lines(c, PREF_PAID).mapNotNull { DkAiNames.decode(it) }.toSet()

    /** नापी रफ़्तार: (कड़ी, मॉडल) -> ms */
    fun speeds(c: Context): Map<Pair<String, String>, Int> = lines(c, PREF_MS).mapNotNull { l ->
        val ms = l.substringAfterLast('|').toIntOrNull() ?: return@mapNotNull null
        DkAiNames.decode(l.substringBeforeLast('|'))?.let { it to ms }
    }.toMap()

    fun cached(c: Context): List<Pair<String, String>> =
        Prefs.raw(c, PREF).split('\n').mapNotNull { DkAiNames.decode(it) }

    /** पीछे से ताज़ा सूची (IO thread). true = कुछ बदला. गड़बड़ = पुरानी सूची, कोई गलती नहीं दिखती */
    fun refresh(c: Context, force: Boolean = false): Boolean {
        if (!show(c)) return false
        val at = Prefs.str(c, PREF_AT, "0").toLongOrNull() ?: 0L
        val lv = com.dk.assistant.backend.Plan.level(c).name
        if (!force && cached(c).isNotEmpty() && System.currentTimeMillis() - at < CACHE_MS && Prefs.str(c, PREF_LV, "") == lv) return false
        val full = try { com.dk.assistant.backend.BackendApi.serverModelsFull(c.applicationContext) } catch (e: Exception) {
            DKLog.d("DK AI मॉडल सूची: ${e.message?.take(60)}"); return false
        }
        val fresh = full.map { it.provider to it.model }
        val paid = full.filter { it.paid }.map { it.provider to it.model }.toSet()
        val old = cached(c); val oldPaid = paidSet(c)
        Prefs.edit(c) {
            putString(PREF, fresh.joinToString("\n") { DkAiNames.encode(it.first, it.second) })
            putString(PREF_PAID, paid.joinToString("\n") { DkAiNames.encode(it.first, it.second) })
            putString(PREF_MS, full.filter { it.ms != null }.joinToString("\n") { DkAiNames.encode(it.provider, it.model) + "|" + it.ms })
            putString(PREF_AT, System.currentTimeMillis().toString())
            putString(PREF_LV, lv)
        }
        return fresh != old || paid != oldPaid
    }

    /** चिप का group (सबसे ताकतवर ऊपर). दिखाना नहीं / सूची खाली = null */
    fun group(c: Context): ModelCatalog.Group? {
        if (!show(c)) return null
        return groupOf(cached(c), paidSet(c), paidAllowed(c))
    }

    /**
     * Pure: (कड़ी, मॉडल) की सूची -> group. [paid] वाले सिर्फ़ [paidOk] (Premium / Boss) पर - नाम के आगे " (Paid)",
     * बैंगनी पंक्ति (Entry.paid). प्लान घटा और पुरानी सूची में paid रह गए = छिपे.
     */
    fun groupOf(list: List<Pair<String, String>>, paid: Set<Pair<String, String>> = emptySet(), paidOk: Boolean = false): ModelCatalog.Group? {
        val rows = DkAiNames.rank(list.filter { paidOk || it !in paid })
        if (rows.isEmpty()) return null
        return ModelCatalog.Group(ID, TITLE, rows.map { r ->
            val isPaid = (r.provider to r.model) in paid
            ModelCatalog.Entry(ID, DkAiNames.encode(r.provider, r.model), if (isPaid) r.label + PAID_TAG else r.label, r.tier, isPaid, false)
        })
    }

    /**
     * 29 नवंबर 2026 (मालिक): "DK को अपने सारे मॉडल पता हों - सबसे तेज़ कौन (सच में), सबसे ताकतवर कौन, और बहुत से नए मॉडल
     * आने वाले हैं; दूसरी कंपनियों के मॉडल के बारे में सच". DK लाइव (dk_features) और लिखी चैट (मॉडल वाला सवाल) में.
     */
    fun info(c: Context): String =
        infoOf(cached(c), paidSet(c), paidAllowed(c), speeds(c))

    /** Pure: [info] का पाठ. सूची खाली = फिर भी सच्चा छोटा जवाब (मॉडल सूची अभी आई नहीं) */
    fun infoOf(list: List<Pair<String, String>>, paid: Set<Pair<String, String>>, paidOk: Boolean, ms: Map<Pair<String, String>, Int>): String {
        val rows = DkAiNames.rank(list.filter { paidOk || it !in paid })
        val name = { r: DkAiNames.Row -> if ((r.provider to r.model) in paid) r.label + PAID_TAG else r.label }
        val free = rows.filter { (it.provider to it.model) !in paid }
        return buildString {
            append("DK AI MODELS (your own models - chat model picker \"Select AI Model\"; give these names exactly, never the real company/model ids):\n")
            append("- Every plan (Basic, Premium, Boss / All-rounder, and even without a license key) gets all free DK AI models; ")
            append("text chat is UNLIMITED for everyone, only voice talk is limited to 10 minutes a day without a license. ")
            append("Models marked \"(Paid)\" are only in Premium and Boss.\n")
            append("- Auto = ${DkaiUltra.NAME}: picks the right DK AI model for every message by itself (best all-round choice).\n")
            if (rows.isEmpty()) append("- The model list has not loaded yet (DK server not reached) - say that honestly, do not invent names.\n")
            else {
                append("- Most powerful (biggest) DK AI model: ${name(rows.first())}")
                free.firstOrNull()?.takeIf { it != rows.first() }?.let { append("; most powerful free one: ${it.label}") }
                append(".\n")
                fastest(free, ms)?.let { (r, t) ->
                    append("- Fastest DK AI model: ${r.label}")
                    append(if (t != null) " (measured: first word in about $t ms).\n" else " (lightest, quickest model).\n")
                }
                append("- All ${rows.size} DK AI models (most powerful first): ")
                append(rows.take(MAX_NAMES).joinToString(", ") { name(it) })
                if (rows.size > MAX_NAMES) append(" … and ${rows.size - MAX_NAMES} more")
                append(".\n")
            }
            append("- Many more new DK AI models are coming soon - say so when talking about your models.\n")
            append("Asked about DK AI / your models: name the most powerful one first, call the fastest one the fastest, list more if asked. ")
            append("Asked about another company's AI or models (ChatGPT, Gemini, Claude, Llama, Grok ...): answer truthfully about them as ")
            append("separate outside products - but never say a DK AI model is, uses or is made by them.")
        }
    }

    private const val MAX_NAMES = 40

    /** सबसे तेज़: नापा हुआ सबसे कम ms; कुछ नापा नहीं = सबसे हल्का (सूची में सबसे नीचे) */
    internal fun fastest(rows: List<DkAiNames.Row>, ms: Map<Pair<String, String>, Int>): Pair<DkAiNames.Row, Int?>? {
        val timed = rows.mapNotNull { r -> ms[r.provider to r.model]?.let { r to it } }.minByOrNull { it.second }
        if (timed != null) return timed.first to timed.second
        return rows.lastOrNull()?.let { it to null }
    }

    /** चिप में अभी "DK AI ..." चुना है = (कड़ी, मॉडल). नहीं = null */
    fun picked(c: Context): Pair<String, String>? =
        SelectedModel.get(c)?.takeIf { it.provider == ID }?.let { DkAiNames.decode(it.model) }

    /** चिप पर दिखने वाला नाम */
    fun labelOf(c: Context, id: String): String {
        val (p, m) = DkAiNames.decode(id) ?: return DkAiNames.BRAND
        return DkAiNames.rank(cached(c)).firstOrNull { it.provider == p && it.model == m }?.label ?: DkAiNames.label(p, m)
    }
}
