package com.dk.assistant.agentic

/**
 * 2 जनवरी 2027 (मालिक: "बोलता है स्क्रीन की तरफ़ से कन्फर्मेशन नहीं मिला - दोबारा जाँच नहीं करता; खुद जाँचे कि कार्ट में जुड़ा या नहीं").
 * सूची / पेज पर पुष्टि न दिखे = कार्ट (View cart) खोलकर सामान का नाम देखो, फिर वापस. pure - JVM test.
 */
object CartPage {
    private val BTN = Regex("(?i)^(view cart|go to cart|my cart|cart|view basket|basket|view bag|bag|कार्ट|कार्ट देखें|कार्ट देखो|टोकरी)\\b")

    /** यह बटन कार्ट खोलता है? ("View cart", "Cart", "2 items View cart" भी) */
    fun isCartButton(label: String): Boolean {
        val l = label.trim().lowercase()
        if (l.isBlank() || l.length > 40) return false
        if (l.contains("add to cart") || l.contains("add to bag")) return false
        return BTN.containsMatchIn(l) || l.contains("view cart") || l.contains("go to cart")
    }

    /** कार्ट वाली स्क्रीन पर मालिक की चीज़ है? (नाम के आधे से ज़्यादा शब्द, कम से कम एक) */
    fun hasItem(screen: String, want: String): Boolean {
        val s = screen.lowercase()
        val words = want.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }.distinct()
        if (words.isEmpty()) return false
        val hit = words.count { s.contains(it) }
        return hit >= 1 && hit * 2 >= words.size
    }
}
