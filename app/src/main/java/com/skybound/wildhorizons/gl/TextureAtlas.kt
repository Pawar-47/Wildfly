package com.skybound.wildhorizons.gl

import com.skybound.wildhorizons.core.fbm2D
import com.skybound.wildhorizons.core.hash2D
import kotlin.math.abs

// ---------------------------------------------------------------------------
// Procedural detail atlas — native counterpart of the generated CanvasTextures:
// feather, bark, rock and grass grain authored on the CPU at startup and sampled
// triplanar-style from world position by the scene shader.
// ---------------------------------------------------------------------------

object TextureAtlas {

    const val SIZE = 256

    /** Greyscale surface grain: broad mottling, fine speckle and fibre streaks. */
    fun buildPixels(): IntArray {
        val pixels = IntArray(SIZE * SIZE)
        for (y in 0 until SIZE) {
            for (x in 0 until SIZE) {
                val u = x / SIZE.toFloat()
                val v = y / SIZE.toFloat()

                val broad = fbm2D(u * 9f, v * 9f, 913, 4) * 0.5f + 0.5f
                val grain = fbm2D(u * 34f, v * 34f, 401, 3) * 0.5f + 0.5f
                val speck = if (hash2D(x, y, 77) > 0.9f) 1f else 0f
                val fibre = abs(fbm2D(u * 3.5f, v * 22f, 129, 2))

                var value = 0.78f + broad * 0.3f + grain * 0.12f + speck * 0.14f
                value -= fibre * 0.1f
                if (value < 0.25f) value = 0.25f
                if (value > 1f) value = 1f

                val c = (value * 255f).toInt()
                pixels[y * SIZE + x] = (255 shl 24) or (c shl 16) or (c shl 8) or c
            }
        }
        return pixels
    }
}
