package com.weto.booxcal.domain.planner

/** Marcas del planificador. La de «hecha» no está: es el completado de siempre. */
enum class PlannerMark(val symbol: Char) {
    NONE('·'),
    IN_PROGRESS('●'),
    FORWARDED('→'),
    DELEGATED('○'),
    CANCELLED('×'),
}

/** Prioridad (A1, B2…, o solo la letra) y marca de una tarea. */
data class PlannerTag(
    val letter: Char? = null,
    val number: Int? = null,
    val mark: PlannerMark = PlannerMark.NONE,
) {
    val isEmpty: Boolean get() = letter == null && mark == PlannerMark.NONE

    /** «A1», «B», o vacío sin prioridad. */
    val label: String get() = letter?.let { "$it${number ?: ""}" }.orEmpty()

    /** Orden del día: A1, A2, A, B1… y al final lo que no tiene prioridad. */
    val rank: Int
        get() = letter?.let { (it - 'A') * 100 + (number ?: 99) } ?: Int.MAX_VALUE

    companion object {
        val EMPTY = PlannerTag()
        val LETTERS = listOf('A', 'B', 'C')
        const val MAX_NUMBER = 9
    }
}

data class PlannerTitle(val tag: PlannerTag, val text: String)

/**
 * Google Tasks no tiene prioridad ni más estados que hecha o pendiente, así que
 * van al principio del título: «A1 · Llamar al banco», «B2 → Informe». Se ven
 * también en la web y sobreviven a reinstalar la app.
 *
 * Desde un teclado sin esos símbolos vale «A1 - Llamar» o «A1: Llamar».
 */
object PlannerCodec {

    private val tagged = Regex(
        """^\s*(?:([A-Ca-c])([1-9]\d?)?\s*)?([·●→○×])(?:\s+|$)(.*)$""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /** A mano se exige el número: «A - B» o «C: disco» son títulos normales. */
    private val typed = Regex("""^\s*([A-Ca-c])([1-9])\s*[-–:]\s+(.*)$""", RegexOption.DOT_MATCHES_ALL)

    fun parse(title: String): PlannerTitle {
        tagged.find(title)?.let { match ->
            val (letter, number, symbol, text) = match.destructured
            val tag = PlannerTag(
                letter = letter.firstOrNull()?.uppercaseChar(),
                number = number.toIntOrNull(),
                mark = PlannerMark.entries.first { it.symbol == symbol[0] },
            )
            // Un punto suelto sin letra no dice nada: es parte del título.
            if (!tag.isEmpty) return PlannerTitle(tag, text)
        }
        typed.find(title)?.let { match ->
            val (letter, number, text) = match.destructured
            return PlannerTitle(PlannerTag(letter[0].uppercaseChar(), number.toInt()), text)
        }
        return PlannerTitle(PlannerTag.EMPTY, title)
    }

    fun compose(tag: PlannerTag, text: String): String {
        if (tag.isEmpty) return text
        val prefix = if (tag.letter == null) "${tag.mark.symbol}" else "${tag.label} ${tag.mark.symbol}"
        return "$prefix $text".trimEnd()
    }

    fun rank(title: String): Int = parse(title).tag.rank
}
