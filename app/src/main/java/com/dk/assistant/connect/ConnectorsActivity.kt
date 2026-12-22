package com.dk.assistant.connect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.dk.assistant.DKLog
import com.dk.assistant.Glass
import com.dk.assistant.OrbView
import com.dk.assistant.R
import com.dk.assistant.SettingsActivity
import com.dk.assistant.UiLang
import com.dk.assistant.ui.CollapsibleSection
import com.google.android.gms.auth.api.identity.Identity
import java.security.MessageDigest

/**
 * v3.72: सेटिंग्स → कनेक्टर. हर कनेक्टर एक कार्ड: हाल (✓ जुड़ा / ✗), जोड़ो / हटाओ, जाँचो.
 * Google = एक बार Cloud Console की तैयारी (package + SHA-1 यहीं दिखता है), फिर हर कनेक्टर पर "जोड़ो" = Google की Allow स्क्रीन.
 * Facebook Page / Instagram Business = Page token चिपकाओ. MCP = कोई भी server URL (+ token).
 */
class ConnectorsActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_CONNECT = "connect_id"
        const val RELOGIN_HI = "नई इजाज़तें जुड़ी हैं (जैसे मेल भेजना) - एक बार \"डिस्कनेक्ट\" करके फिर \"खाता जोड़ो\" दबाएँ"
    }
    /** 23 नवंबर 2026 (मालिक): टैबलेट पर पूरा UI स्क्रीन के अनुपात में बड़ा; फ़ोन पर कुछ नहीं बदलता ([UiFit.tablet]) */
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    private lateinit var container: LinearLayout
    private val dp by lazy { resources.displayMetrics.density }
    private var openId: String? = null
    private var pendingGoogle: ConnectorDef? = null
    /** 9 दिसंबर 2026: इस कनेक्टर के लिए popup से चुना Google ईमेल (इजाज़त मिलते ही इसी के साथ सहेजा जाता है) */
    private var pendingEmail: String? = null
    // 24 नवंबर 2026: ऊपर की सूची (फ़ोटो जैसी) - खोज, चिप, पंक्तियाँ
    private var query = ""
    private var filter = ConnectorList.Filter.ALL
    private var listBox: LinearLayout? = null
    private var scrollToOpen = false
    private var openView: View? = null

    private val googleUi = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val d = pendingGoogle ?: return@registerForActivityResult
        pendingGoogle = null
        try {
            val r = Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(res.data)
            if (!r.accessToken.isNullOrBlank()) done(d, pendingEmail, r.accessToken) else toast("Google ने इजाज़त नहीं दी")
        } catch (e: Exception) {
            toast(GoogleAuth.explain(e))
        }
    }

    /** 9 दिसंबर 2026: कनेक्टर का खाता-चुनने वाला popup (फ़ोन के सारे Google खाते + "Add account") - चुना ईमेल = [authorizeFor] */
    private val googlePick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val d = pendingGoogle ?: return@registerForActivityResult
        val email = GoogleAuth.pickedAccount(res.data)
        if (email == null) { pendingGoogle = null; toast("कोई खाता नहीं चुना"); return@registerForActivityResult }
        authorizeFor(d, email)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        com.dk.assistant.PlainLook.install(this)   // 14 नवंबर 2026 (मालिक): होम (DKAI) जैसा सपाट रूप, काँच/ग्लासी नहीं
        Glass.install(this)
        container = findViewById(R.id.container)
        findViewById<OrbView>(R.id.miniOrb).mini = true
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.txtTitle).text = "कनेक्टर"
        build()
        if (savedInstanceState == null) startFromChat(intent?.getStringExtra(EXTRA_CONNECT))
    }

    /** 22 दिसंबर 2026 (मालिक): चैट के कार्ड का "+" = उसी कनेक्टर का जोड़ना सीधे शुरू ([ConnectCard]) */
    private var fromChat = false

    private fun startFromChat(id: String?) {
        val r = id?.let { x -> ConnectorList.rows().firstOrNull { it.id == x } } ?: return
        fromChat = true; openId = r.section; scrollToOpen = true; build()
        if (Catalog.byId(r.id)?.let { it in ConnectorStore.connected(this) } == true) {
            toast(r.title + ": " + UiLang.s("पहले से जुड़ा है"))
        } else {
            add(r)
        }
    }

    /** जुड़ गया: चैट में "क्या-क्या कर सकता हूँ" + DK लाइव को सूचना; चैट से आए थे तो वापस चैट */
    private fun connected(d: ConnectorDef, email: String?) {
        ConnectorStatus.announce(this, d, email)
        if (fromChat) finish()
    }

    private fun build() {
        container.removeAllViews()
        openView = null
        note("अपने खाते (Gmail, Drive, Calendar, GitHub, Facebook Page, Instagram…) जोड़िए - फिर DK लाइव से बोलकर काम: \"मेरे नए मेल पढ़ो\", \"कल 4 बजे मीटिंग डालो\", \"Drive में बिल ढूँढो\".\n" +
            "भेजना, मिटाना, शेयर या पोस्ट करने से पहले DK हमेशा पूछेगा. पढ़ना/खोजना सीधे.\n" +
            "Token सिर्फ़ इसी फ़ोन में रहते हैं (Android Keystore से बंद) - किसी server पर नहीं जाते. सब मुफ़्त (निजी इस्तेमाल).")

        listCard()   // 24 नवंबर 2026 (मालिक): हर जुड़ने वाली चीज़ की एक साफ़ सूची - आइकन, नाम, विवरण, + / −
        // 25 नवंबर 2026 (मालिक: "दो-दो नहीं दिखना चाहिए"): नीचे बिना फ़ोटो वाली पुरानी पंक्तियाँ नहीं -
        // सूची में जिस पर दबाया, सिर्फ़ उसी का पूरा हिस्सा (काम, जाँचो, token, server) सूची के ठीक नीचे खुलता है
        detailFor(openId)
        section("g_setup", "Google: एक बार की तैयारी", "Drive, Gmail, Calendar वग़ैरह के लिए - 10 मिनट, सिर्फ़ एक बार") { box -> googleSetup(box) }
        section("later", "जल्द आने वाले", null) { box ->
            text(box, "Notion, Telegram bot, Spotify, Microsoft Outlook / OneDrive, Dropbox - अगले version में.\n" +
                "तब तक: इनमें से किसी का MCP server हो तो नीचे \"MCP server\" में URL डालकर अभी जोड़ सकते हैं.")
        }
        space()
        val ov = openView
        if (scrollToOpen && ov != null) container.post { (container.parent as? android.widget.ScrollView)?.smoothScrollTo(0, ov.top) }
        scrollToOpen = false
    }

    // ------------------------------------------------------------ सूची (फ़ोटो जैसी)
    private fun listCard() {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, (12 * dp).toInt(), 0, (8 * dp).toInt()) }
        val sb = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundResource(R.drawable.cn_search)
            setPadding((14 * dp).toInt(), 0, (14 * dp).toInt(), 0)
        }
        sb.addView(ImageView(this).apply { setImageResource(R.drawable.ic_cn_search) }, LinearLayout.LayoutParams((20 * dp).toInt(), (20 * dp).toInt()))
        sb.addView(EditText(this).apply {
            hint = UiLang.s("कनेक्टर खोजें (Gmail, YouTube, Instagram…)"); background = null; isSingleLine = true; textSize = 15f
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0x80FFFFFF.toInt()); setPadding((10 * dp).toInt(), (14 * dp).toInt(), 0, (14 * dp).toInt())
            setText(query)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(e: Editable?) { query = e?.toString().orEmpty(); fillList() }
            })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wrap.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, (12 * dp).toInt(), 0, 0) }
        val pairs = listOf(ConnectorList.Filter.ALL to "सब", ConnectorList.Filter.CONNECTED to "जुड़े हुए")
        fun paint() { for (i in 0 until chips.childCount) chips.getChildAt(i).alpha = if (pairs[i].first == filter) 1f else 0.55f }
        pairs.forEach { (f, t) ->
            chips.addView(TextView(this).apply {
                text = UiLang.s(t); textSize = 15f; setTextColor(0xFFFFFFFF.toInt()); setBackgroundResource(R.drawable.cn_chip)
                setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt())
                setOnClickListener { filter = f; paint(); fillList() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = (8 * dp).toInt() })
        }
        paint()
        wrap.addView(chips)
        wrap.addView(TextView(this).apply {
            text = UiLang.s("कनेक्टर"); textSize = 18f; setTextColor(0xFFFFFFFF.toInt()); setPadding((2 * dp).toInt(), (16 * dp).toInt(), 0, (4 * dp).toInt())
        })
        val lb = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listBox = lb
        wrap.addView(lb)
        container.addView(wrap)
        fillList()
    }

    /** कौन-सा कनेक्टर जुड़ा है (सूची के लिए) */
    private fun connectedIds(): Set<String> =
        ConnectorStore.connected(this).map { it.id }.toSet() + (if (ConnectorStore.mcpServers(this).isNotEmpty()) setOf("mcp") else emptySet())

    private fun fillList() {
        val lb = listBox ?: return
        lb.removeAllViews()
        val on = connectedIds()
        val rows = ConnectorList.filter(ConnectorList.rows(), query, filter) { it in on }
        if (rows.isEmpty()) lb.addView(TextView(this).apply {
            text = UiLang.s(if (filter == ConnectorList.Filter.CONNECTED && query.isBlank()) "अभी कोई कनेक्टर नहीं जुड़ा - \"सब\" में से + दबाकर जोड़ें" else "कुछ नहीं मिला")
            textSize = 14f; setTextColor(0x99FFFFFF.toInt()); setPadding(0, (12 * dp).toInt(), 0, (12 * dp).toInt())
        })
        rows.forEach { r -> lb.addView(rowView(r, r.id in on)) }
    }

    private fun rowView(r: ConnectorList.Row, on: Boolean): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (10 * dp).toInt(), 0, (10 * dp).toInt()); isClickable = true
            setOnClickListener { openId = r.section; scrollToOpen = true; build() }
        }
        val tile = FrameLayout(this).apply { setBackgroundResource(R.drawable.cn_tile) }
        tile.addView(ImageView(this).apply { setImageResource(r.icon); contentDescription = r.title },
            FrameLayout.LayoutParams((28 * dp).toInt(), (28 * dp).toInt(), Gravity.CENTER))
        box.addView(tile, LinearLayout.LayoutParams((52 * dp).toInt(), (52 * dp).toInt()))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((14 * dp).toInt(), 0, (8 * dp).toInt(), 0) }
        texts.addView(TextView(this).apply {
            text = r.title + if (on) "  " + UiLang.s("✓ जुड़ा") else ""
            textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
        })
        texts.addView(TextView(this).apply { text = UiLang.s(r.sub); textSize = 13f; setTextColor(0x99FFFFFF.toInt()); maxLines = 2 })
        // 9 दिसंबर 2026: जुड़ा Google कनेक्टर = किस ईमेल से जुड़ा है
        if (on && r.kind == Kind.GOOGLE) ConnectorStore.googleAccount(this, r.id).takeIf { it.isNotBlank() }?.let { em ->
            texts.addView(TextView(this).apply { text = em; textSize = 12f; setTextColor(0xCCFFFFFF.toInt()); maxLines = 1 })
        }
        // 9 दिसंबर 2026 (मालिक): नई इजाज़तें (Gmail भेजना आदि) = एक बार दोबारा लॉगिन, साफ़ दिखे
        if (on && ConnectorStore.needsRelogin(this, r.id)) texts.addView(TextView(this).apply {
            text = UiLang.s(RELOGIN_HI); textSize = 12f; setTextColor(0xFFF5B342.toInt()); maxLines = 3
        })
        box.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(ImageButton(this).apply {
            setImageResource(ConnectorList.actionIcon(on)); setBackgroundColor(0); scaleType = ImageView.ScaleType.CENTER
            contentDescription = UiLang.s(if (on) "हटाओ" else "जोड़ो")
            setOnClickListener { if (on) askRemove(r) else add(r) }
        }, LinearLayout.LayoutParams((44 * dp).toInt(), (44 * dp).toInt()))
        return box
    }

    /** "+" = जोड़ो: Google (YouTube समेत) = सीधे Google की इजाज़त (OAuth); बाकी = उसका पूरा हिस्सा खोलो */
    private fun add(r: ConnectorList.Row) {
        when (r.kind) {
            Kind.GOOGLE -> Catalog.ALL.firstOrNull { it.id == r.id }?.let { googleConnect(it) }
            Kind.GITHUB -> if (com.dk.assistant.Prefs.ghToken(this).isBlank()) {
                toast("पहले GitHub token डालें - सेटिंग्स → कोडिंग एजेंट"); startActivity(Intent(this, SettingsActivity::class.java).putExtra("section", "coder"))
            } else {
                getSharedPreferences("dk_connect", MODE_PRIVATE).edit().putBoolean("on_github", true).apply(); openId = r.section; build()
                connected(Catalog.GITHUB, null)
            }
            else -> { openId = r.section; scrollToOpen = true; build(); toast(if (r.kind == Kind.META) "नीचे Facebook Page वाले हिस्से में token डालकर \"पेज जोड़ो\" दबाएँ" else "नीचे server का URL डालें") }
        }
    }

    /** "−" = हटाओ (पहले पूछो). हर प्लेटफ़ॉर्म अलग */
    private fun askRemove(r: ConnectorList.Row) {
        com.dk.assistant.UiDialog(this).setTitle(r.title + " " + UiLang.s("हटाएँ?"))
            .setMessage(UiLang.s("DK लाइव इसके काम नहीं कर पाएगा। बाद में + दबाकर फिर जोड़ सकते हैं।"))
            .setPositiveButton(UiLang.s("हाँ, हटाओ")) { _, _ -> remove(r) }
            .setNegativeButton(UiLang.s("रद्द"), null).show()
    }

    private fun remove(r: ConnectorList.Row) {
        when (r.kind) {
            Kind.GOOGLE -> ConnectorStore.clearGoogle(this, r.id)   // सिर्फ़ इसी कनेक्टर का खाता + token
            Kind.GITHUB -> getSharedPreferences("dk_connect", MODE_PRIVATE).edit().putBoolean("on_github", false).apply()
            Kind.META -> {
                ConnectorStore.setOn(this, r.id, false)
                // दोनों हटे = token भी फ़ोन से मिटाओ
                if (!ConnectorStore.isOn(this, "fb_page") && !ConnectorStore.isOn(this, "instagram")) {
                    ConnectorStore.setSecret(this, "meta_token", null); ConnectorStore.setMetaPages(this, emptyList())
                }
            }
            else -> { openId = r.section; scrollToOpen = true }
        }
        build()
        toast(r.title + ": " + UiLang.s(if (r.kind == Kind.MCP) "नीचे हर server के साथ \"हटाओ\" है" else "हटा दिया"))
    }

    /** सूची में चुने कनेक्टर का पूरा हिस्सा (एक ही) - [ConnectorList.detailKind] */
    private fun detailFor(id: String?) {
        when (ConnectorList.detailKind(id)) {
            Kind.GOOGLE -> Catalog.GOOGLE.firstOrNull { it.id == id }?.let { googleCard(it) }
            Kind.GITHUB -> githubCard()
            Kind.META -> { metaCard(); agentCard() }
            Kind.MCP -> mcpCard()
            Kind.AGENT, null -> Unit
        }
    }

    // ------------------------------------------------------------ Google
    private fun googleSetup(box: LinearLayout) {
        val sha = sha1()
        text(box, "1. console.cloud.google.com खोलें → नया Project बनाएँ (जैसे \"DK\").\n" +
            "2. APIs & Services → Library: Google Drive, Gmail, Google Calendar, People, Tasks, Google Sheets, Google Docs, YouTube Data API v3 - जो चाहिए उन्हें Enable करें.\n" +
            "3. OAuth consent screen (Google Auth Platform): User type External, ऐप का नाम DK, अपना ईमेल. Audience में Publish app (In production) करें - Testing में login 7 दिन में ख़त्म हो जाता है.\n" +
            "4. Clients → Create client → Android: package नीचे वाला, SHA-1 नीचे वाला.\n" +
            "5. यहाँ वापस आकर जिस कनेक्टर को चाहें उस पर \"खाता जोड़ो\" दबाएँ.\n" +
            "Google \"यह ऐप जाँचा नहीं गया\" दिखाए तो Advanced → Go to DK दबाएँ - यह आपका अपना ऐप है.")
        label(box, "Package"); value(box, packageName)
        label(box, "SHA-1 (इस APK की signing key)"); value(box, sha ?: "नहीं मिला")
        row(box, button("SHA-1 कॉपी करें") { copy("SHA-1", sha.orEmpty()) }, button("Package कॉपी करें") { copy("package", packageName) })
        hint(box, "हर नया APK एक ही key से बनता है, इसलिए SHA-1 वही रहता है. Debug APK की key अलग हो तो उसका SHA-1 भी अलग Android client में जोड़ें.")
    }

    private fun googleCard(d: ConnectorDef) {
        val on = ConnectorStore.isOn(this, d.id)
        val email = ConnectorStore.googleAccount(this, d.id)
        section(d.id, d.title + "  •  " + status(on), d.sub) { box ->
            // 9 दिसंबर 2026 (मालिक): कनेक्टर किस ईमेल से जुड़ा है + "अकाउंट बदलो" / "डिस्कनेक्ट"
            if (on) {
                label(box, "जुड़ा खाता")
                if (ConnectorStore.needsRelogin(this, d.id)) hint(box, RELOGIN_HI)
                if (email.isNotBlank()) value(box, email)
                else hint(box, "ईमेल सहेजा नहीं (पहले का जुड़ाव) - \"अकाउंट बदलो\" दबाकर खाता चुनें")
            }
            actions(box, d)
            if (on) row(box,
                button("अकाउंट बदलो") { googleConnect(d) },
                button("डिस्कनेक्ट") { disconnectGoogle(d) },
                button("जाँचो") { probe(d) })
            else row(box,
                button("खाता जोड़ो") { googleConnect(d) },
                button("जाँचो") { probe(d) })
            hint(box, "हर कनेक्टर अलग Google खाते से जुड़ सकता है - खाता चुनने की स्क्रीन में \"Add account\" से नया ईमेल जोड़ें.")
        }
    }

    /** डिस्कनेक्ट = सिर्फ़ इसी कनेक्टर का खाता + token; बाकी कनेक्टर वैसे ही */
    private fun disconnectGoogle(d: ConnectorDef) {
        ConnectorStore.clearGoogle(this, d.id); openId = d.id; build()
        toast(d.title + ": " + UiLang.s("डिस्कनेक्ट हो गया - Google की इजाज़त पूरी तरह हटाने: myaccount.google.com/permissions"))
    }

    /**
     * 9 दिसंबर 2026 (मालिक: "कनेक्टर पर सिर्फ़ Drive वाला ईमेल, दूसरा खाता चुनने का मौका नहीं"):
     * पहले Android का खाता-चुनने वाला popup (पहले से कोई खाता चुना नहीं, हर बार दिखे), फिर चुने खाते पर ही इजाज़त.
     * अकाउंट बदलते समय पुराना खाता तभी हटता है जब नया जुड़ जाए (बीच में रद्द = पुराना वैसा ही).
     */
    private fun googleConnect(d: ConnectorDef) {
        openId = d.id
        pendingGoogle = d; pendingEmail = null
        try { googlePick.launch(GoogleAuth.connectorPickIntent(d.title + " " + UiLang.s("किस Google खाते से जोड़ें?"))) }
        catch (e: Exception) { DKLog.d("कनेक्टर Google: खाता popup नहीं खुला (${e.javaClass.simpleName})"); authorizeFor(d, null) }
    }

    private fun authorizeFor(d: ConnectorDef, email: String?) {
        pendingGoogle = null; pendingEmail = email
        try {
            Identity.getAuthorizationClient(this).authorize(GoogleAuth.request(d.scopes, email))
                .addOnSuccessListener { r ->
                    val pi = r.pendingIntent
                    if (r.hasResolution() && pi != null) {
                        pendingGoogle = d
                        try { googleUi.launch(IntentSenderRequest.Builder(pi.intentSender).build()) } catch (e: Exception) { pendingGoogle = null; toast(GoogleAuth.explain(e)) }
                    } else if (!r.accessToken.isNullOrBlank()) done(d, email, r.accessToken)
                    else toast("Google ने token नहीं दिया")
                }
                .addOnFailureListener { e -> DKLog.d("कनेक्टर Google: ${e.message?.take(120)}"); toast(GoogleAuth.explain(e)) }
        } catch (e: Exception) { toast(GoogleAuth.explain(e)) }
    }

    private fun done(d: ConnectorDef, email: String?, token: String?) {
        ConnectorStore.setGoogle(this, d.id, email, token); pendingEmail = null; openId = d.id; build()
        toast(d.title + ": " + UiLang.s("जुड़ गया") + (email?.let { " ($it)" } ?: ""))
        connected(d, email)
    }

    // ------------------------------------------------------------ GitHub
    private fun githubCard() {
        val d = Catalog.GITHUB
        val has = com.dk.assistant.Prefs.ghToken(this).isNotBlank()
        val on = d in ConnectorStore.connected(this)
        section(d.id, d.title + "  •  " + status(on), d.sub) { box ->
            actions(box, d)
            if (!has) hint(box, "GitHub token अभी नहीं है - सेटिंग्स → कोडिंग एजेंट में डालें (वही token यहाँ काम आता है).")
            row(box,
                button("token सेटिंग") { startActivity(Intent(this, SettingsActivity::class.java).putExtra("section", "coder")) },
                button(if (on) "DK लाइव से हटाओ" else "DK लाइव में जोड़ो") {
                    getSharedPreferences("dk_connect", MODE_PRIVATE).edit().putBoolean("on_github", !on).apply(); openId = d.id; build()
                },
                button("जाँचो") { probe(d) })
        }
    }

    // ------------------------------------------------------------ Facebook Page + Instagram Business
    private fun metaCard() {
        val pages = ConnectorStore.metaPages(this)
        val on = ConnectorStore.isOn(this, "fb_page") && pages.isNotEmpty()
        val ig = pages.firstOrNull { it.igId.isNotBlank() }
        section("meta", "Facebook Page / Instagram Business  •  " + status(on), "अपने पेज और Business/Creator Instagram के काम (Graph API)") { box ->
            if (on) {
                text(box, UiLang.s("जुड़े पेज:") + " " + pages.joinToString(", ") { it.name } + "\n" +
                    "Instagram: " + (ig?.let { "@" + it.igUser } ?: UiLang.s("पेज से कोई Business/Creator Instagram जुड़ा नहीं")))
            }
            label(box, "Facebook Page के काम"); actions(box, Catalog.FB_PAGE, false)
            label(box, "Instagram के काम"); actions(box, Catalog.INSTAGRAM, false)
            CollapsibleSection.add(this, box, "Token कैसे मिलेगा (एक बार)", null) { g ->
                text(g, "1. developers.facebook.com → My Apps → Create app (Business). Facebook Login for Business / Instagram जोड़ें.\n" +
                    "2. Tools → Graph API Explorer: अपना ऐप चुनें, Get User Access Token - इजाज़तें: pages_show_list, pages_read_engagement, pages_manage_posts, pages_manage_engagement, instagram_basic, instagram_content_publish, instagram_manage_comments, read_insights, instagram_manage_insights (सोशल रिव्यू के लिए).\n" +
                    "3. Access Token Debugger में Extend Access Token दबाएँ (लंबा token, ~60 दिन).\n" +
                    "4. वही token नीचे चिपकाएँ - DK खुद आपके पेजों के Page token ले लेता है (जो ख़त्म नहीं होते).\n" +
                    "Instagram: अकाउंट Business या Creator हो और Facebook Page से जुड़ा हो (Instagram ऐप → Settings → Account type). निजी अकाउंट API से नहीं जुड़ता - उसके लिए फ़ोन-एजेंट.\n" +
                    "अपने पेज/अकाउंट के लिए Meta App Review की ज़रूरत नहीं.")
            }
            val tok = input(box, "Token (User या Page access token)", true)
            row(box,
                button(if (on) "token बदलो" else "पेज जोड़ो") { metaConnect(tok.text.toString().trim()) },
                button("हटाओ") {
                    ConnectorStore.setSecret(this, "meta_token", null); ConnectorStore.setMetaPages(this, emptyList())
                    ConnectorStore.setOn(this, "fb_page", false); ConnectorStore.setOn(this, "instagram", false); openId = "meta"; build()
                },
                button("जाँचो") { probe(Catalog.FB_PAGE) })
        }
    }

    private fun metaConnect(token: String) {
        if (token.length < 20) { toast("पहले token चिपकाएँ"); return }
        toast("जाँच रहा हूँ…")
        Thread {
            val res = try {
                val p = ConnectorRunner.loadPages(token)
                if (p.isEmpty()) "इस token से कोई Facebook Page नहीं मिला"
                else {
                    ConnectorStore.setSecret(this, "meta_token", token); ConnectorStore.setMetaPages(this, p)
                    ConnectorStore.setOn(this, "fb_page", true); ConnectorStore.setOn(this, "instagram", p.any { it.igId.isNotBlank() })
                    null
                }
            } catch (e: Exception) { e.message ?: "जुड़ नहीं पाया" }
            runOnUiThread {
                openId = "meta"; build(); toast(res ?: UiLang.s("Facebook Page जुड़ गया"))
                if (res == null) connected(Catalog.FB_PAGE, null)
            }
        }.start()
    }

    // ------------------------------------------------------------ निजी FB / IG (फ़ोन-एजेंट)
    private fun agentCard() {
        section("agent", "Facebook / Instagram निजी अकाउंट", "फ़ोन-एजेंट से - कोई token नहीं") { box ->
            text(box, "निजी Facebook प्रोफ़ाइल और निजी Instagram पर Meta किसी ऐप को API से पोस्ट नहीं करने देता.\n" +
                "इसलिए DK का पहले से चल रहा फ़ोन-एजेंट (Accessibility) यह काम Facebook / Instagram ऐप खोलकर करता है - पोस्ट, स्टोरी, मैसेज, कमेंट.\n" +
                "बोलिए: \"Instagram पर यह फ़ोटो पोस्ट करो\" या \"Facebook पर राहुल को मैसेज भेजो\". पोस्ट/भेजने से पहले DK पूछेगा.")
            hint(box, if (com.dk.assistant.Setup.accessibilityOn(this)) "Accessibility: ✓ चालू" else "Accessibility: ✗ बंद - सेटिंग्स → Accessibility में चालू करें")
        }
    }

    // ------------------------------------------------------------ MCP
    private fun mcpCard() {
        val list = ConnectorStore.mcpServers(this)
        section("mcp", "MCP server (कोई भी ऐप)  •  " + list.size, "Notion, Slack, Jira… किसी का भी MCP server URL डालें - उसके सारे tools DK लाइव में") { box ->
            list.forEach { s ->
                val risky = s.tools.count { it.risky }
                text(box, "${s.name}  (${s.id})\n${s.url}\n" + UiLang.s("tools:") + " ${s.tools.size} • " + UiLang.s("पूछकर:") + " $risky\n" +
                    s.tools.take(12).joinToString(", ") { it.name + if (it.risky) "*" else "" })
                row(box,
                    button("tools फिर से लो") { mcpAdd(s.id, s.name, s.url, null) },
                    button("हटाओ") { ConnectorStore.removeMcp(this, s.id); openId = "mcp"; build() })
            }
            // 22 दिसंबर 2026 (मालिक: "ज़ेप्टो, स्विगी, ज़ोमैटो - जो फ़्री में सीधे कनेक्टर से जुड़ें"): आधिकारिक, मुफ़्त MCP server
            label(box, "तैयार कनेक्टर (मुफ़्त, आधिकारिक)")
            McpOAuth.PRESETS.filter { p -> list.none { it.url.trimEnd('/') == p.url } }.forEach { p ->
                text(box, "${p.name}\n${p.note}")
                row(box, button("लॉगिन करके जोड़ो") { mcpAdd(ConnectorStore.newMcpId(this), p.name, p.url, "") })
            }
            hint(box, "ब्राउज़र में अपने खाते से लॉगिन करें, फिर DK पर वापस आएँ. ऑर्डर / बुकिंग से पहले DK हमेशा पूछेगा. " +
                "Blinkit, Flipkart, Amazon, Meesho का कोई मुफ़्त आधिकारिक कनेक्टर अभी नहीं है - उनका काम DK ऐप खोलकर करता है.")
            label(box, "नया server जोड़ें")
            val name = input(box, "नाम (जैसे Notion)", false)
            val url = input(box, "URL (https://…/mcp)", false)
            val tok = input(box, "Token (ज़रूरत हो तो)", true)
            row(box, button("server जोड़ो") {
                val u = url.text.toString().trim()
                if (!u.startsWith("https://") && !u.startsWith("http://")) toast("सही URL डालें (https://…)")
                else mcpAdd(ConnectorStore.newMcpId(this), name.text.toString().trim(), u, tok.text.toString().trim())
            })
            hint(box, "सिर्फ़ Streamable HTTP वाले server (URL). * = भेजने/बदलने वाला tool, DK पहले पूछेगा.")
        }
    }

    private fun mcpAdd(id: String, name: String, url: String, token: String?) {
        toast("जोड़ रहा हूँ…")
        Thread {
            val res = try {
                var t = token ?: ConnectorStore.secret(this, "mcp_tok_$id")
                var tok = token
                var oauth: org.json.JSONObject? = null
                // 22 दिसंबर 2026: token नहीं और server 401 दे = MCP वाला लॉगिन (Zepto / Swiggy / Zomato) - ब्राउज़र में
                val (srv, tools) = try { McpClient.discover(url, t) } catch (e: ConnectorRunner.HttpErr) {
                    if (e.code != 401 && e.code != 403) throw e
                    if (token == null && McpOAuth.refresh(this, id)) t = ConnectorStore.secret(this, "mcp_tok_$id")
                    else {
                        runOnUiThread { toast("ब्राउज़र में लॉगिन कीजिए…") }
                        val (at, blob) = McpOAuth.login(this, url); t = at; tok = at; oauth = blob
                    }
                    McpClient.discover(url, t)
                }
                if (tools.isEmpty()) "server से कोई tool नहीं मिला"
                else {
                    ConnectorStore.saveMcp(this, ConnectorStore.McpServer(id, name.ifBlank { srv.ifBlank { id } }, url, tools), tok)
                    oauth?.let { McpOAuth.save(this, id, it) }; null
                }
            } catch (e: Exception) { UiLang.s("जुड़ नहीं पाया:") + " " + (e.message ?: e.javaClass.simpleName).take(160) }
            runOnUiThread { openId = "mcp"; build(); toast(res ?: UiLang.s("MCP server जुड़ गया")) }
        }.start()
    }

    // ------------------------------------------------------------ जाँच
    private fun probe(d: ConnectorDef) {
        toast("जाँच रहा हूँ…")
        Thread {
            val r = ConnectorRunner.probe(this, d)
            runOnUiThread {
                androidx.appcompat.app.AlertDialog.Builder(this).setTitle(d.title)
                    .setMessage(UiLang.t(r.take(1500))).setPositiveButton("OK", null).show()
            }
        }.start()
    }

    // ------------------------------------------------------------ छोटे UI helpers (SettingsActivity जैसे)
    private fun status(on: Boolean) = UiLang.s(if (on) "✓ जुड़ा" else "✗ नहीं जुड़ा")

    private fun section(id: String, title: String, sub: String?, body: (LinearLayout) -> Unit) {
        CollapsibleSection.add(this, container, title, sub, startOpen = id == openId, body = body)
        if (id == openId) openView = container.getChildAt(container.childCount - 1)
    }

    private fun actions(box: LinearLayout, d: ConnectorDef, showLabel: Boolean = true) {
        if (showLabel) label(box, "DK लाइव से क्या-क्या")
        text(box, d.tools.joinToString("\n") { "• " + it.name + (if (it.risky) "  " + UiLang.s("(पहले पूछेगा)") else "") + " - " + it.desc })
    }

    private fun note(t: String) {
        container.addView(TextView(this).apply {
            text = t; textSize = 13f; setTextColor(0xCCFFFFFF.toInt()); setBackgroundResource(R.drawable.glass_card)
            val p = (16 * dp).toInt(); setPadding(p, p, p, p)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (12 * dp).toInt() })
    }

    private fun text(box: LinearLayout, t: String) = box.addView(TextView(this).apply {
        text = t; textSize = 13f; setTextColor(0xE6FFFFFF.toInt()); setPadding((4 * dp).toInt(), (8 * dp).toInt(), 0, 0); setLineSpacing(0f, 1.15f)
    })

    private fun label(box: LinearLayout, t: String) = box.addView(TextView(this).apply {
        text = t; textSize = 13f; setTextColor(0xB3FFFFFF.toInt()); setTypeface(typeface, Typeface.BOLD)
        setPadding((4 * dp).toInt(), (12 * dp).toInt(), 0, (2 * dp).toInt())
    })

    private fun value(box: LinearLayout, t: String) = box.addView(TextView(this).apply {
        text = t; textSize = 13f; setTextColor(0xFFFFFFFF.toInt()); setTextIsSelectable(true); typeface = Typeface.MONOSPACE
        setPadding((4 * dp).toInt(), 0, 0, 0)
    })

    private fun hint(box: LinearLayout, t: String) = box.addView(TextView(this).apply {
        text = t; textSize = 12f; setTextColor(0x80FFFFFF.toInt()); setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, 0)
    })

    private fun input(box: LinearLayout, hintT: String, secret: Boolean): EditText {
        val e = EditText(this).apply {
            hint = hintT; setBackgroundResource(R.drawable.glass_input)
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0x66FFFFFF.toInt()); textSize = 14f; isSingleLine = true
            val pd = (12 * dp).toInt(); setPadding(pd + 4, pd, pd, pd)
            inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        box.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * dp).toInt() })
        return e
    }

    private fun button(t: String, onClick: (View) -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 13f; setTextColor(0xFFFFFFFF.toInt()); setBackgroundResource(R.drawable.glass_pill)
        minHeight = 0; minimumHeight = 0
        val ph = (10 * dp).toInt(); setPadding(ph, (8 * dp).toInt(), ph, (8 * dp).toInt())
        setOnClickListener(onClick)
    }

    private fun row(box: LinearLayout, vararg views: View) {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, (10 * dp).toInt(), 0, 0) }
        views.forEach { v -> r.addView(v, LinearLayout.LayoutParams(0, (42 * dp).toInt(), 1f).apply { marginEnd = (8 * dp).toInt() }) }
        box.addView(r)
    }

    private fun space() = container.addView(View(this), LinearLayout.LayoutParams(1, (24 * dp).toInt()))

    private fun copy(label: String, v: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, v))
        toast("कॉपी हो गया")
    }

    private fun toast(t: String) = UiLang.toast(this, t, Toast.LENGTH_LONG).show()

    /** इस APK की signing key का SHA-1 (Google Android OAuth client के लिए) */
    @Suppress("DEPRECATION")
    private fun sha1(): String? = try {
        val sig = if (Build.VERSION.SDK_INT >= 28) {
            val i = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            i.signingInfo?.apkContentsSigners?.firstOrNull()
        } else packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        sig?.let { Hex.colon(MessageDigest.getInstance("SHA-1").digest(it.toByteArray())) }
    } catch (_: Exception) { null }
}

object Hex {
    fun colon(b: ByteArray): String = b.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
}
