package ru.diafilm.app.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryGridTest {

    @Test
    fun `phone keeps at least three columns`() {
        assertEquals(3, categoryGridColumns(320.dp))
        assertEquals(3, categoryGridColumns(360.dp))
    }

    @Test
    fun `columns grow with screen width`() {
        assertEquals(5, categoryGridColumns(960.dp))
        assertEquals(7, categoryGridColumns(1280.dp))
    }

    @Test
    fun `wide screens are capped at ten columns`() {
        assertEquals(10, categoryGridColumns(1920.dp))
        assertEquals(10, categoryGridColumns(2560.dp))
        assertEquals(10, categoryGridColumns(3840.dp))
    }
}
