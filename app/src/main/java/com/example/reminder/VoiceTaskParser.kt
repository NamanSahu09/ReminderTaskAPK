package com.example.reminder

import com.example.reminder.data.TaskEntity
import java.util.Calendar
import java.util.Locale

/**
 * Parses natural spoken commands like:
 * "Remind me to pay rent tomorrow at 9 am high priority every 2 hours"
 * into a pre-filled [TaskEntity].
 */
object VoiceTaskParser {

    fun parse(rawSpoken: String, nowMillis: Long = System.currentTimeMillis()): TaskEntity {
        var text = rawSpoken.trim()
        var priority = 1
        var repeatMinutes = 120
        var dueAt = nowMillis + 2 * 3_600_000L
        var explicitTimeSet = false
        var explicitDayOffset: Int? = null

        // 1. Strip common assistant prefixes
        val prefixRegex = Regex(
            "^(hey\\s+reminder\\s+)?(please\\s+)?(remind\\s+me\\s+to|remind\\s+me|add\\s+(a\\s+)?(task|reminder)(\\s+to)?|create\\s+(a\\s+)?reminder(\\s+to)?|i\\s+need\\s+to)\\s+",
            RegexOption.IGNORE_CASE
        )
        text = text.replace(prefixRegex, "")

        // 2. Priority
        when {
            Regex("\\b(high\\s+priority|urgent|asap|important)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                priority = 0
                text = text.replace(Regex("\\b(high\\s+priority|urgent|asap|important)\\b", RegexOption.IGNORE_CASE), " ")
            }
            Regex("\\b(low\\s+priority)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                priority = 2
                text = text.replace(Regex("\\b(low\\s+priority)\\b", RegexOption.IGNORE_CASE), " ")
            }
            Regex("\\b(medium\\s+priority)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                priority = 1
                text = text.replace(Regex("\\b(medium\\s+priority)\\b", RegexOption.IGNORE_CASE), " ")
            }
        }

        // 3. Repeat interval
        val repeat30 = Regex("\\bevery\\s+(30\\s*(min|mins|minutes)|half\\s+(an\\s+)?hour)\\b", RegexOption.IGNORE_CASE)
        val repeat1h = Regex("\\b(every\\s+(1\\s*)?hour|hourly)\\b", RegexOption.IGNORE_CASE)
        val repeat2h = Regex("\\bevery\\s+2\\s*hours?\\b", RegexOption.IGNORE_CASE)
        val repeat4h = Regex("\\bevery\\s+4\\s*hours?\\b", RegexOption.IGNORE_CASE)
        when {
            repeat30.containsMatchIn(text) -> {
                repeatMinutes = 30
                text = text.replace(repeat30, " ")
            }
            repeat4h.containsMatchIn(text) -> {
                repeatMinutes = 240
                text = text.replace(repeat4h, " ")
            }
            repeat2h.containsMatchIn(text) -> {
                repeatMinutes = 120
                text = text.replace(repeat2h, " ")
            }
            repeat1h.containsMatchIn(text) -> {
                repeatMinutes = 60
                text = text.replace(repeat1h, " ")
            }
        }

        // 4. Relative duration ("in 30 minutes", "in 2 hours", "in an hour")
        val inMinsRegex = Regex("\\bin\\s+(\\d+)\\s*(min|mins|minute|minutes)\\b", RegexOption.IGNORE_CASE)
        val inHoursRegex = Regex("\\bin\\s+(\\d+|an|one)\\s*(hr|hrs|hour|hours)\\b", RegexOption.IGNORE_CASE)
        val minsMatch = inMinsRegex.find(text)
        val hoursMatch = inHoursRegex.find(text)
        if (minsMatch != null) {
            val mins = minsMatch.groupValues[1].toLongOrNull() ?: 30L
            dueAt = nowMillis + mins * 60_000L
            explicitTimeSet = true
            text = text.replace(inMinsRegex, " ")
        } else if (hoursMatch != null) {
            val raw = hoursMatch.groupValues[1].lowercase(Locale.US)
            val hrs = if (raw == "an" || raw == "one") 1L else (raw.toLongOrNull() ?: 1L)
            dueAt = nowMillis + hrs * 3_600_000L
            explicitTimeSet = true
            text = text.replace(inHoursRegex, " ")
        }

        // 5. Day keywords ("tomorrow", "today", "tonight")
        val tomorrowRegex = Regex("\\btomorrow\\b", RegexOption.IGNORE_CASE)
        val tonightRegex = Regex("\\btonight\\b", RegexOption.IGNORE_CASE)
        val todayRegex = Regex("\\btoday\\b", RegexOption.IGNORE_CASE)
        when {
            tomorrowRegex.containsMatchIn(text) -> {
                explicitDayOffset = 1
                text = text.replace(tomorrowRegex, " ")
            }
            tonightRegex.containsMatchIn(text) -> {
                explicitDayOffset = 0
                if (!explicitTimeSet) {
                    dueAt = Calendar.getInstance().apply {
                        timeInMillis = nowMillis
                        set(Calendar.HOUR_OF_DAY, 20)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    explicitTimeSet = true
                }
                text = text.replace(tonightRegex, " ")
            }
            todayRegex.containsMatchIn(text) -> {
                explicitDayOffset = 0
                text = text.replace(todayRegex, " ")
            }
        }

        // 6. Clock time ("at 9 am", "at 14:30", "at 6:15 pm")
        val timeRegex = Regex("\\bat\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?\\b", RegexOption.IGNORE_CASE)
        val timeMatch = timeRegex.find(text)
        if (timeMatch != null) {
            var hour = timeMatch.groupValues[1].toIntOrNull() ?: 9
            val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
            val amPm = timeMatch.groupValues[3].lowercase(Locale.US).replace(".", "")
            if (amPm == "pm" && hour in 1..11) hour += 12
            if (amPm == "am" && hour == 12) hour = 0
            hour = hour.coerceIn(0, 23)

            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                if (explicitDayOffset != null) add(Calendar.DAY_OF_YEAR, explicitDayOffset)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (explicitDayOffset == null && cal.timeInMillis <= nowMillis) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            dueAt = cal.timeInMillis
            explicitTimeSet = true
            text = text.replace(timeRegex, " ")
        } else if (explicitDayOffset == 1 && !explicitTimeSet) {
            dueAt = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }

        val cleanedTitle = text.replace(Regex("\\s+"), " ").trim()
            .ifBlank { rawSpoken.trim() }
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }

        return TaskEntity(
            title = cleanedTitle,
            priority = priority,
            dueAt = dueAt,
            repeatMinutes = repeatMinutes
        )
    }
}
