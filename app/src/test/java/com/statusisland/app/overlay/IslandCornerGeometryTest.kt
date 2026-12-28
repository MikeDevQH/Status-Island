package com.statusisland.app.overlay

import com.statusisland.app.core.model.IslandSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class IslandCornerGeometryTest {

    @Test
    fun `unified corner mode applies same radius to all four corners capped by half height`() {
        val s = IslandSettings(
            collapsedHeightDp = 36f,
            cornerRadiusDp = 25f,
            perCornerRadiusEnabled = false,
        )
        val corners = s.effectiveCollapsedCornersDp()
        assertEquals(18f, corners.topStart, 0.01f)
        assertEquals(18f, corners.topEnd, 0.01f)
        assertEquals(18f, corners.bottomStart, 0.01f)
        assertEquals(18f, corners.bottomEnd, 0.01f)
    }

    @Test
    fun `per-corner mode keeps top corners square and bottom rounded for teardrop notch`() {
        val s = IslandSettings(
            collapsedHeightDp = 36f,
            perCornerRadiusEnabled = true,
            topStartCornerDp = 0f,
            topEndCornerDp = 0f,
            bottomStartCornerDp = 18f,
            bottomEndCornerDp = 18f,
        )
        val collapsed = s.effectiveCollapsedCornersDp()
        assertEquals(0f, collapsed.topStart, 0.01f)
        assertEquals(0f, collapsed.topEnd, 0.01f)
        assertEquals(18f, collapsed.bottomStart, 0.01f)
        assertEquals(18f, collapsed.bottomEnd, 0.01f)

        val expanded = s.effectiveExpandedCornersDp()
        assertEquals(0f, expanded.topStart, 0.01f)
        assertEquals(0f, expanded.topEnd, 0.01f)
        assertEquals(28f, expanded.bottomStart, 0.01f)
        assertEquals(28f, expanded.bottomEnd, 0.01f)
    }

    @Test
    fun `docked top-edge mode keeps collapsed top corners square but rounds all expanded corners`() {
        val s = IslandSettings(
            collapsedHeightDp = 36f,
            dockToTopEdge = true,
            perCornerRadiusEnabled = true,
            topStartCornerDp = 0f,
            topEndCornerDp = 0f,
            bottomStartCornerDp = 18f,
            bottomEndCornerDp = 18f,
        )
        val collapsed = s.effectiveCollapsedCornersDp()
        assertEquals(0f, collapsed.topStart, 0.01f)
        assertEquals(0f, collapsed.topEnd, 0.01f)
        assertEquals(18f, collapsed.bottomStart, 0.01f)
        assertEquals(18f, collapsed.bottomEnd, 0.01f)

        val expanded = s.effectiveExpandedCornersDp()
        assertEquals(28f, expanded.topStart, 0.01f)
        assertEquals(28f, expanded.topEnd, 0.01f)
        assertEquals(28f, expanded.bottomStart, 0.01f)
        assertEquals(28f, expanded.bottomEnd, 0.01f)
    }

    @Test
    fun `docked top-edge mode still rounds expanded card when all collapsed corners are zero`() {
        val s = IslandSettings(
            collapsedHeightDp = 36f,
            dockToTopEdge = true,
            perCornerRadiusEnabled = false,
            cornerRadiusDp = 0f,
        )
        val expanded = s.effectiveExpandedCornersDp()
        assertEquals(22f, expanded.topStart, 0.01f)
        assertEquals(22f, expanded.topEnd, 0.01f)
        assertEquals(22f, expanded.bottomStart, 0.01f)
        assertEquals(22f, expanded.bottomEnd, 0.01f)
    }
}
