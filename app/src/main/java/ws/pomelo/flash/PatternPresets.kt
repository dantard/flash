package ws.pomelo.flash

/**
 * Predefined patterns. Timings alternate ON, OFF, ON, OFF... in milliseconds, starting with ON.
 * The pattern is still stored in preferences as the comma-separated string, so existing
 * configs and the notification service keep working unchanged.
 */
data class PatternPreset(val name: String, val timings: List<Long>) {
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
        PatternPreset("Single short", listOf(150)),
        PatternPreset("Single long", listOf(800)),
        PatternPreset("Double", listOf(150, 150, 150)),
        PatternPreset("Triple", listOf(150, 150, 150, 150, 150)),
        PatternPreset("Quick burst", repeat(5, 60, 60)),
        PatternPreset("Heartbeat", listOf(100, 100, 100, 600, 100, 100, 100)),
        PatternPreset("Long – short", listOf(600, 200, 150)),
        PatternPreset("Short – long", listOf(150, 200, 600)),
        PatternPreset("SOS", listOf(
            150, 150, 150, 150, 150, 450,
            450, 150, 450, 150, 450, 450,
            150, 150, 150, 150, 150
        )),
        PatternPreset("Ascending", listOf(100, 150, 200, 150, 300, 150, 400)),
        PatternPreset("Descending", listOf(400, 150, 300, 150, 200, 150, 100)),
        PatternPreset("Double-double", listOf(120, 120, 120, 400, 120, 120, 120)),
        PatternPreset("Slow pulse", repeat(3, 400, 400)),
        PatternPreset("Strobe", repeat(10, 40, 80)),
        PatternPreset("Knock knock", listOf(80, 120, 80, 500, 80, 120, 80)),
        PatternPreset("Alarm", repeat(6, 300, 100)),
    )

    val maxTotalMs: Long = all.maxOf { it.totalMs }

    fun findByPattern(pattern: String?): PatternPreset? {
        val normalized = pattern?.split(",")?.mapNotNull { it.trim().toLongOrNull() } ?: return null
        return all.find { it.timings == normalized }
    }

    /** Display name for a stored pattern string. */
    fun nameFor(pattern: String?): String = findByPattern(pattern)?.name ?: "Custom"

    fun parse(pattern: String?): List<Long> =
        pattern?.split(",")?.mapNotNull { it.trim().toLongOrNull() }?.filter { it > 0 } ?: emptyList()
}
