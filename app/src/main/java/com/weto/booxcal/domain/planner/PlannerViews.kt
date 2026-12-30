package com.weto.booxcal.domain.planner

import com.weto.booxcal.data.local.dao.EventWithCalendar
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.util.toDayMillis
import java.time.LocalDate
import java.time.ZoneId

val TaskWithList.planner: PlannerTitle get() = PlannerCodec.parse(task.title)

/** Vencimiento, prioridad y, a igualdad, el orden manual. */
val pendingOrder: Comparator<TaskWithList> = compareBy(
    { it.task.dueDayMillis ?: Long.MAX_VALUE },
    { PlannerCodec.rank(it.task.title) },
    { it.task.sortIndex },
    { it.task.id },
)

/** El primer número libre de esa letra entre lo pendiente del mismo día. */
fun nextFreeNumber(letter: Char, tasks: List<TaskWithList>, dueDayMillis: Long?, exceptId: Long?): Int {
    val taken = tasks
        .filter { it.task.completedAt == null && it.task.dueDayMillis == dueDayMillis && it.task.id != exceptId }
        .map { it.planner.tag }
        .filter { it.letter == letter }
        .mapNotNullTo(mutableSetOf()) { it.number }
    return (1..PlannerTag.MAX_NUMBER).firstOrNull { it !in taken } ?: PlannerTag.MAX_NUMBER
}

/** Los cuatro cuadrantes de Covey, y lo que falta por clasificar. */
data class TaskMatrix(
    /** I: urgente e importante. */
    val doNow: List<TaskWithList> = emptyList(),
    /** II: importante, no urgente. */
    val plan: List<TaskWithList> = emptyList(),
    /** III: urgente, no importante. */
    val delegate: List<TaskWithList> = emptyList(),
    /** IV: ni urgente ni importante. */
    val drop: List<TaskWithList> = emptyList(),
    val unsorted: List<TaskWithList> = emptyList(),
)

/** Importante es A o B. Urgente es lo que vence hoy o ya venció. */
fun buildMatrix(tasks: List<TaskWithList>, today: LocalDate): TaskMatrix {
    val limit = today.toDayMillis()
    val pending = tasks.filter { it.task.completedAt == null }.sortedWith(pendingOrder)
    val (sorted, unsorted) = pending.partition { it.planner.tag.letter != null }
    val groups = sorted.groupBy { row ->
        val important = row.planner.tag.letter != 'C'
        val urgent = row.task.dueDayMillis?.let { it <= limit } == true
        important to urgent
    }
    return TaskMatrix(
        doNow = groups[true to true].orEmpty(),
        plan = groups[true to false].orEmpty(),
        delegate = groups[false to true].orEmpty(),
        drop = groups[false to false].orEmpty(),
        unsorted = unsorted,
    )
}

/** Una piedra grande con lo que la acerca: ratos apartados en la agenda y pasos. */
data class Rock(
    val row: TaskWithList,
    val slots: List<EventWithCalendar> = emptyList(),
    val steps: List<TaskWithList> = emptyList(),
) {
    val done: Boolean get() = row.task.completedAt != null
}

data class RoleRocks(
    val role: String,
    val rocks: List<Rock> = emptyList(),
    /** Citas y tareas del rol que no son de ninguna piedra de la semana. */
    val events: List<EventWithCalendar> = emptyList(),
    val tasks: List<TaskWithList> = emptyList(),
)

data class WeekCompass(
    val roles: List<RoleRocks> = emptyList(),
    /** Piedras sin día o de semanas pasadas sin terminar. Solo en la semana actual. */
    val waiting: List<TaskWithList> = emptyList(),
) {
    val rocks: List<Rock> get() = roles.flatMap { it.rocks }
}

private val doneLast: Comparator<TaskWithList> =
    compareBy<TaskWithList> { it.task.completedAt != null }.then(pendingOrder)

/**
 * La semana por roles. Una «piedra grande» es una tarea con rol, y es de la
 * semana en la que vence; de ella cuelgan los pasos y los eventos que la
 * nombran. [events] puede venir holgado: aquí se recorta a la semana.
 */
fun buildCompass(
    tasks: List<TaskWithList>,
    roles: List<String>,
    weekStart: LocalDate,
    today: LocalDate,
    events: List<EventWithCalendar> = emptyList(),
    zone: ZoneId = ZoneId.systemDefault(),
): WeekCompass {
    val week = weekStart.weekMillis()
    val currentWeek = today.toDayMillis() in week

    val linked = tasks.mapNotNull { row -> row.link.takeIf { it.role != null }?.let { it to row } }
    val (steps, rocks) = linked.partition { (link, _) -> link.rock != null }
    fun inWeek(row: TaskWithList) = row.task.dueDayMillis?.let { it in week } == true

    // Cada paso y cada rato va a una sola piedra, aunque dos se llamen igual.
    val freeSteps = steps
        .filter { (_, row) -> inWeek(row) || (row.task.dueDayMillis == null && row.task.completedAt == null) }
        .toMutableList()
    val freeEvents = events
        .mapNotNull { row -> row.link.takeIf { it.role != null }?.let { it to row } }
        .filter { (_, row) -> row.startsIn(week, zone) }
        .sortedBy { (_, row) -> row.event.startMillis }
        .toMutableList()

    val built = rocks.filter { (_, row) -> inWeek(row) }
        .sortedWith { a, b -> doneLast.compare(a.second, b.second) }
        .map { (link, row) ->
            val target = PlannerLink(link.role, row.planner.text)
            val mySteps = freeSteps.filter { it.first.serves(target) }.also { freeSteps.removeAll(it) }
            val mySlots = freeEvents.filter { it.first.serves(target) }.also { freeEvents.removeAll(it) }
            link.role!! to Rock(row, mySlots.map { it.second }, mySteps.map { it.second }.sortedWith(doneLast))
        }
    val looseSteps = freeSteps.filter { (_, row) -> inWeek(row) }

    // Un rol escrito en otra instalación, o ya quitado de la lista, sigue saliendo.
    val names = (roles + built.map { it.first } + looseSteps.map { it.first.role!! } + freeEvents.map { it.first.role!! })
        .distinctBy { it.lowercase() }
    return WeekCompass(
        roles = names.map { name ->
            RoleRocks(
                role = name,
                rocks = built.filter { it.first.equals(name, ignoreCase = true) }.map { it.second },
                events = freeEvents.filter { it.first.role.equals(name, ignoreCase = true) }.map { it.second },
                tasks = looseSteps.filter { it.first.role.equals(name, ignoreCase = true) }.map { it.second }
                    .sortedWith(doneLast),
            )
        },
        waiting = if (!currentWeek) emptyList() else rocks.map { it.second }
            .filter { row -> row.task.completedAt == null && row.task.dueDayMillis.let { it == null || it < week.first } }
            .sortedWith(pendingOrder),
    )
}
