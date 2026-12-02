package com.gargalyk.aura

import android.content.Context

/** Локальные заметки и практики. На сервер не отправляются. */
class LevelNotes(context: Context) {
    private val prefs = context.getSharedPreferences("level_notes", Context.MODE_PRIVATE)

    fun note(id: Int): String = prefs.getString(key(id, "note"), "") ?: ""

    fun practice(id: Int): String = prefs.getString(key(id, "practice"), "") ?: ""

    fun save(id: Int, note: String, practice: String) {
        prefs.edit()
            .putString(key(id, "note"), note.trim())
            .putString(key(id, "practice"), practice.trim())
            .apply()
    }

    fun report(reading: FieldReading, scheme: ChakraScheme): String {
        val centers = ChakraSystems.get(scheme)
        val camera = buildString {
            appendLine("Данные камеры")
            appendLine("Свет: ${(reading.brightness * 100).toInt()}%")
            appendLine("Устойчивость позы: ${(reading.stability * 100).toInt()}%")
            appendLine("Качество обнаружения: ${(reading.poseScore * 100).toInt()}%")
            appendLine("Оттенок кадра: ${AuraOverlayView.hueName(reading.hue)}")
            appendLine("Найдены: ${reading.detectedJoints.ifEmpty { listOf("нет") }.joinToString()}")
            appendLine("Не найдены: ${reading.missingJoints.ifEmpty { listOf("нет") }.joinToString()}")
            if (reading.brightness < 0.22f) appendLine("Света в кадре мало, поза может пропадать.")
        }
        val observations = centers.mapNotNull { center ->
            val note = note(center.id)
            val practice = practice(center.id)
            if (note.isBlank() && practice.isBlank()) null
            else buildString {
                append("${center.id}. ${center.name}")
                if (note.isNotBlank()) append("\nЗаметка: $note")
                if (practice.isNotBlank()) append("\nПрактика: $practice")
            }
        }.joinToString("\n\n").ifBlank { "Нет сохранённых заметок." }
        val interpretation = centers.joinToString("\n") {
            "${it.id}. ${it.name}: ${it.theme}"
        }
        val schemeName = when (scheme) {
            ChakraScheme.CLASSIC_7 -> "Классическая схема из 7 центров"
            ChakraScheme.GARGALYK_0_21 -> "Авторская система уровней 0–21"
        }
        return """
            Отчёт «Аура Поля»

            $camera
            Выбранная модель: $schemeName
            Модель не измерена камерой и не является диагнозом.

            Наблюдения пользователя
            $observations

            Духовная интерпретация модели
            $interpretation
        """.trimIndent()
    }

    private fun key(id: Int, kind: String) = "gargalyk_${kind}_$id"
}
