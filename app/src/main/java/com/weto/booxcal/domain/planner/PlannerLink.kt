package com.weto.booxcal.domain.planner

import com.weto.booxcal.data.local.dao.EventWithCalendar
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.util.MILLIS_PER_DAY
import com.weto.booxcal.util.resolveDate
import com.weto.booxcal.util.startOfWeek
import com.weto.booxcal.util.toDayMillis
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/**
 * Para qué es algo: el rol al que sirve y, si es un paso o un rato apartado, su
 * piedra grande. Una tarea con rol y sin [rock] es ella misma una piedra.
 */
data class PlannerLink(val role: String? = null, val rock: String? = null) {
    fun serves(other: PlannerLink): Boolean =
        role.same(other.role) && rock != null && rock.same(other.rock)

    companion object {
        val EMPTY = PlannerLink()
    }
}

private fun String?.same(other: String?): Boolean =
    this != null && other != null && tidy().equals(other.tidy(), ignoreCase = true)

private fun String.tidy(): String = trim().replace(Regex("""\s+"""), " ")

/**
 * El enlace va en las últimas líneas de las notas de la tarea o de la
 * descripción del evento, «Piedra: Terminar la propuesta» y «Rol: Padre»:
 * Google no tiene dónde guardarlo.
 */
object LinkCodec {
    private val roleLine = Regex("""^\s*(?:Rol|Role):\s*(\S.*?)\s*$""", RegexOption.IGNORE_CASE)
    private val rockLine = Regex("""^\s*(?:Piedra|Rock):\s*(\S.*?)\s*$""", RegexOption.IGNORE_CASE)

    /** La web de Calendar guarda los saltos de línea de una descripción como `<br>`. */
    private val lineBreak = Regex("""\n|<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val trailingBreaks = Regex("""(?:\s|<br\s*/?>)+$""", RegexOption.IGNORE_CASE)

    /** El enlace y las notas sin sus líneas. Sin rol no hay enlace. */
    fun parse(notes: String?): Pair<PlannerLink, String> {
        val original = notes.orEmpty()
        val (role, beforeRole) = takeLast(original, roleLine) ?: return PlannerLink.EMPTY to original
        val (rock, beforeRock) = takeLast(beforeRole, rockLine) ?: return PlannerLink(role) to beforeRole
        return PlannerLink(role, rock) to beforeRock
    }

    fun compose(link: PlannerLink, notes: String): String? {
        val role = link.role.clean()
        val lines = if (role == null) emptyList() else listOfNotNull(link.rock.clean()?.let { "Piedra: $it" }, "Rol: $role")
        return listOf(notes.trim(), lines.joinToString("\n"))
            .filter { it.isNotEmpty() }.joinToString("\n\n").takeIf { it.isNotEmpty() }
    }

    private fun takeLast(text: String, line: Regex): Pair<String, String>? {
        val body = text.replace(trailingBreaks, "")
        val cut = lineBreak.findAll(body).lastOrNull()
        val value = line.find(body.substring(cut?.range?.last?.plus(1) ?: 0))?.groupValues?.get(1) ?: return null
        return value to body.substring(0, cut?.range?.first ?: 0).replace(trailingBreaks, "")
    }

    private fun String?.clean(): String? =
        this?.tidy()?.takeIf { it.isNotEmpty() }
}

val TaskWithList.link: PlannerLink get() = LinkCodec.parse(task.notes).first
val EventWithCalendar.link: PlannerLink get() = LinkCodec.parse(event.description).first

/** Lo que comparten los formularios de tarea y evento para enlazar con la semana. */
data class PlannerContext(
    val roles: List<String> = emptyList(),
    /** Qué quiere lograr en cada rol, por nombre de rol. */
    val purposes: Map<String, String> = emptyMap(),
    val weekStart: DayOfWeek = DayOfWeek.MONDAY,
    val tasks: List<TaskWithList> = emptyList(),
) {
    fun purposeOf(role: String?): String? = purposeOf(purposes, role)

    /** Los roles, con el que ya tenga lo que se edita aunque no esté en la lista. */
    fun rolesWith(current: String?): List<String> = (roles + listOfNotNull(current)).distinctBy { it.lowercase() }

    /** Las piedras de ese rol en la semana de [day]; la elegida sale siempre. */
    fun rocksFor(link: PlannerLink, day: LocalDate?, today: LocalDate, exceptId: Long? = null): List<String> {
        if (link.role == null) return emptyList()
        val week = (day ?: today).startOfWeek(weekStart).weekMillis()
        val rocks = tasks
            .filter { it.task.id != exceptId && it.task.completedAt == null && it.task.dueDayMillis?.let(week::contains) == true }
            .filter { row -> row.link.let { it.rock == null && it.role.same(link.role) } }
            .sortedWith(pendingOrder)
            .map { it.planner.text.trim() }
        return (rocks + listOfNotNull(link.rock)).filter { it.isNotBlank() }.distinctBy { it.lowercase() }
    }
}

fun purposeOf(purposes: Map<String, String>, role: String?): String? =
    purposes.entries.firstOrNull { it.key.same(role) }?.value?.takeIf { it.isNotBlank() }

internal fun LocalDate.weekMillis(): LongRange = toDayMillis() until plusDays(7).toDayMillis()

internal fun EventWithCalendar.startDay(zone: ZoneId): LocalDate = resolveDate(event.startMillis, event.allDay, zone)

internal fun EventWithCalendar.startsIn(week: LongRange, zone: ZoneId): Boolean =
    startDay(zone).toEpochDay() * MILLIS_PER_DAY in week
