package com.oxkrish.glyphiq.ui.components

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.LedLook

/**
 * A matrix's LEDs drawn in one call, for every matrix preview (screens and the effect picker's
 * tiles): their greys go into an n×n bitmap (one texel per LED) and a shader draws each LED as an
 * anti-aliased rounded square ([half] wide each way, [corner] round; a circle when they're equal),
 * unlit ones in the off grey: the same look as drawing them one by one. Drawing every LED as its
 * own circle kept the render thread busy (each circle is prepared on the CPU): 40 % of the main
 * thread's drawing on screens with a preview, and a lagging sheet of tiles.
 *
 * Construction fails where runtime shaders aren't available; callers then draw circles.
 */
internal class MatrixDots(surface: MatrixSurface, private val cell: Float, private val half: Float, private val corner: Float) {
    private val n = surface.size
    private val leds = surface.leds
    private val texel = IntArray(leds.size) { leds[it].y.toInt() * n + leds[it].x.toInt() }
    private val pixels = IntArray(n * n)
    private val bitmap = createBitmap(n, n)
    private val input = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        .apply { filterMode = BitmapShader.FILTER_MODE_NEAREST }

    /** The shared paint; compiling its shader here makes construction fail without runtime shaders. */
    private val paint = PAINT

    /** Draws the LEDs, [texelOf] giving each channel's texel ([OFF], or [lit] with its grey). */
    fun draw(canvas: Canvas, width: Float, texelOf: (channel: Int) -> Int) {
        for (i in leds.indices) pixels[texel[i]] = texelOf(leds[i].channel)
        bitmap.setPixels(pixels, 0, n, 0, 0, n, n)
        // One compiled shader for all (compiling took tens of ms on every screen open). A canvas
        // records the shader as set at the time of the draw, so setting it up per draw is safe.
        SHARED.setInputShader("leds", input)
        SHARED.setFloatUniform("cell", cell)
        SHARED.setFloatUniform("n", n.toFloat())
        SHARED.setFloatUniform("size", half)
        SHARED.setFloatUniform("corner", corner)
        canvas.drawRect(0f, 0f, width, width, paint)
    }

    companion object {
        /** An unlit LED: alpha = an LED is here, green = 0 (not lit). */
        const val OFF = 0xFF shl 24

        /** A lit LED of [grey] (0..255): red = grey, green = lit. */
        fun lit(grey: Int) = OFF or (grey shl 16) or (0xFF shl 8)

        /** Texel of each core level (0..255). */
        val CORE_TEXELS = IntArray(256) { v -> if (v == 0) OFF else lit(LedLook.grey(v)) }

        /** AGSL: per cell (one-cell margin), a rounded square from the texel's grey, or the off grey. */
        private const val SHADER = """
            uniform shader leds;
            uniform float cell;
            uniform float n;
            uniform float size;
            uniform float corner;
            uniform half3 off;
            half4 main(float2 p) {
                float2 c = floor(p / cell) - 1.0;
                if (c.x < 0.0 || c.y < 0.0 || c.x >= n || c.y >= n) return half4(0.0);
                half4 t = leds.eval(c + 0.5);
                if (t.a < 0.5) return half4(0.0);
                float2 q = abs(p - (c + 1.5) * cell) - (size - corner);
                float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - corner;
                half a = half(clamp(0.5 - d, 0.0, 1.0));
                half3 g = t.g > 0.5 ? half3(t.r) : off;
                return half4(g * a, a);
            }
        """

        private val SHARED by lazy {
            RuntimeShader(SHADER).apply {
                val off = LedLook.OFF_GREY / 255f
                setFloatUniform("off", off, off, off)
            }
        }
        private val PAINT by lazy { Paint().apply { shader = SHARED } }
    }
}
