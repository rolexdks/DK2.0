package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

/** 9 दिसंबर 2026 (मालिक): 5-7 काम एक साथ - जो पहले हो सकता है वह पहले, गाना / वीडियो आख़िर में */
class MultiTaskOrderTest {

    @Test fun ownerFiveTasksSmartOrder() {
        val raw = "यूट्यूब पर पवन सिंह का गाना चलाओ, इंस्टाग्राम के फॉलोअर्स बताओ, फेसबुक के फॉलोअर्स बताओ, 10 मिनट का अलार्म लगाओ, बैटरी कितनी है बताओ"
        val items = TaskQueue.split(raw)
        assertEquals(listOf("youtube", "instagram", "facebook", "alarm", "battery"), items.map { it.domain })
        assertEquals(listOf("alarm", "battery", "instagram", "facebook", "youtube"), TaskQueue.plan(items, raw).map { it.domain })
    }

    @Test fun followersOfFacebookOrYoutubeAreThatApp() {
        assertEquals("facebook", TaskQueue.domainOf("फेसबुक के फॉलोअर्स बताओ"))
        assertEquals("youtube", TaskQueue.domainOf("यूट्यूब के सब्सक्राइबर बताओ"))
        assertEquals("instagram", TaskQueue.domainOf("इंस्टाग्राम के फॉलोअर्स बताओ"))
        assertEquals("instagram", TaskQueue.domainOf("मेरे फॉलोअर्स बताओ"))
    }

    @Test fun youtubeCountIsScreenTaskButSongIsLast() {
        assertEquals(2, TaskQueue.tier(TaskQueue.Item("यूट्यूब के सब्सक्राइबर बताओ", "youtube")))
        assertEquals(5, TaskQueue.tier(TaskQueue.Item("यूट्यूब पर पवन सिंह का गाना चलाओ", "youtube")))
    }

    @Test fun shopNameIsItsOwnTask() {
        assertEquals(TaskQueue.SHOP, TaskQueue.domainOf("Flipkart पर जूते सर्च करो"))
        assertEquals("app:flipkart", TaskQueue.domainOf("Flipkart खोलो"))
    }
}
