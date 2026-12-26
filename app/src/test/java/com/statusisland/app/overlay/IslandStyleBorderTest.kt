package com.statusisland.app.overlay

import androidx.compose.ui.graphics.Color
import com.statusisland.app.core.model.IslandStyle
import com.statusisland.app.core.ui.theme.buildIslandColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IslandStyleBorderTest {

    private val colors = buildIslandColors(
        background = Color(0xFF000000),
        accent = Color(0xFFFFFFFF),
    )

    @Test
    fun `pure borderless style returns null border in both collapsed and open states`() {
        assertNull(surfaceBorderFor(IslandStyle.PURE_BORDERLESS, colors, isOpen = false, hasProgressRing = false))
        assertNull(surfaceBorderFor(IslandStyle.PURE_BORDERLESS, colors, isOpen = true, hasProgressRing = false))
    }

    @Test
    fun `all other styles define a visible distinct border`() {
        val bordered = IslandStyle.entries.filterNot { it == IslandStyle.PURE_BORDERLESS }
        assertEquals(4, bordered.size)
        bordered.forEach { style ->
            assertNotNull(surfaceBorderFor(style, colors, isOpen = false, hasProgressRing = false))
            assertNotNull(surfaceBorderFor(style, colors, isOpen = true, hasProgressRing = false))
        }
    }
}
