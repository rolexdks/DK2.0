package com.dk.assistant.dkkb

import android.graphics.Bitmap

/**
 * 17 दिसंबर 2026 (मालिक: "KB2 में रॉड का काम शुरू करो, जुड़ी पूरी कड़ी साथ नीचे आए"; पहले: "जहाँ-जहाँ से जुड़ा है,
 * वहाँ से भी लगे कि खिसक रहा है").
 *
 * chassis की [top] परत (टोपियाँ, लीवर, जोड़) में हर अलग धातु का टुकड़ा = एक "कड़ी" (connected component).
 * हर बटन के नीचे की गोल टोपी जिस कड़ी की है, बटन दबाने पर वह पूरी कड़ी नीचे आती है.
 * यहाँ सिर्फ़ एक बार (परत बदलने पर) हिसाब: हर कड़ी का खाना, उसकी अपनी तस्वीर ([Chain.art], बाकी पारदर्शी) और
 * उसका साँचा ([Chain.mask], पुरानी जगह भरने के लिए). चलते समय कोई नई allocation नहीं.
 */
internal class DkRodLinks(top: Bitmap, rods: Bitmap? = null, base: Bitmap? = null) {
    /**
     * 17 दिसंबर 2026 (मालिक: "जो रॉड लगा हुआ है, वो नीचे नहीं आता... पूरा रॉड आना चाहिए नीचे, जितना भी दब रहा है उतना"):
     * Space-छड़ वाले हिस्से ([rods] परत, y >= [SHAFT_Y0]) में कड़ियों के नीचे लटकी खड़ी डंडी / स्प्रिंग / रोलर - आड़ी छड़
     * ([BAR_Y0]..[BAR_Y1]) को छोड़कर हर अलग टुकड़ा. जिस कड़ी के नीचे लगा है, उसी के साथ पूरा नीचे.
     */
    class Piece(
        val l: Int, val t: Int, val r: Int, val b: Int,
        /** टुकड़े के अपने पिक्सेल (बाकी पारदर्शी) */
        val art: Bitmap,
        /** पुरानी जगह: सादी प्लेट + आड़ी छड़ (टुकड़े के आकार में, बाकी पारदर्शी) */
        val hole: Bitmap,
        /** किस कड़ी के नीचे लगा ([chains] index) */
        val chain: Int,
    )

    class Chain(
        /** chassis px में खाना (2px फैलाया, ताकि नरम किनारे भी साथ चलें) */
        val l: Int, val t: Int, val r: Int, val b: Int,
        /** असली ऊपर-परत के पिक्सेल, सिर्फ़ इसी कड़ी के (बाकी पारदर्शी) */
        val art: Bitmap,
        /** यही आकार, पूरा अपारदर्शी - पुरानी जगह पर प्लेट / typebar वापस दिखाने का साँचा */
        val mask: Bitmap,
        /** नीचे Space की छड़ (shaft) से जुड़ी कड़ी */
        val anchored: Boolean,
        /** पुरानी जगह पर डालने वाली प्लेट की हल्की परछाईं (ARGB) */
        val tint: Int = 0,
        /** 17 दिसंबर 2026: Space की दो लंबी रॉड में से एक ([SPACE_ROD_X]) - सिर्फ़ Space से नीचे */
        val spaceRod: Boolean = false,
        /**
         * 30 दिसंबर 2026: Space-रॉड के ऊपर बैठी अक्षरों की टोपियाँ (आराम वाली जगह, बाकी पारदर्शी) - रॉड नीचे खिसके तो
         * टोपियाँ फिर उसके आगे, ताकि रॉड उनके पीछे से सरकती दिखे (वीडियो जैसी), किनारा कटा न दिखे.
         */
        val cover: Bitmap? = null,
    ) {
        /** खड़ी जाली: हर [MESH_STEP] px पर एक पंक्ति - हर पंक्ति अपनी दूरी नीचे (खिंचाव = जोड़ पर खिसकना) */
        val rows = maxOf(1, (b - t + MESH_STEP - 1) / MESH_STEP)
        val off = FloatArray(rows + 1)
        val verts = FloatArray((rows + 1) * 4)
        fun rowY(i: Int) = minOf(t + i * MESH_STEP, b)
    }

    val w = top.width
    val h = top.height
    /** हर पिक्सेल किस कड़ी का (0 = कोई नहीं, n = chains[n-1]) */
    private val owner = ByteArray(w * h)
    val chains: List<Chain>
    val pieces: List<Piece>

    /**
     * 17 दिसंबर 2026 (मालिक: "कोई बटन दबाते हैं तो रॉड आधा पर से ही कट जाता है... कोई भी बटन दबाने पे रॉड कटना नहीं
     * चाहिए"): दो कड़ियाँ जहाँ ऊपर-नीचे मिलती हैं (ऊपर की रॉड का सिरा नीचे वाली टोपी के पीछे) - [upper] कड़ी ठीक ऊपर,
     * [lower] ठीक नीचे, chassis px में [l]..[r] x, [y0]..[y1] सीमा. एक के दबने पर यहीं दरार दिखती थी.
     */
    class Joint(val upper: Int, val lower: Int, val l: Int, val r: Int, val y0: Int, val y1: Int)
    val joints: List<Joint>

    /** [splitByCaps] में बनी Space-रॉड के रॉड-नंबर */
    private val spaceIds = HashSet<Int>()

    init {
        val px = IntArray(w * h)
        top.getPixels(px, 0, w, 0, 0, w, h)
        val lab = IntArray(w * h)
        val queue = IntArray(w * h)
        val out = ArrayList<Chain>()
        var next = 0
        // धातु का हर जुड़ा टुकड़ा (पुराना हिसाब) - कौन सा टुकड़ा नीचे की छड़ तक जाता है, यह इसी से
        val compAnchored = ArrayList<Boolean>().apply { add(false) }
        val compBig = ArrayList<Boolean>().apply { add(false) }
        for (start in px.indices) {
            if (lab[start] != 0 || (px[start] ushr 24) <= ALPHA_MIN) continue
            next++
            var head = 0; var tail = 0
            queue[tail++] = start; lab[start] = next
            var l = w; var t = h; var r = 0; var b = 0
            while (head < tail) {
                val p = queue[head++]
                val x = p % w; val y = p / w
                l = minOf(l, x); r = maxOf(r, x)
                t = minOf(t, y); b = maxOf(b, y)
                if (x > 0) tail = visit(px, lab, queue, tail, p - 1, next)
                if (x < w - 1) tail = visit(px, lab, queue, tail, p + 1, next)
                if (y > 0) tail = visit(px, lab, queue, tail, p - w, next)
                if (y < h - 1) tail = visit(px, lab, queue, tail, p + w, next)
            }
            compBig += tail >= MIN_PIXELS
            compAnchored += isAnchored(l, r, b)
        }
        // 17 दिसंबर 2026 (मालिक: "E दबाता हूँ तो चार रोड एक साथ नीचे आता है, जबकि E एक ही रोड से जुड़ा है... सबका सेपरेट रोड"):
        // जड़ - फ़ोटो में पड़ोसी लीवर आड़े जोड़ / रोलर पर छूते हैं, इसलिए एक "जुड़ा टुकड़ा" में 3-5 बटनों की टोपियाँ थीं
        // (E + S + D + X..., Y + H + N, I + K + ...). अब हर गोल टोपी अपनी अलग रॉड: टुकड़े को टोपियों के बीच बाँटो
        // (हर पिक्सेल = धातु के अंदर-अंदर सबसे पास वाली टोपी का).
        spaceIds.clear()
        val part = splitByCaps(px, lab, next, compBig)
        val parts = part.maxOrNull() ?: 0
        val pl = IntArray(parts + 1) { w }; val pt = IntArray(parts + 1) { h }
        val pr = IntArray(parts + 1); val pb = IntArray(parts + 1); val pn = IntArray(parts + 1)
        val pc = IntArray(parts + 1)
        for (i in part.indices) {
            val id = part[i]; if (id == 0) continue
            val x = i % w; val y = i / w
            pl[id] = minOf(pl[id], x); pr[id] = maxOf(pr[id], x)
            pt[id] = minOf(pt[id], y); pb[id] = maxOf(pb[id], y)
            pn[id]++; pc[id] = lab[i]
        }
        for (id in 1..parts) {
            if (pn[id] < PART_MIN || out.size >= MAX_CHAINS) continue
            val c = build(px, part, id, out.size + 1, pl[id], pt[id], pr[id], pb[id], compAnchored[pc[id]], id in spaceIds)
            out += if (id in spaceIds) solidSpaceRod(c, px, part, id) else c
        }
        chains = out
        joints = findJoints(out.size)
        pieces = if (rods != null && base != null) buildPieces(rods, base, px) else emptyList()
    }

    private fun findJoints(n: Int): List<Joint> {
        val box = HashMap<Int, IntArray>()
        for (y in 0 until h - 1) for (x in 0 until w) {
            val a = owner[y * w + x].toInt(); val b = owner[(y + 1) * w + x].toInt()
            if (a <= 0 || b <= 0 || a == b) continue
            val k = (a - 1) * n + (b - 1)
            val bx = box.getOrPut(k) { intArrayOf(x, x, y, y, 0) }
            bx[0] = minOf(bx[0], x); bx[1] = maxOf(bx[1], x)
            bx[2] = minOf(bx[2], y); bx[3] = maxOf(bx[3], y); bx[4]++
        }
        return box.entries.filter { it.value[4] >= JOINT_MIN }.sortedBy { it.key }
            .map { (k, v) -> Joint(k / n, k % n, v[0], v[1] + 1, v[2], v[3] + 1) }
    }

    /** chassis px ([x], [y]) किस कड़ी का (index, -1 = किसी का नहीं) - test */
    internal fun ownerAt(x: Int, y: Int): Int = if (x in 0 until w && y in 0 until h) owner[y * w + x] - 1 else -1

    private fun buildPieces(rods: Bitmap, base: Bitmap, topPx: IntArray): List<Piece> {
        val rw = rods.width; val rh = rods.height
        val px = IntArray(rw * rh); rods.getPixels(px, 0, rw, 0, 0, rw, rh)
        val bp = IntArray(rw * rh); base.getPixels(bp, 0, rw, 0, 0, rw, rh)
        fun solid(i: Int): Boolean { val y = i / rw; return y >= SHAFT_Y0 && (y < BAR_Y0 || y > BAR_Y1) && (px[i] ushr 24) > ALPHA_MIN }
        val lab = IntArray(rw * rh); val q = IntArray(rw * rh)
        class Raw(val id: Int, val l: Int, val t: Int, val r: Int, val b: Int, var chain: Int = -1)
        val raws = ArrayList<Raw>()
        var next = 0
        for (start in SHAFT_Y0 * rw until rw * rh) {
            if (lab[start] != 0 || !solid(start)) continue
            next++
            var head = 0; var tail = 0
            q[tail++] = start; lab[start] = next
            var l = rw; var t = rh; var r = 0; var b = 0
            while (head < tail) {
                val p = q[head++]; val x = p % rw; val y = p / rw
                l = minOf(l, x); r = maxOf(r, x)
                t = minOf(t, y); b = maxOf(b, y)
                for (n in intArrayOf(if (x > 0) p - 1 else -1, if (x < rw - 1) p + 1 else -1, if (y > 0) p - rw else -1, if (y < rh - 1) p + rw else -1)) {
                    if (n < 0 || lab[n] != 0 || !solid(n)) continue
                    lab[n] = next; q[tail++] = n
                }
            }
            if (tail >= PIECE_MIN) raws += Raw(next, l, t, r, b)
        }
        // छड़ के ऊपर वाले टुकड़े: ऊपर से जिस कड़ी का निचला सिरा इन पर टिका है (x में सबसे ज़्यादा मेल)
        for (p in raws) if (p.t <= JOIN_Y + 12) p.chain = bestChainAbove(p.l, p.r)
        // छड़ के नीचे वाले टुकड़े: ऊपर वाले उसी x के टुकड़े की कड़ी
        for (p in raws) if (p.chain < 0) {
            p.chain = raws.filter { it.chain >= 0 && it.b < BAR_Y0 }
                .maxByOrNull { minOf(it.r, p.r) - maxOf(it.l, p.l) }
                ?.takeIf { minOf(it.r, p.r) - maxOf(it.l, p.l) > 0 }?.chain ?: -1
        }
        val out = ArrayList<Piece>()
        for (p in raws) {
            if (p.chain < 0) continue
            val l = maxOf(0, p.l - GROW); val t = maxOf(0, p.t - GROW)
            val r = minOf(rw - 1, p.r + GROW) + 1; val b = minOf(rh - 1, p.b + GROW) + 1
            val cw = r - l; val chh = b - t
            val art = IntArray(cw * chh); val hole = IntArray(cw * chh)
            for (y in t until b) for (x in l until r) {
                var near = false
                for (dy in -GROW..GROW) { val yy = y + dy; if (yy < 0 || yy >= rh) continue
                    for (dx in -GROW..GROW) { val xx = x + dx; if (xx in 0 until rw && lab[yy * rw + xx] == p.id) { near = true; break } }
                    if (near) break }
                if (!near) continue
                val i = (y - t) * cw + (x - l); val src = y * rw + x
                // नरम किनारा / परछाईं भी साथ - पर आड़ी छड़ की अपनी परछाईं (उसके ठीक ऊपर-नीचे) अपनी जगह
                val mine = lab[src] == p.id || ((px[src] ushr 24) in 1..ALPHA_MIN && (y < BAR_Y0 - BAR_SHADE || y > BAR_Y1 + BAR_SHADE))
                if (mine) art[i] = px[src]
                // पुरानी जगह: प्लेट, उस पर आड़ी छड़ (टुकड़ा नहीं)
                // ऊपर की परत की हल्की परछाईं भी (आराम में वह भी यहीं पड़ती है) - सफ़ेद धब्बा नहीं
                val shade = topPx[src].let { if ((it ushr 24) <= ALPHA_MIN) it else 0 }
                hole[i] = over(shade, if (mine) bp[src] else over(px[src], bp[src]))
            }
            out += Piece(l, t, r, b, Bitmap.createBitmap(art, cw, chh, Bitmap.Config.ARGB_8888),
                Bitmap.createBitmap(hole, cw, chh, Bitmap.Config.ARGB_8888), p.chain)
        }
        return out
    }

    /** [l]..[r] के ठीक ऊपर (y [JOIN_Y] के पास) किस छड़-वाली कड़ी का सिरा सबसे ज़्यादा */
    private fun bestChainAbove(l: Int, r: Int): Int {
        val counts = IntArray(chains.size)
        for (y in maxOf(0, JOIN_Y - 14)..minOf(h - 1, JOIN_Y + 6)) for (x in maxOf(0, l)..minOf(w - 1, r)) {
            val o = owner[y * w + x].toInt()
            if (o > 0) counts[o - 1]++
        }
        val best = counts.indices.maxByOrNull { counts[it] } ?: return -1
        return if (counts[best] >= 8) best else -1
    }

    private fun isAnchored(l0: Int, r0: Int, b0: Int): Boolean {
        val sx = DKTypewriterKeyboardView.SPRING_X[0]
        return b0 >= JOIN_Y - 8 && r0 > sx[0] && l0 < sx[1]
    }

    /**
     * गोल टोपियाँ = धातु के मोटे हिस्से (किनारे से [CAP_DEPTH] px अंदर; पतली डंडी / लीवर इतने मोटे नहीं).
     * हर बड़े जुड़े टुकड़े ([big]) को उसकी टोपियों में बाँटो: सब टोपियों से एक साथ धातु के अंदर-अंदर फैलो (BFS),
     * जो पिक्सेल जिस टोपी तक पहले पहुँचे वह उसकी रॉड. एक (या शून्य) टोपी वाला टुकड़ा पूरा एक रॉड.
     * लौटाता है: हर पिक्सेल का रॉड-नंबर (0 = कुछ नहीं).
     */
    private fun splitByCaps(px: IntArray, lab: IntArray, comps: Int, big: List<Boolean>): IntArray {
        val n = w * h
        // धातु के किनारे से दूरी (taxicab, दो pass)
        val d = IntArray(n)
        val inf = w + h
        for (i in 0 until n) d[i] = if (lab[i] != 0 && big[lab[i]]) inf else 0
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; if (d[i] == 0) continue
            val up = if (y > 0) d[i - w] else 0; val lf = if (x > 0) d[i - 1] else 0
            d[i] = minOf(d[i], up + 1, lf + 1)
        }
        for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
            val i = y * w + x; if (d[i] == 0) continue
            val dn = if (y < h - 1) d[i + w] else 0; val rt = if (x < w - 1) d[i + 1] else 0
            d[i] = minOf(d[i], dn + 1, rt + 1)
        }
        // टोपियों के बीच (मोटे हिस्सों का केंद्र), पास-पास वाले एक
        val seen = BooleanArray(n); val q = IntArray(n)
        val seedX = ArrayList<Int>(); val seedY = ArrayList<Int>()
        for (start in 0 until n) {
            if (seen[start] || d[start] < CAP_DEPTH) continue
            var head = 0; var tail = 0; q[tail++] = start; seen[start] = true
            var sxs = 0L; var sys = 0L
            while (head < tail) {
                val p = q[head++]; val x = p % w; val y = p / w
                sxs += x; sys += y
                for (nb in intArrayOf(if (x > 0) p - 1 else -1, if (x < w - 1) p + 1 else -1, if (y > 0) p - w else -1, if (y < h - 1) p + w else -1)) {
                    if (nb < 0 || seen[nb] || d[nb] < CAP_DEPTH) continue
                    seen[nb] = true; q[tail++] = nb
                }
            }
            val cx = (sxs / tail).toInt(); val cy = (sys / tail).toInt()
            if (lab[cy * w + cx] == 0) continue
            if (seedX.indices.any { kotlin.math.abs(seedX[it] - cx) < CAP_MERGE && kotlin.math.abs(seedY[it] - cy) < CAP_MERGE }) continue
            seedX += cx; seedY += cy
        }
        val perComp = IntArray(comps + 1)
        for (k in seedX.indices) perComp[lab[seedY[k] * w + seedX[k]]]++
        val part = IntArray(n)
        var id = 0
        // कई टोपियों वाले टुकड़े: सब टोपियों से साथ-साथ फैलो.
        // 17 दिसंबर 2026 (मालिक: "कोई-कोई बटन दबाते हैं तो रॉड आधा पर से ही कट जाता है"): जड़ - पहले सीधी BFS थी, यानी दो
        // टोपियों के बीच की डंडी ठीक आधे पर बँटती थी - वह आधा दो बटनों के बीच की खुली जगह में पड़ता था, दबाने पर वहीं डंडी
        // कटी दिखती थी. अब नीचे जाना सस्ता, ऊपर जाना [UP_COST] गुना महँगा: हर डंडी ऊपर वाली टोपी से नीचे वाली टोपी तक
        // उसी की, जोड़ नीचे वाली टोपी के किनारे पर - जो हमेशा उसी के बटन के नीचे छिपा रहता है.
        val dist = IntArray(n) { Int.MAX_VALUE }
        val nb = UP_COST + 1
        val bq = Array(nb) { IntArray(256) }; val bn = IntArray(nb)
        fun push(p: Int, dd: Int) {
            val k = dd % nb
            if (bn[k] == bq[k].size) bq[k] = bq[k].copyOf(bq[k].size * 2)
            bq[k][bn[k]++] = p
        }
        var pending = 0
        for (k in seedX.indices) {
            val p = seedY[k] * w + seedX[k]
            if (perComp[lab[p]] < 2) continue
            id++; part[p] = id; dist[p] = 0; push(p, 0); pending++
        }
        var cur = 0
        while (pending > 0) {
            val k = cur % nb
            val cnt = bn[k]; val items = bq[k]
            bq[k] = IntArray(maxOf(256, cnt)); bn[k] = 0
            for (j in 0 until cnt) {
                val p = items[j]; pending--
                if (dist[p] != cur) continue
                val x = p % w; val y = p / w
                for (dir in 0..3) {
                    val q2 = when (dir) { 0 -> if (x > 0) p - 1 else -1; 1 -> if (x < w - 1) p + 1 else -1
                        2 -> if (y > 0) p - w else -1; else -> if (y < h - 1) p + w else -1 }
                    if (q2 < 0 || lab[q2] != lab[p]) continue
                    val nd = cur + if (dir == 2) UP_COST else 1
                    if (nd >= dist[q2]) continue
                    dist[q2] = nd; part[q2] = part[p]; push(q2, nd); pending++
                }
            }
            cur++
        }
        // बाकी (एक / शून्य टोपी) = पूरा टुकड़ा एक रॉड
        val whole = IntArray(comps + 1)
        for (i in 0 until n) {
            val c = lab[i]
            if (c == 0 || part[i] != 0 || !big[c]) continue
            if (whole[c] == 0) { id++; whole[c] = id }
            part[i] = whole[c]
        }
        // 17 दिसंबर 2026 (मालिक: "स्पेस वाले को दो रॉड से कनेक्ट करके रखो, स्पेस दबाए तो दो ही रॉड ऊपर का नीचे आए"):
        // typebar से नीचे की आड़ी छड़ तक जाती दो लंबी सीधी डंडियाँ ([SPACE_ROD_X]) अपनी अलग रॉड - टोपियों ([CAP_R] के
        // अंदर) को छोड़कर. ये किसी अक्षर की नहीं, सिर्फ़ Space की.
        for ((ri, rx) in SPACE_ROD_X.withIndex()) {
            id++
            var any = false
            val half = SPACE_ROD_HALFS.getOrElse(ri) { SPACE_ROD_HALF }
            for (y in SPACE_ROD_Y0 until h) for (x in maxOf(0, rx - half)..minOf(w - 1, rx + half)) {
                val i = y * w + x
                if (part[i] == 0) continue
                if (seedX.indices.any { val dx = seedX[it] - x; val dy = seedY[it] - y; dx * dx + dy * dy < CAP_R * CAP_R }) continue
                part[i] = id; any = true
            }
            if (any) spaceIds += id
        }
        return part
    }

    /**
     * 30 दिसंबर 2026 (मालिक: "Space की rod 3 और 11 वाली video जैसी"): फ़ोटो में इस डंडी पर अक्षरों की टोपियाँ बैठी हैं, इसलिए
     * रॉड के टुकड़े टोपियों पर कटे थे - दबाने पर टोपी के पास सफ़ेद खाली जगह / कटा किनारा. अब रॉड टोपियों के पीछे से भी
     * पूरी (ऊपर वाले पिक्सेल की बनावट आगे बढ़ाकर), टोपियों का कोई पिक्सेल रॉड में नहीं, और टोपियाँ [Chain.cover] में.
     */
    private fun solidSpaceRod(c: Chain, px: IntArray, part: IntArray, id: Int): Chain {
        val ri = SPACE_ROD_X.indices.firstOrNull { SPACE_ROD_X[it] in c.l..c.r } ?: return c
        val half = SPACE_ROD_HALFS.getOrElse(ri) { SPACE_ROD_HALF }
        val x0 = SPACE_ROD_X[ri] - half; val x1 = SPACE_ROD_X[ri] + half
        val cw = c.r - c.l; val chh = c.b - c.t
        val art = IntArray(cw * chh); c.art.getPixels(art, 0, cw, 0, 0, cw, chh)
        val mask = IntArray(cw * chh); c.mask.getPixels(mask, 0, cw, 0, 0, cw, chh)
        val cover = IntArray(cw * chh)
        var covered = false
        for (y in c.t until c.b) for (x in c.l until c.r) {
            val g = y * w + x; val i = (y - c.t) * cw + (x - c.l)
            val other = part[g] != 0 && part[g] != id
            if (other && (px[g] ushr 24) > 0) { cover[i] = px[g]; covered = true }
            if (other) { art[i] = 0; mask[i] = 0 }
        }
        for (x in maxOf(x0, c.l) until minOf(x1 + 1, c.r)) {
            var y0 = -1; var y1 = -1
            for (y in c.t until c.b) {
                if (part[y * w + x] != id) continue
                if (y0 < 0) y0 = y
                y1 = y
            }
            if (y0 < 0) continue
            var last = 0
            for (y in y0..y1) {
                val g = y * w + x; val i = (y - c.t) * cw + (x - c.l)
                if (part[g] == id) last = px[g]
                else if (last != 0) { art[i] = last; mask[i] = MASK_ON }
            }
        }
        return Chain(c.l, c.t, c.r, c.b, Bitmap.createBitmap(art, cw, chh, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(mask, cw, chh, Bitmap.Config.ARGB_8888), c.anchored, c.tint, true,
            if (covered) Bitmap.createBitmap(cover, cw, chh, Bitmap.Config.ARGB_8888) else null)
    }

    private fun over(fg: Int, bg: Int): Int {
        val a = fg ushr 24
        if (a == 0) return bg
        fun ch(sh: Int) = (((fg shr sh) and 0xFF) * a + ((bg shr sh) and 0xFF) * (255 - a)) / 255
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun visit(px: IntArray, lab: IntArray, q: IntArray, tail: Int, p: Int, id: Int): Int {
        if (lab[p] != 0 || (px[p] ushr 24) <= ALPHA_MIN) return tail
        lab[p] = id
        q[tail] = p
        return tail + 1
    }

    private fun build(px: IntArray, lab: IntArray, id: Int, index: Int, l0: Int, t0: Int, r0: Int, b0: Int, anchored: Boolean, spaceRod: Boolean = false): Chain {
        val l = maxOf(0, l0 - GROW); val t = maxOf(0, t0 - GROW)
        val r = minOf(w - 1, r0 + GROW) + 1; val b = minOf(h - 1, b0 + GROW) + 1
        val cw = r - l; val chh = b - t
        // साँचा = कड़ी, [GROW] px फैलाई (पहले आड़ा, फिर खड़ा - तेज़)
        val mine = BooleanArray(cw * chh)
        for (y in t until b) for (x in l until r) if (lab[y * w + x] == id) mine[(y - t) * cw + (x - l)] = true
        val wideRow = BooleanArray(cw * chh)
        for (y in 0 until chh) for (x in 0 until cw) {
            var on = false
            for (dx in -GROW..GROW) { val xx = x + dx; if (xx in 0 until cw && mine[y * cw + xx]) { on = true; break } }
            wideRow[y * cw + x] = on
        }
        val art = IntArray(cw * chh)
        val mask = IntArray(cw * chh)
        var sa = 0L; var sr = 0L; var sg = 0L; var sb = 0L; var n = 0L
        for (y in 0 until chh) for (x in 0 until cw) {
            val i = y * cw + x
            val p = px[(y + t) * w + (x + l)]
            var on = false
            for (dy in -GROW..GROW) { val yy = y + dy; if (yy in 0 until chh && wideRow[yy * cw + x]) { on = true; break } }
            if (!on) {
                // कड़ी के बाहर की हल्की परछाईं (पूरी प्लेट पर) - पुरानी जगह यही भरेंगे, ताकि सफ़ेद धब्बा न दिखे
                val a = p ushr 24
                if (lab[(y + t) * w + (x + l)] == 0 && a in 1..ALPHA_MIN) {
                    sa += a; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF; n++
                }
                continue
            }
            art[i] = p
            mask[i] = MASK_ON
            if (mine[i]) owner[(y + t) * w + (x + l)] = index.toByte()
        }
        val tint = if (n == 0L) 0 else
            ((sa / n).toInt() shl 24) or ((sr / n).toInt() shl 16) or ((sg / n).toInt() shl 8) or (sb / n).toInt()
        return Chain(l, t, r, b, Bitmap.createBitmap(art, cw, chh, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(mask, cw, chh, Bitmap.Config.ARGB_8888), anchored || spaceRod, tint, spaceRod)
    }

    /**
     * chassis px के खाने ([cx]±[hw], [cy]±[hh]) में बटन की टोपी किन कड़ियों की है (index, 0..).
     * चौड़े बटन (Shift / ⌫ / Enter / 123) के नीचे एक से ज़्यादा टोपियाँ = सब कड़ियाँ.
     */
    fun chainsUnder(cx: Float, cy: Float, hw: Float, hh: Float): IntArray {
        val counts = IntArray(chains.size)
        val x0 = maxOf(0, (cx - hw).toInt()); val x1 = minOf(w - 1, (cx + hw).toInt())
        val y0 = maxOf(0, (cy - hh).toInt()); val y1 = minOf(h - 1, (cy + hh).toInt())
        for (y in y0..y1) for (x in x0..x1) {
            val o = owner[y * w + x].toInt()
            if (o > 0) counts[o - 1]++
        }
        val best = counts.maxOrNull() ?: 0
        if (best < MIN_UNDER) return IntArray(0)
        return counts.indices.filter { counts[it] >= MIN_UNDER && counts[it] * 2 >= best }.toIntArray()
    }

    /**
     * 17 दिसंबर 2026 (मालिक: "KB2 के बाकी कीबोर्ड बटन पर भी कड़ी का यही असर जोड़ो"): जिस बटन के ठीक नीचे टोपी नहीं
     * ('.', फ़ोन पैड का 0, हिंदी की 11 बटन वाली पंक्ति) - खाना धीरे-धीरे बड़ा करो, सबसे पास / सबसे ज़्यादा दिखती कड़ी उसकी.
     */
    fun nearestChain(cx: Float, cy: Float): Int {
        for (r in NEAR_STEPS) {
            val c = chainsUnder(cx, cy, r, r)
            if (c.isEmpty()) continue
            if (c.size == 1) return c[0]
            // कई मिलीं = सबसे ज़्यादा पिक्सेल वाली
            val counts = IntArray(chains.size)
            val x0 = maxOf(0, (cx - r).toInt()); val x1 = minOf(w - 1, (cx + r).toInt())
            val y0 = maxOf(0, (cy - r).toInt()); val y1 = minOf(h - 1, (cy + r).toInt())
            for (y in y0..y1) for (x in x0..x1) {
                val o = owner[y * w + x].toInt()
                if (o > 0) counts[o - 1]++
            }
            return c.maxByOrNull { counts[it] } ?: c[0]
        }
        return -1
    }

    fun recycle() { chains.forEach { it.art.recycle(); it.mask.recycle(); it.cover?.recycle() }; pieces.forEach { it.art.recycle(); it.hole.recycle() } }

    companion object {
        const val ALPHA_MIN = 60
        /** इससे छोटे टुकड़े (खांचे के किनारे, धूल) कड़ी नहीं */
        const val MIN_PIXELS = 1000
        const val MAX_CHAINS = 100
        const val GROW = 4
        /** इतने कम (खड़े) छूते पिक्सेल = जोड़ नहीं, बस किनारा छू गया */
        const val JOINT_MIN = 4
        const val MASK_ON = 0xFF000000.toInt()
        /** बटन के नीचे इतने पिक्सेल टोपी के हों तभी वह कड़ी उसकी */
        const val MIN_UNDER = 300
        const val MESH_STEP = 8
        /** [nearestChain] के खाने (chassis px) - छोटे से बड़े */
        val NEAR_STEPS = floatArrayOf(45f, 70f, 100f, 140f)
        /** ऊपर की कड़ियाँ यहाँ नीचे की छड़ वाली परत (rods) से मिलती हैं */
        const val JOIN_Y = 503
        /** Space-छड़ वाला हिस्सा यहाँ से नीचे ([rods] परत) */
        const val SHAFT_Y0 = 495
        /** आड़ी छड़ की पंक्तियाँ (अपनी जगह; टुकड़े इसके ऊपर / नीचे) */
        const val BAR_Y0 = 561
        const val BAR_Y1 = 593
        /** इससे छोटे टुकड़े (नट, धूल) नहीं */
        const val PIECE_MIN = 150
        /** गोल टोपी = धातु के किनारे से इतने px अंदर तक मोटी (डंडी / लीवर इससे पतले) */
        const val CAP_DEPTH = 16
        /** इतने पास के दो मोटे हिस्से = एक ही टोपी */
        const val CAP_MERGE = 24
        /** बँटने के बाद इससे छोटा रॉड-टुकड़ा अलग कड़ी नहीं */
        const val PART_MIN = 150
        /** [splitByCaps]: ऊपर की ओर फैलना इतना महँगा (डंडी ऊपर वाली टोपी की) */
        const val UP_COST = 4
        /** Space की दो लंबी डंडियाँ (chassis x) - ऊपर typebar 6 और 13, नीचे आड़ी छड़ से आर-पार */
        /**
         * 30 दिसंबर 2026 (मालिक: "Space की rod 3 और 11 वाली video जैसी"): पहले 532 / 831 (typebar 6 / 13). अब फ़ोटो की
         * वह सीधी डंडी जो typebar 3 (x 398) और 11 (x 743) से नीचे hinge bracket (स्प्रिंग वाले, x ~395 / ~745) तक जाती है -
         * वीडियो की तरह. चौड़ाई फ़ोटो से नापी: 387..407 और 727..750.
         */
        val SPACE_ROD_X = intArrayOf(397, 738)
        val SPACE_ROD_HALFS = intArrayOf(11, 13)
        const val SPACE_ROD_HALF = 9
        const val SPACE_ROD_Y0 = 250
        /** टोपी का घेरा (chassis px) - Space की डंडी इसके अंदर नहीं */
        const val CAP_R = 27
        /** आड़ी छड़ की परछाईं इतने px तक */
        const val BAR_SHADE = 16
    }
}
