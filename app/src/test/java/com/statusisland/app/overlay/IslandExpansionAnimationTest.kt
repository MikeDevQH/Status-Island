package com.statusisland.app.overlay

import com.statusisland.app.core.model.IslandExpansionStyle
import com.statusisland.app.core.model.IslandSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandExpansionAnimationTest {

    @Test
    fun `effective expand and collapse durations scale with real speed multiplier`() {
        val normal = IslandSettings(animationDurationMs = 300, animationSpeed = 1.0f)
        assertEquals(300, normal.effectiveExpandDurationMs)
        assertEquals(240, normal.effectiveCollapseDurationMs)

        val fast = IslandSettings(animationDurationMs = 300, animationSpeed = 2.0f)
        assertEquals(150, fast.effectiveExpandDurationMs)
        assertEquals(120, fast.effectiveCollapseDurationMs)

        val slow = IslandSettings(animationDurationMs = 400, animationSpeed = 0.5f)
        assertEquals(800, slow.effectiveExpandDurationMs)
        assertEquals(640, slow.effectiveCollapseDurationMs)
    }

    @Test
    fun `spring stiffness decreases smoothly as target duration increases`() {
        val fastStiffness = stiffnessForDurationMs(150)
        val mediumStiffness = stiffnessForDurationMs(300)
        val slowStiffness = stiffnessForDurationMs(650)

        assertTrue(fastStiffness > mediumStiffness)
        assertTrue(mediumStiffness > slowStiffness)
    }

    @Test
    fun `exposes exactly three expansion styles with GROW as default`() {
        assertEquals(3, IslandExpansionStyle.entries.size)
        assertEquals(IslandExpansionStyle.GROW, IslandSettings().expansionStyle)
    }
}
