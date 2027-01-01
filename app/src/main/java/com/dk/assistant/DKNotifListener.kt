package com.dk.assistant

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/**
 * v3.41: फ़ोन के notification पढ़ना + उनका जवाब (reply) देना.
 * user एक बार Settings -> "Notification access" में DK को इजाज़त देता है.
 * हर नया notification [NotifStore] में (सिर्फ़ memory); reply वाला button (RemoteInput) अलग रखा जाता है
 * ताकि "इसको रिप्लाई कर दो …" पर उसी notification के अंदर से संदेश जाए (WhatsApp/Messages/Telegram…).
 */
class DKNotifListener : NotificationListenerService() {

    companion object {
        @Volatile var instance: DKNotifListener? = null
        /** notification key -> reply action (Android object, NotifStore में नहीं रख सकते) */
        private val replyActions = ConcurrentHashMap<String, Notification.Action>()

        fun enabled(c: Context): Boolean {
            val flat = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: return false
            return flat.split(':').any { ComponentName.unflattenFromString(it)?.packageName == c.packageName }
        }

        fun openSettings(c: Context) {
            try {
                c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                try { c.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Quiet.note(e) }
            }
        }

        /** notification के अंदर से जवाब भेजो. null = भेज दिया, वरना कारण */
        fun reply(c: Context, key: String, message: String): String? {
            val a = replyActions[key] ?: return "इस notification में reply का option नहीं है"
            val inputs = a.remoteInputs?.filter { it.allowFreeFormInput } ?: return "इस notification में reply का option नहीं है"
            if (inputs.isEmpty()) return "इस notification में reply का option नहीं है"
            return try {
                val intent = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                val b = Bundle(); inputs.forEach { b.putCharSequence(it.resultKey, message) }
                RemoteInput.addResultsToIntent(inputs.toTypedArray(), intent, b)
                a.actionIntent.send(c, 0, intent)
                NotifStore.markReplied(key)
                null
            } catch (e: PendingIntent.CanceledException) {
                "वह notification अब पुराना हो गया (हट गया) — ऐप खोलकर भेजना होगा"
            } catch (e: Exception) { DKBug.report("notification", e, "notification से जवाब भेजना"); "reply नहीं गया: ${e.message}" }
        }

        /**
         * 19 दिसंबर 2026 (ऑटो रिप्लाई): इस ऐप की इस बातचीत ([chat] = [com.dk.assistant.autoreply.AutoReplyCore.chatName]) का फ़ोन पर
         * अभी पड़ा, "जवाब दें" वाला notification - पुराना key बेकार हो गया हो तो इससे भेजो. नहीं = null.
         */
        fun replyKeyFor(pkg: String, chat: String): String? {
            val l = instance ?: return null
            return try {
                l.activeNotifications?.lastOrNull { sbn ->
                    val ex = sbn.notification?.extras
                    val t = (ex?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: ex?.getCharSequence(Notification.EXTRA_TITLE))?.toString().orEmpty()
                    sbn.packageName == pkg && replyActions.containsKey(sbn.key) && com.dk.assistant.autoreply.AutoReplyCore.chatName(t) == chat
                }?.key
            } catch (e: Exception) { Quiet.note(e); null }
        }

        /**
         * v3.51: फ़ोन पर अभी पड़े सारे notification ताज़ा पढ़ो (memory खाली/पुरानी हो तो भी सही जवाब).
         * true = पढ़ने वाला जुड़ा है और पढ़ लिया; false = Android ने अलग कर रखा है (फिर से जोड़ने को कहा).
         */
        fun refresh(c: Context): Boolean {
            val l = instance
            if (l == null) {
                try { if (android.os.Build.VERSION.SDK_INT >= 24) NotificationListenerService.requestRebind(ComponentName(c, DKNotifListener::class.java)) } catch (e: Exception) { Quiet.note(e) }
                return false
            }
            return try { l.activeNotifications?.forEach { l.take(it, push = false) }; true } catch (_: Exception) { false }
        }

        /** v3.51: पहले से देखे (key+text) - वही notification दोबारा (update) Live को फिर न बताओ */
        private val seen = ArrayDeque<NotifPush.Seen>()

        private fun findReply(n: Notification): Notification.Action? =
            n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
    }

    override fun onListenerConnected() {
        instance = this
        // पहले से पड़े notification भी ले लो (DK लाइव शुरू होने से पहले वाले)
        try { activeNotifications?.forEach { take(it, push = false) } } catch (e: Exception) { Quiet.note(e) }
        // 13 नवंबर 2026: DK Island - फ़ोन पर पहले से पड़े सारे notification भी
        try { activeNotifications?.forEach { IslandFeed.posted(this, it) } } catch (e: Exception) { Quiet.note(e) }
        // v4: अलग रहने के दौरान ख़त्म हुई ऐप कॉल अटकी न रहे
        try { AppCall.current?.key?.let { k -> if (activeNotifications?.none { it.key == k } != false) AppCall.removed(k) } } catch (e: Exception) { Quiet.note(e) }
        // 13 नवंबर 2026: एक से ज़्यादा ऐप कॉल - जो notification अब नहीं, वह कॉल island में अटकी न रहे
        try { activeNotifications?.let { a -> AppCall.prune(a.map { it.key }.toSet()) } } catch (e: Exception) { Quiet.note(e) }
    }

    /** आख़िरी गुप्त-कोड वाला notification (DK प्रोटेक्टर) - इसे Island / popup में न दिखाएँ */
    @Volatile private var codeKey: String? = null

    override fun onListenerDisconnected() { if (instance === this) instance = null }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn?.let { take(it, push = true) }
        // 18 दिसंबर 2026: DK प्रोटेक्टर का गुप्त कोड वाला मैसेज - DK Island / popup में भी नहीं (पिन न दिखे)
        // 24 दिसंबर 2026: एक बार ही (उसी बातचीत का अगला आम मैसेज फिर दिखे)
        if (sbn != null && codeKey == sbn.key) { codeKey = null; return }
        // 12 नवंबर 2026: DK Privacy - चुने ऐप का notification popup नहीं (पढ़ना / ऑटो रिप्लाई ऊपर पहले ही हो चुका)
        // 13 नवंबर 2026: DK Privacy ने न छिपाया हो तो DK Island की notification सूची में (टैप = वहीं खुले, स्लाइड = हटे)
        sbn?.let {
            val hid = try { PrivacyScreen.onPosted(this, it) } catch (e: Exception) { DKLog.d("DK Privacy: ${e.message}"); false }
            val inIsland = !hid && IslandFeed.posted(this, it)
            // 13 नवंबर 2026 (मालिक): एक ही दिखे - island चालू है तो Android वाला popup / ऊपर वाली पट्टी नहीं (डबल नहीं)
            if (!hid) IslandQuiet.onPosted(this, it, inIsland)
        }
    }

    /** हमने ख़ुद (island के लिए) हटाया / छिपाया = island में और reply का बटन बना रहे; बाकी सब पहले जैसा */
    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: NotificationListenerService.RankingMap?, reason: Int) {
        if (sbn != null && IslandQuiet.keep(sbn.key, sbn.packageName, reason)) return
        sbn?.key?.let { IslandQuiet.gone(it) }
        super.onNotificationRemoved(sbn, rankingMap, reason)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        // हटाया गया notification: reply action बेकार; पर याद रखो (user पूछ सकता है "क्या आया था")
        // DK Privacy ने खुद छिपाया = reply वाला बटन याद रहे (ऑटो रिप्लाई / "इसको रिप्लाई कर दो" चलता रहे)
        sbn?.key?.let { if (!PrivacyScreen.hidByUs(it)) replyActions.remove(it); AppCall.removed(it); IslandFeed.removed(it) }
    }

    private fun take(sbn: StatusBarNotification, push: Boolean) {
        try {
            val n = sbn.notification ?: return
            // v4: WhatsApp / Instagram / Facebook / Messenger… की आने वाली कॉल (ये "लगातार चलने वाले" notification हैं - नीचे छूट जाते थे)
            if (sbn.packageName != packageName) {
                val ex0 = n.extras
                val t0 = ex0?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val x0 = ex0?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                val app0 = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() } catch (_: Exception) { sbn.packageName }
                val wasCall = AppCall.current?.key == sbn.key
                if (AppCall.posted(sbn.key, sbn.packageName, app0, n, t0, x0, sbn.postTime)) {
                    // 7 दिसंबर 2026: WhatsApp/Instagram… की आती कॉल = किनारों पर कॉल वाली झलक (वही कॉल का अपडेट = दोबारा नहीं)
                    if (push && !wasCall) com.dk.assistant.fx.EdgeGlowPulse.notification(this, call = true)
                    if (push) AppCall.current?.let { r -> DKAccessibilityService.instance?.onAppCall(r.who, CallCmd.announce(r.who, r.app, r.video)) }
                    return
                }
                if (AppCall.current?.key == sbn.key || wasCall) return
            }
            val ongoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 || (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
            val summary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0
            if (NotifStore.skip(sbn.packageName, packageName, ongoing, summary)) return
            val ex = n.extras ?: return
            val title = (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: ex.getCharSequence(Notification.EXTRA_TITLE))?.toString() ?: ""
            // chat ऐप: सबसे नया संदेश (MessagingStyle) - नहीं तो big text / text
            val msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
            val last = msgs?.lastOrNull()?.let { (it as? Bundle)?.getCharSequence("text")?.toString() }
            // 1 जनवरी 2027 (मालिक): बैंक / पैसे वाला OTP कभी न बताए - अंक यहीं छिप जाते हैं (न बोले, न Live, न याद) ([com.dk.assistant.agentic.OtpRule.hideBank])
            val text = com.dk.assistant.agentic.OtpRule.hideBank(last ?: (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: "", sbn.packageName.orEmpty())
            val app = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (_: Exception) { sbn.packageName }
            val r = findReply(n)
            if (r != null) replyActions[sbn.key] = r else replyActions.remove(sbn.key)
            // 24 दिसंबर 2026 (मालिक): DK रिमोट लॉक - WhatsApp पर "DK LOCK <कोड>" / "DK UNLOCK <कोड>" = फ़ोन लॉक / अनलॉक.
            // आदेश वाला मैसेज = यहीं रुको (न आवाज़ में पढ़ो, न याद रखो, न ऑटो-रिप्लाई - कोड कहीं न दिखे/बोले)
            if (push) try {
                if (com.dk.assistant.remotelock.RemoteLock.onWhatsApp(this, sbn.key, sbn.packageName, title.trim(), ex, r != null)) {
                    codeKey = sbn.key
                    return
                }
            } catch (e: Exception) { DKLog.d("रिमोट लॉक: ${e.message}") }
            // 18 दिसंबर 2026 (मालिक): DK रक्षक / प्रोटेक्टर - WhatsApp / मैसेंजर / SMS ऐप पर गुप्त कोड ("HELP DK <पिन>") आया =
            // वही काम जो SMS पर (जवाब इसी notification के "जवाब दें" से, लॉक पर भी). कोड वाला मैसेज = यहीं रुको:
            // न याद रखो, न ऑटो-रिप्लाई, न आवाज़ में पढ़ो (पिन कहीं न दिखे / बोले); SMS ऐप का notification हटे (लॉक स्क्रीन पर पिन न दिखे)
            if (push) try {
                if (com.dk.assistant.rakshak.Rakshak.onWhatsApp(this, sbn.key, sbn.packageName, title.trim(), ex, r != null,
                        if (android.os.Build.VERSION.SDK_INT >= 26) n.shortcutId else null, sbn.tag, sbn.key)) {
                    codeKey = sbn.key
                    if (com.dk.assistant.rakshak.ProtectorRules.isSmsApp(sbn.packageName)) try { cancelNotification(sbn.key) } catch (e: Exception) { Quiet.note(e) }
                    return
                }
            } catch (e: Exception) { DKLog.d("रक्षक (WhatsApp): ${e.message}") }
            NotifStore.add(NotifStore.Item(sbn.key, sbn.packageName, app, title.trim(), text.trim(), sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis(), r != null))
            // v3.51: Live चालू है -> नया notification तुरंत DK को बताओ (पहले सिर्फ़ याद रखा जाता था, DK को पता नहीं चलता था)
            val at = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis()
            val isNew = synchronized(seen) {
                val fresh = NotifPush.isNew(sbn.key, title, text, at, System.currentTimeMillis(), seen)
                seen.addLast(NotifPush.Seen(sbn.key, text.trim())); while (seen.size > 60) seen.removeFirst()
                fresh
            }
            // 6 दिसंबर 2026 (मालिक: "Live जुड़ा हो तभी Live बोले, ऑफ़लाइन TTS नहीं; Live कटते ही ऑफ़लाइन TTS पढ़े - ऐप खुला हो या नहीं"):
            // पहले "Live चालू" (DKState.live) देखा जाता था - Live चालू पर कटा / जुड़ रहा हो तो Live भी चुप और ऑफ़लाइन भी चुप.
            // अब असली जुड़ाव ([NotifSpeak.liveUp]): जुड़ा = सिर्फ़ Live; नहीं जुड़ा = फ़ोन की आवाज़.
            // 7 दिसंबर 2026: सच में नया notification = किनारों पर एक झलक (पुराना / अपडेट / अपना / चलने वाला = नहीं)
            // 8 दिसंबर 2026 (मालिक: "notification आया पर चमक नहीं"): झलक अब WhatsApp ऑटो-बात / ऑटो रिप्लाई से पहले और अपनी
            // अलग try में - पहले वे बीच में गड़बड़ करते तो पूरा take() छूटता और चमक कभी नहीं आती
            if (push && isNew) try { com.dk.assistant.fx.EdgeGlowPulse.notification(this) } catch (e: Exception) { Quiet.note(e) }
            // नवंबर 2026: WhatsApp पर "अपने-आप बात" चालू हो तो उसी बातचीत का जवाब (बंद = कुछ नहीं होता)
            // 19 दिसंबर 2026: अपनी अलग try में - WhatsApp वाले मोड में गड़बड़ हो तो नीचे वाला ऑटो रिप्लाई न छूटे
            if (push) try { com.dk.assistant.agent.android.WaAutoChat.onPosted(this, sbn.key, sbn.packageName, title.trim(), ex, r != null) } catch (e: Exception) { Quiet.note(e) }
            // नवंबर 2026 (मालिक): सेटिंग → ऑटो रिप्लाई - जिस मैसेज ऐप का स्विच चालू, उसका जवाब मालिक के ढंग में (बंद = कुछ नहीं)
            if (push) com.dk.assistant.autoreply.AutoReply.onPosted(this, sbn.key, sbn.packageName, title.trim(), ex, r != null)
            if (DKState.live) DKLog.d("🔔 notification: [$app] ${title.take(30)}" + if (r != null) " (reply हो सकता है)" else "")
            val liveUp = NotifSpeak.liveUp()
            if (push && isNew && DKState.live && liveUp) DKAccessibilityService.instance?.gemLive?.pushNotif(app, title.trim(), text.trim())
            val isMsg = n.category == Notification.CATEGORY_MESSAGE || msgs != null || r != null
            // 22 नवंबर 2026 (मालिक): Live बंद हो तब भी नया notification बोलकर (सेटिंग → आवाज़)
            if (push && isNew && !DKState.live) NotifSpeak.onPosted(this, sbn.packageName, app, title.trim(), text.trim(), isMsg)
            else if (push && isNew && !liveUp) NotifSpeak.onPosted(this, sbn.packageName, app, title.trim(), text.trim(), isMsg)
        } catch (e: Exception) { Quiet.note(e) }
    }
}
