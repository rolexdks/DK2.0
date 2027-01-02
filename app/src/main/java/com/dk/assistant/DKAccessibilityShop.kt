package com.dk.assistant

import android.graphics.Rect
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.view.accessibility.AccessibilityNodeInfo
import com.dk.assistant.agent.core.ShopCards

/**
 * 4 दिसंबर 2026 (मालिक: "दाम स्क्रीन से असली पढ़ो, उसी कार्ड से"): UI tree को parent के साथ पढ़कर [ShopCards] के कार्ड.
 * [idOf] = कार्ड के ADD नोड का readScreen() वाला element id (AI उसी id पर टैप करे); [rect] = ADD की जगह (आख़िरी तरीका: वहाँ टैप).
 */
class ShopScan(val cards: List<ShopCards.Card>, private val ids: Map<Int, Int>, private val rects: Map<Int, Rect>,
               private val els: Map<Int, Rect> = emptyMap()) {
    /** 1 जनवरी 2027: ADD का नोड element से न जुड़ा हो (Instamart) = element की जगह जिस कार्ड के अंदर है (सबसे छोटा कार्ड) */
    fun cardAround(elementId: Int): ShopCards.Card? {
        val r = els[elementId] ?: return null
        return cards.filter { c -> r.centerX() in c.l..c.r && r.centerY() in c.t..c.b }.minByOrNull { (it.r - it.l).toLong() * (it.b - it.t) }
    }
    fun idOf(node: Int): Int? = ids[node]
    fun rectOf(node: Int): Rect? = rects[node]
    /** AI ने जिस element id पर टैप किया, वह किस कार्ड का ADD है */
    fun cardForElement(elementId: Int): ShopCards.Card? = cards.firstOrNull { c -> c.addId != null && ids[c.addId] == elementId }
    companion object { val EMPTY = ShopScan(emptyList(), emptyMap(), emptyMap()) }
}

internal fun DKAccessibilityService.shopScan(): ShopScan = try {
    val nodes = ArrayList<ShopCards.Node>()
    val rects = HashMap<Int, Rect>()
    val refs = HashMap<Int, Rect>()
    fun walk(n: AccessibilityNodeInfo, parent: Int, d: Int) {
        if (nodes.size >= 1500 || d > 40) return
        if (!n.isVisibleToUser) return
        val r = Rect(); n.getBoundsInScreen(r)
        val cs = n.text
        val tx = (cs?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: n.contentDescription?.toString()?.trim()).orEmpty()
        val strike = cs is Spanned && cs.getSpans(0, cs.length, StrikethroughSpan::class.java).isNotEmpty()
        val id = nodes.size
        nodes += ShopCards.Node(id, parent, tx, r.left, r.top, r.right, r.bottom, n.isClickable, strike)
        refs[id] = r
        for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, id, d + 1) }
    }
    allRoots().filter { it.packageName?.toString() != packageName }.forEach { walk(it, -1, 0) }
    val cards = ShopCards.cards(nodes)
    // ADD नोड -> readScreen() का element id (उसी जगह वाला; न मिले = उसके clickable parent की जगह वाला)
    val ids = HashMap<Int, Int>()
    val els = elements
    for (c in cards) {
        val a = c.addId ?: continue
        val r = refs[a] ?: continue
        rects[a] = r
        val e = els.firstOrNull { it.bounds == r } ?: els.firstOrNull { it.bounds.contains(r.centerX(), r.centerY()) && it.bounds.width() <= r.width() * 3 && it.bounds.height() <= r.height() * 3 }
        if (e != null) ids[a] = e.id
    }
    ShopScan(cards, ids, rects, els.associate { it.id to it.bounds })
} catch (e: Exception) { Quiet.note(e); ShopScan.EMPTY }

/**
 * 1 जनवरी 2027 (मालिक: "प्रोडक्ट खुलने के बाद Add to cart वाला बटन ढूँढे"): खुले पेज का कार्ट बटन ([ShopCards.pageAddButton]).
 * null = इस स्क्रीन पर नहीं दिखा
 */
internal fun DKAccessibilityService.pageCartButton(): Rect? = try {
    val (nodes, rects) = pageNodes()
    // 2 जनवरी 2027 (मालिक: "सुझाव वाले दूसरे प्रोडक्ट का ऐड टू कार्ट दबा देता है"): चौड़ाई भी = पतले सुझाव-कार्ड का ADD नहीं
    ShopCards.pageAddButton(nodes, resources.displayMetrics.heightPixels, resources.displayMetrics.widthPixels)?.let { rects[it.id] }
} catch (e: Exception) { Quiet.note(e); null }

/** 2 जनवरी 2027: पेज के मुख्य बटन ([rc] = दबाने से पहले की जगह) पर अब "− 1 +" / "Go to cart" / "Added" है? ([ShopCards.pageAdded]) */
internal fun DKAccessibilityService.pageAddedAt(rc: Rect): Boolean = try {
    ShopCards.pageAdded(pageNodes().first, rc.left, rc.top, rc.right, rc.bottom)
} catch (e: Exception) { Quiet.note(e); false }

/** सामने वाले ऐप का UI tree ([ShopCards.Node] + हर नोड की असली जगह) */
private fun DKAccessibilityService.pageNodes(): Pair<List<ShopCards.Node>, Map<Int, Rect>> {
    val nodes = ArrayList<ShopCards.Node>()
    val rects = HashMap<Int, Rect>()
    fun walk(n: AccessibilityNodeInfo, parent: Int, d: Int) {
        if (nodes.size >= 1500 || d > 40 || !n.isVisibleToUser) return
        val r = Rect(); n.getBoundsInScreen(r)
        val tx = (n.text?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: n.contentDescription?.toString()?.trim()).orEmpty()
        val id = nodes.size
        nodes += ShopCards.Node(id, parent, tx, r.left, r.top, r.right, r.bottom, n.isClickable)
        rects[id] = r
        for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, id, d + 1) }
    }
    allRoots().filter { it.packageName?.toString() != packageName }.forEach { walk(it, -1, 0) }
    return Pair(nodes, rects)
}
