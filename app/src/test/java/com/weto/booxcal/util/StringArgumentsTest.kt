package com.weto.booxcal.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Las clases que no son pantallas leen sus textos con `text(id, vararg)`, que
 * siempre da formato: pedir así, sin datos, un texto con huecos («+%d más»)
 * lanza una excepción. Una de esas cerraba la app al abrirla.
 */
class StringArgumentsTest {

    private val sources = File("src/main/java").walk().filter { it.extension == "kt" }.toList()

    private fun holes(folder: String): Map<String, Int> =
        Regex("""<string name="(\w+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(File("src/main/res/$folder/strings.xml").readText())
            .associate { it.groupValues[1] to Regex("""(?<!%)%(\d+\$)?[ds]""").findAll(it.groupValues[2]).map { m -> m.value }.toSet().size }

    @Test
    fun `ningun texto con huecos se pide sin datos`() {
        assertTrue(sources.isNotEmpty())
        for (folder in listOf("values", "values-es")) {
            val holes = holes(folder)
            val wrong = sources.flatMap { file ->
                Regex("""\btext\(\s*R\.string\.(\w+)\s*\)""").findAll(file.readText())
                    .map { it.groupValues[1] }
                    .filter { (holes[it] ?: 0) > 0 }
                    .map { "${file.name}: $it" }
            }
            assertEquals(folder, emptyList<String>(), wrong)
        }
    }

    @Test
    fun `los dos idiomas tienen los mismos huecos`() {
        val english = holes("values")
        val spanish = holes("values-es")
        assertEquals(emptyMap<String, Int>(), spanish.filter { (key, count) -> english[key] != count })
    }
}
