package org.everis.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeworkEditorMotionTest {
    @Test fun openingClosingAndReversingDoNotOverlayText() {
        val frames = (0..100) + (99 downTo 35) + (36..80) + (79 downTo 0)
        for (frame in frames) {
            val progress = frame / 100f
            val day = dayOpacity(progress)
            val editor = editorOpacity(progress)
            assertTrue(day in 0f..1f && editor in 0f..1f)
            assertTrue("Both layers visible at $progress", day == 0f || editor == 0f)
        }
        assertEquals(1f, dayOpacity(0f), 0f)
        assertEquals(1f, editorOpacity(1f), 0f)
    }
}
