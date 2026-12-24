package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import org.junit.Assume.assumeFalse
import org.junit.runner.RunWith
import org.junit.Assume.assumeFalse
import org.junit.runners.Parameterized

/** A test that runs once per phone: a small matrix has its own version of each light, held to the same rules. */
@RunWith(Parameterized::class)
abstract class OnEveryPhone(phone: String) {
    protected val surface = DeviceProfiles.all.first { it.id == phone }.surface as MatrixSurface

    /** [leds] of the Phone (3)'s 489 as the same share of this phone's: how many it takes to call a light on. */
    protected fun share(leds: Int) = leds * surface.leds.size / 489

    /** For what the Phone (3) lays out its own way. */
    protected fun onlyOnTheLargeMatrix() = assumeFalse(surface.compact)

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun phones() = DeviceProfiles.all.map { it.id }
    }
}
