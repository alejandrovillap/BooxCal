package com.weto.booxcal.domain.model

/**
 * Los avisos de un evento, en la columna de texto `reminderMinutes`.
 *
 *  - `"10,30"` o null: lo que vino del servidor. Solo sirve para enseñarlo; al
 *    editar otra cosa del evento no se reenvía, porque aquí no se guarda si el
 *    aviso era por correo ni si null eran los predeterminados del calendario.
 *  - `"set:30"` o `"set:"`: elegido aquí a mano (el segundo, sin aviso).
 */
object ReminderCodec {
    private const val CHOSEN = "set:"

    fun choose(minutes: Int?): String = CHOSEN + (minutes?.toString() ?: "")

    fun fromServer(minutes: List<Int>): String? = minutes.takeIf { it.isNotEmpty() }?.joinToString(",")

    fun isChosen(raw: String?): Boolean = raw?.startsWith(CHOSEN) == true

    fun minutes(raw: String?): List<Int> =
        raw?.removePrefix(CHOSEN)?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
}
