package com.skybound.wildhorizons.gl

import android.opengl.GLES30
import android.opengl.Matrix
import com.skybound.wildhorizons.core.BiomeBlend
import com.skybound.wildhorizons.core.DayNightState
import com.skybound.wildhorizons.core.Weather
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI

// ---------------------------------------------------------------------------
// Dynamic sky dome: gradient, sun/moon disc, drifting clouds, stars and weather
// tinting — a native port of SkyAndWeatherRenderer's atmosphere.
// ---------------------------------------------------------------------------

private const val SKY_VERTEX = """#version 300 es
in vec2 aPos;
uniform mat4 uInvViewProj;
uniform vec3 uCamPos;
out vec3 vDir;
void main() {
    vec4 far = uInvViewProj * vec4(aPos, 1.0, 1.0);
    vec3 world = far.xyz / far.w;
    vDir = normalize(world - uCamPos);
    gl_Position = vec4(aPos, 0.9999, 1.0);
}
"""

private const val SKY_FRAGMENT = """#version 300 es
precision highp float;
in vec3 vDir;
uniform vec3 uTop;
uniform vec3 uHorizon;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uTint;
uniform float uNight;
uniform float uTime;
uniform float uStorm;
out vec4 fragColor;

float hash(vec3 p) {
    return fract(sin(dot(p, vec3(127.1, 311.7, 74.7))) * 43758.5453);
}

void main() {
    vec3 dir = normalize(vDir);
    float h = clamp(dir.y * 1.35, -0.3, 1.0);
    vec3 sky = mix(uHorizon, uTop, smoothstep(0.0, 0.72, h));

    float sd = max(dot(dir, normalize(uSunDir)), 0.0);
    sky += uSunColor * pow(sd, 260.0) * 1.9;
    sky += uSunColor * pow(sd, 8.0) * 0.3;

    vec2 cuv = dir.xz / max(0.1, abs(dir.y) + 0.16);
    float c1 = sin(cuv.x * 1.7 + uTime * 0.035) * 0.5 + 0.5;
    float c2 = sin(cuv.y * 1.25 - uTime * 0.022) * 0.5 + 0.5;
    float cloud = smoothstep(0.42, 0.96, c1 * c2 + uStorm * 0.25);
    cloud *= smoothstep(0.0, 0.32, dir.y);
    sky = mix(sky, uTint * (1.02 + uStorm * 0.12), cloud * 0.6);

    if (uNight > 0.5) {
        float s = hash(floor(dir * 210.0));
        float star = step(0.9977, s);
        sky += vec3(star) * smoothstep(-0.05, 0.45, dir.y) * 0.9;
    }

    sky = mix(sky, uHorizon, smoothstep(0.08, -0.3, dir.y));
    fragColor = vec4(sky, 1.0);
}
"""

class SkyRenderer {

    private val program = ShaderProgram(SKY_VERTEX, SKY_FRAGMENT)
    private val aPos = GLES30.glGetAttribLocation(program.program, "aPos")

    private var vbo = 0

    private val viewProj = FloatArray(16)
    private val invViewProj = FloatArray(16)

    var sunDirection = floatArrayOf(0.3f, 0.75f, 0.3f)
        private set
    var sunColor: Int = 0xfff3d6
        private set
    var skyTop: Int = 0x265c96
        private set
    var skyHorizon: Int = 0x9ec9e2
        private set
    var fogColor: Int = 0xa6cede
        private set
    var fogDensity: Float = 0.0014f
        private set

    private var time = 0f

    init {
        val quad = floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)
        val fb = bufOf(6)
        fb.put(quad).position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, fb, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun update(
        dt: Float,
        blend: BiomeBlend,
        dayNight: DayNightState,
        weather: Weather,
        cameraX: Float,
        cameraY: Float,
        cameraZ: Float,
        view: FloatArray,
        projection: FloatArray
    ) {
        time += dt
        Matrix.multiplyMM(viewProj, 0, projection, 0, view, 0)
        Matrix.invertM(invViewProj, 0, viewProj, 0)

        val elevation = dayNight.sunElevation
        val azimuth = dayNight.sunAzimuth
        sunDirection = floatArrayOf(
            cos(azimuth) * cos(elevation),
            sin(elevation).coerceAtLeast(-0.5f),
            sin(azimuth) * cos(elevation)
        )

        sunColor = mixColor(blend.sun, dayNight.skyTint, 0.35f)
        skyTop = mixColor(blend.skyTop, dayNight.skyTint, 0.2f)
        skyHorizon = mixColor(blend.skyHorizon, dayNight.skyTint, 0.28f)

        val weatherFog = when (weather) {
            Weather.SANDSTORM -> 1.9f
            Weather.RAIN -> 1.45f
            Weather.SNOW -> 1.35f
            Weather.EMBERS -> 1.5f
            Weather.WIND_GUSTS -> 1.15f
            Weather.CLEAR -> 1f
        }
        fogDensity = blend.fogDensity * weatherFog
        fogColor = when (weather) {
            Weather.SANDSTORM -> mixColor(blend.fog, 0xd8b078, 0.6f)
            Weather.SNOW -> mixColor(blend.fog, 0xe8f2fb, 0.45f)
            Weather.EMBERS -> mixColor(blend.fog, 0x8a4030, 0.4f)
            else -> blend.fog
        }

        if (cameraX.isNaN() || cameraY.isNaN() || cameraZ.isNaN()) return
    }

    fun draw(cameraX: Float, cameraY: Float, cameraZ: Float, night: Boolean, storm: Boolean) {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        program.use()
        program.setMat4("uInvViewProj", invViewProj)
        program.setVec3("uCamPos", cameraX, cameraY, cameraZ)
        program.setVec3("uTop", red(skyTop), green(skyTop), blue(skyTop))
        program.setVec3("uHorizon", red(skyHorizon), green(skyHorizon), blue(skyHorizon))
        program.setVec3(
            "uSunDir", sunDirection[0], sunDirection[1], sunDirection[2]
        )
        program.setVec3("uSunColor", red(sunColor), green(sunColor), blue(sunColor))
        program.setVec3("uTint", red(fogColor), green(fogColor), blue(fogColor))
        program.setFloat("uNight", if (night) 1f else 0f)
        program.setFloat("uTime", time)
        program.setFloat("uStorm", if (storm) 1f else 0f)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glDisableVertexAttribArray(aPos)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    /** Sky-light direction used by the scene shader. */
    fun lightDirection(): FloatArray {
        val d = sunDirection
        val len = kotlin.math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        if (len < 0.0001f) return floatArrayOf(0f, 1f, 0f)
        return floatArrayOf(d[0] / len, (d[1] / len).coerceAtLeast(0.25f), d[2] / len)
    }

    fun ambient(): Float = 0.55f

    fun release() {
        if (vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        vbo = 0
    }

    fun theta(): Float = time % (2f * PI.toFloat())
}
