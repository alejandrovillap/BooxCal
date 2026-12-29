package com.weto.booxcal.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderCodecTest {

    @Test
    fun `lo que viene del servidor no cuenta como elegido`() {
        val raw = ReminderCodec.fromServer(listOf(10, 30))
        assertEquals(listOf(10, 30), ReminderCodec.minutes(raw))
        assertFalse(ReminderCodec.isChosen(raw))
        assertNull(ReminderCodec.fromServer(emptyList()))
        assertFalse(ReminderCodec.isChosen(null))
    }

    @Test
    fun `elegir sin aviso es distinto de no haber elegido`() {
        val none = ReminderCodec.choose(null)
        assertTrue(ReminderCodec.isChosen(none))
        assertEquals(emptyList<Int>(), ReminderCodec.minutes(none))
    }

    @Test
    fun `lo elegido conserva los minutos, tambien el cero`() {
        assertEquals(listOf(0), ReminderCodec.minutes(ReminderCodec.choose(0)))
        assertEquals(listOf(1440), ReminderCodec.minutes(ReminderCodec.choose(1440)))
    }
}
