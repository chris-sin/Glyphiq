package com.glyphiq.core.events

/** The progress looks: digits in a halo, or one of the volume's gauges with the app's icon where the volume has its speaker. Ids are saved: never rename them. */
object ProgressLooks {
    /** The default ([DigitalLook]). */
    val digital = VolumeLook("digital", "Digital", "Digits in a halo that fills up: the time left, the next turn, or the percentage",
        listOf(VolumeLook.TURN, VolumeLook.TIME, VolumeLook.PERCENT, VolumeLook.HALO), section = VolumeLook.PROGRESS, halo = VolumeLook.Halo.ROUND) { _, _, _, _ -> }

    val ring = VolumeLooks.ring.forProgress("The edge fills clockwise from the top, the app's icon in the middle")

    val all: List<VolumeLook> = with(VolumeLooks) {
        listOf(
            digital,
            ProgressLooks.ring,
            dots.forProgress("Dots in a ring light up one by one, the app's icon in the middle"),
            dial.forProgress("A gauge round the edge with an open bottom, and the percentage in numbers"),
            fill.forProgress("The circle fills like a glass, its surface gently rippling"),
            steps.forProgress("A staircase of bars, rising left to right"),
            hourglass.forProgress("Sand piles up in an hourglass, grains glinting as they fall"),
        )
    }

    fun byId(id: String?): VolumeLook? = all.firstOrNull { it.id == id }
}
