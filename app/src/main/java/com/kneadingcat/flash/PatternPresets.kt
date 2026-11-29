package com.kneadingcat.flash

/**
 * Predefined patterns. Timings alternate ON, OFF, ON, OFF... in milliseconds, starting with ON.
 * The pattern is still stored in preferences as the comma-separated string, so existing
 * configs and the notification service keep working unchanged.
 */
data class PatternPreset(@androidx.annotation.StringRes val nameRes: Int, val timings: List<Long>) {
    fun name(context: android.content.Context): String = context.getString(nameRes)
    val pattern: String get() = timings.joinToString(",")
    val totalMs: Long get() = timings.sum()
}

object PatternPresets {
    private fun repeat(times: Int, vararg unit: Long): List<Long> {
        val list = mutableListOf<Long>()
        repeat(times) { list.addAll(unit.toList()) }
        return list.dropLast(1) // no trailing OFF
    }

    val all: List<PatternPreset> = listOf(
        PatternPreset(R.string.pattern_single_short, listOf(150)),
        PatternPreset(R.string.pattern_single_long, listOf(800)),
        PatternPreset(R.string.pattern_double, listOf(150, 150, 150)),
        PatternPreset(R.string.pattern_triple, listOf(150, 150, 150, 150, 150)),
        PatternPreset(R.string.pattern_quick_burst, repeat(5, 60, 60)),
        PatternPreset(R.string.pattern_heartbeat, listOf(100, 100, 100, 600, 100, 100, 100)),
        PatternPreset(R.string.pattern_long_short, listOf(600, 200, 150)),
        PatternPreset(R.string.pattern_short_long, listOf(150, 200, 600)),
        PatternPreset(R.string.pattern_sos, listOf(
            150, 150, 150, 150, 150, 450,
            450, 150, 450, 150, 450, 450,
            150, 150, 150, 150, 150
        )),
        PatternPreset(R.string.pattern_ascending, listOf(100, 150, 200, 150, 300, 150, 400)),
        PatternPreset(R.string.pattern_descending, listOf(400, 150, 300, 150, 200, 150, 100)),
        PatternPreset(R.string.pattern_double_double, listOf(120, 120, 120, 400, 120, 120, 120)),
        PatternPreset(R.string.pattern_slow_pulse, repeat(3, 400, 400)),
        PatternPreset(R.string.pattern_strobe, repeat(10, 40, 80)),
        PatternPreset(R.string.pattern_knock_knock, listOf(80, 120, 80, 500, 80, 120, 80)),
        PatternPreset(R.string.pattern_alarm, repeat(6, 300, 100)),
    )

    val maxTotalMs: Long = all.maxOf { it.totalMs }

    fun findByPattern(pattern: String?): PatternPreset? {
        val normalized = pattern?.split(",")?.mapNotNull { it.trim().toLongOrNull() } ?: return null
        return all.find { it.timings == normalized }
    }

    /** Display name for a stored pattern string. */
    fun nameFor(context: android.content.Context, pattern: String?): String =
        findByPattern(pattern)?.name(context) ?: context.getString(R.string.pattern_custom)

    fun parse(pattern: String?): List<Long> =
        pattern?.split(",")?.mapNotNull { it.trim().toLongOrNull() }?.filter { it > 0 } ?: emptyList()
}
