package com.weto.booxcal.data.remote.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskDeltaTest {

    private val pulledAt = 1_798_655_000_000L

    @Test
    fun `una tarea creada antes de la marca de un reloj adelantado entra en la siguiente bajada`() {
        val createdAt = pulledAt - 3 * 60 * 1000L
        assertTrue(createdAt >= taskDeltaStart(pulledAt))
    }

    @Test
    fun `nunca se pide una fecha negativa`() {
        assertEquals(0L, taskDeltaStart(1_000L))
    }
}
