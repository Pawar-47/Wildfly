package com.skybound.wildhorizons.core

import kotlin.math.abs
import kotlin.math.floor

// ---------------------------------------------------------------------------
// Deterministic seeded PRNG, value noise and math helpers (native port of noise.ts)
// ---------------------------------------------------------------------------

fun hashStringToSeed(str: String): Int {
    var h = 2166136261L.toInt()
    for (c in str) {
        h = h xor c.code
        h *= 16777619
    }
    return h
}

class Rng(seed: Int) {
    private var a: Int = seed

    fun next(): Float {
        a += 0x6D2B79F5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        val u = ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL)
        return u / 4294967296.0f
    }

    fun range(min: Float, max: Float): Float = min + next() * (max - min)
}

fun hash2D(ix: Int, iz: Int, seed: Int): Float {
    var n = ix * 374761393 + iz * 668265263 + seed * 1442695041
    n = n xor (n ushr 13)
    n *= 1274126177
    val u = ((n xor (n ushr 16)).toLong() and 0xFFFFFFFFL)
    return u / 4294967295.0f
}

fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = clamp((x - edge0) / (edge1 - edge0), 0f, 1f)
    return t * t * (3f - 2f * t)
}

fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
fun clamp(v: Float, min: Float, max: Float): Float = if (v < min) min else if (v > max) max else v
fun clampInt(v: Int, min: Int, max: Int): Int = if (v < min) min else if (v > max) max else v

fun valueNoise2D(x: Float, z: Float, seed: Int): Float {
    val ix = floor(x).toInt()
    val iz = floor(z).toInt()
    val fx = x - ix
    val fz = z - iz

    val u = fx * fx * (3f - 2f * fx)
    val v = fz * fz * (3f - 2f * fz)

    val a = hash2D(ix, iz, seed)
    val b = hash2D(ix + 1, iz, seed)
    val c = hash2D(ix, iz + 1, seed)
    val d = hash2D(ix + 1, iz + 1, seed)

    return lerp(lerp(a, b, u), lerp(c, d, u), v) * 2f - 1f
}

fun fbm2D(
    x: Float,
    z: Float,
    seed: Int,
    octaves: Int = 4,
    lacunarity: Float = 2.05f,
    gain: Float = 0.5f
): Float {
    var amplitude = 1f
    var frequency = 1f
    var total = 0f
    var norm = 0f
    for (i in 0 until octaves) {
        total += valueNoise2D(x * frequency, z * frequency, seed + i * 101) * amplitude
        norm += amplitude
        amplitude *= gain
        frequency *= lacunarity
    }
    return total / norm
}

fun ridgedFbm2D(x: Float, z: Float, seed: Int, octaves: Int = 3): Float {
    var amplitude = 1f
    var frequency = 1f
    var total = 0f
    var norm = 0f
    for (i in 0 until octaves) {
        val n = 1f - abs(valueNoise2D(x * frequency, z * frequency, seed + i * 211))
        total += n * n * amplitude
        norm += amplitude
        amplitude *= 0.5f
        frequency *= 2.1f
    }
    return total / norm
}

fun lerpColor(c1: Int, c2: Int, t: Float): Int {
    val k = clamp(t, 0f, 1f)
    val r1 = (c1 shr 16) and 0xff
    val g1 = (c1 shr 8) and 0xff
    val b1 = c1 and 0xff
    val r2 = (c2 shr 16) and 0xff
    val g2 = (c2 shr 8) and 0xff
    val b2 = c2 and 0xff
    val r = (r1 + (r2 - r1) * k).toInt()
    val g = (g1 + (g2 - g1) * k).toInt()
    val b = (b1 + (b2 - b1) * k).toInt()
    return (r shl 16) or (g shl 8) or b
}

fun red(c: Int): Float = ((c shr 16) and 0xff) / 255f
fun green(c: Int): Float = ((c shr 8) and 0xff) / 255f
fun blue(c: Int): Float = (c and 0xff) / 255f

/** Shades a packed color by a factor (>1 brightens, <1 darkens) without clamping to white. */
fun shade(color: Int, factor: Float): Int {
    val r = clampInt((((color shr 16) and 0xff) * factor).toInt(), 0, 255)
    val g = clampInt((((color shr 8) and 0xff) * factor).toInt(), 0, 255)
    val b = clampInt(((color and 0xff) * factor).toInt(), 0, 255)
    return (r shl 16) or (g shl 8) or b
}
