package com.weto.booxcal.data.remote.google

/** Cuánto se retrocede al pedir los cambios de tareas. */
internal const val TASK_DELTA_OVERLAP_MILLIS = 10 * 60 * 1000L

/**
 * Desde cuándo pedir cambios, sabiendo cuándo fue la última bajada.
 *
 * La marca es del reloj de la tablet y Google filtra con el suyo: con la tablet
 * adelantada, o si Google tarda en publicar un cambio, una tarea recién creada
 * quedaría justo antes de la marca y no se volvería a pedir nunca. El margen la
 * recupera en la siguiente sincronización.
 */
internal fun taskDeltaStart(lastPulledAt: Long): Long =
    (lastPulledAt - TASK_DELTA_OVERLAP_MILLIS).coerceAtLeast(0)
