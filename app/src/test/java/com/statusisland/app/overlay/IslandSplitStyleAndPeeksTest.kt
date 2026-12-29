package com.statusisland.app.overlay

import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.model.IslandStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandSplitStyleAndPeeksTest {

    @Test
    fun `collapsed and expanded styles are stored independently`() {
        val settings = IslandSettings(
            islandStyle = IslandStyle.PURE_BORDERLESS,
            expandedIslandStyle = IslandStyle.AURORA_HALO,
        )
        assertEquals(IslandStyle.PURE_BORDERLESS, settings.islandStyle)
        assertEquals(IslandStyle.AURORA_HALO, settings.expandedIslandStyle)
    }

    @Test
    fun `side peek wings keep center clear and indicate horizontal switch direction`() {
        // Single active event -> no wings
        val single = computeCollapsedSidePeeks(activeCount = 1, activeIndex = 0)
        assertFalse(single.showLeft)
        assertFalse(single.showRight)

        // Two active events -> wing points toward the other event
        val twoFirst = computeCollapsedSidePeeks(activeCount = 2, activeIndex = 0)
        assertFalse(twoFirst.showLeft)
        assertTrue(twoFirst.showRight)

        val twoSecond = computeCollapsedSidePeeks(activeCount = 2, activeIndex = 1)
        assertTrue(twoSecond.showLeft)
        assertFalse(twoSecond.showRight)

        // Three or more -> hide side wing at left/right boundaries (no wrap-around loop)
        val manyStart = computeCollapsedSidePeeks(activeCount = 3, activeIndex = 0)
        assertFalse(manyStart.showLeft)
        assertTrue(manyStart.showRight)

        val manyMid = computeCollapsedSidePeeks(activeCount = 3, activeIndex = 1)
        assertTrue(manyMid.showLeft)
        assertTrue(manyMid.showRight)

        val manyEnd = computeCollapsedSidePeeks(activeCount = 3, activeIndex = 2)
        assertTrue(manyEnd.showLeft)
        assertFalse(manyEnd.showRight)
    }
}
