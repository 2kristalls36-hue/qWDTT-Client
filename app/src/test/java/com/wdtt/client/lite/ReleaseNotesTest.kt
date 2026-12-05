package com.wdtt.client.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReleaseNotesTest {
    @Test fun markupOfOldNotesIsGone() {
        val notes = """
            Обновление qWDTT Client 1.1.0.

            ## Новое

            - **Пауза в доверенных сетях Wi‑Fi.** В доверенной сети подключение приостанавливается.
            - **Экспорт и импорт списков обхода** в формате qWDTT.
            - Файл `arm64-v8a`, исходный код [qWDTT](https://github.com/SpaceNeuroX/proxy-turn-vk-android).
        """.trimIndent()
        assertEquals(
            listOf(
                "Новое:",
                "• Пауза в доверенных сетях Wi‑Fi. В доверенной сети подключение приостанавливается.",
                "• Экспорт и импорт списков обхода в формате qWDTT.",
                "• Файл arm64-v8a, исходный код qWDTT.",
            ),
            ReleaseNotes.brief(notes),
        )
    }

    @Test fun plainNotesKeepTheirSections() {
        val notes = "Обновление qWDTT Client 1.2.1.\n\nИсправления:\n- Первое.\n- Второе.\n"
        assertEquals(listOf("Исправления:", "• Первое.", "• Второе."), ReleaseNotes.brief(notes))
    }

    @Test fun limitDoesNotEndOnASectionName() {
        val notes = "Новое:\n- А.\n- Б.\nИсправления:\n- В."
        assertEquals(listOf("Новое:", "• А.", "• Б."), ReleaseNotes.brief(notes, limit = 4))
    }

    private fun descriptions(): List<File> {
        val dir = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "docs/releases") }
            .first { it.isDirectory }
        return dir.listFiles { f -> f.name.endsWith(".md") }!!.sorted()
    }

    /** 1.2.0 and older show the first six lines as they are (CLAUDE.md, «Версии и релизы»). */
    @Test fun olderAppsShowNoMarkupFrom120On() {
        val old = setOf("v1.0.0.md", "v1.1.0.md")
        for (f in descriptions().filter { it.name !in old }) {
            f.readLines().filter { it.isNotBlank() }.take(6).forEach { line ->
                assertTrue("${f.name}: $line", !line.trimStart().startsWith("#") && "**" !in line && "`" !in line)
            }
        }
    }

    @Test fun sectionsLeaveOutTheTitleInstallationAndLicence() {
        val plain = """
            Обновление qWDTT Client 1.2.0.

            Новое:
            - Окно «О приложении».
            - Журнал `подключения`.

            Исправления:
            - Прочие мелкие исправления и улучшения.

            Установка:
            - Для большинства телефонов подходит файл arm64-v8a.

            qWDTT Client основан на исходном коде [qWDTT](https://example.org).
        """.trimIndent()
        val expected = listOf(
            ReleaseNotes.Section("Новое", listOf("Окно «О приложении».", "Журнал подключения.")),
            ReleaseNotes.Section("Исправления", listOf("Прочие мелкие исправления и улучшения.")),
        )
        assertEquals(expected, ReleaseNotes.sections(plain))
        // The same with the headings and bold of 1.1.0.
        val marked = plain.replace("Новое:", "## Новое").replace("Исправления:", "## Исправления")
            .replace("Установка:", "## Установка").replace("- Окно «О приложении».", "- **Окно «О приложении».**")
        assertEquals(expected, ReleaseNotes.sections(marked))
    }

    @Test fun everyDescriptionHasParts() {
        for (f in descriptions()) assertTrue(f.name, ReleaseNotes.sections(f.readText()).isNotEmpty())
    }

    @Test fun everyPublishedDescriptionReadsWithoutMarkup() {
        val files = descriptions()
        assertTrue(files.isNotEmpty())
        for (f in files) {
            val brief = ReleaseNotes.brief(f.readText())
            assertTrue(f.name, brief.isNotEmpty())
            for (line in brief) {
                assertTrue("${f.name}: $line", listOf("#", "**", "`", "](").none { it in line })
            }
        }
    }
}
