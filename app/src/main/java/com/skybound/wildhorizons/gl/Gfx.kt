package com.skybound.wildhorizons.gl

import android.opengl.GLES30
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.PI

// ---------------------------------------------------------------------------
// Core GL helpers: shader programs, vertex/index buffers and a geometry builder.
// ---------------------------------------------------------------------------

class ShaderProgram(vertexSrc: String, fragmentSrc: String) {

    val program: Int

    private val locations = HashMap<String, Int>()

    init {
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertexSrc)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragmentSrc)
        program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            throw IllegalStateException("Program link failed: $log")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
    }

    private fun compile(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw IllegalStateException("Shader compile failed: $log")
        }
        return shader
    }

    fun use() {
        GLES30.glUseProgram(program)
    }

    private fun loc(name: String): Int {
        locations[name]?.let { return it }
        val l = GLES30.glGetUniformLocation(program, name)
        locations[name] = l
        return l
    }

    fun setMat4(name: String, m: FloatArray) {
        GLES30.glUniformMatrix4fv(loc(name), 1, false, m, 0)
    }

    fun setVec3(name: String, x: Float, y: Float, z: Float) {
        GLES30.glUniform3f(loc(name), x, y, z)
    }

    fun setFloat(name: String, v: Float) {
        GLES30.glUniform1f(loc(name), v)
    }

    fun setInt(name: String, v: Int) {
        GLES30.glUniform1i(loc(name), v)
    }
}

/** A static indexed mesh: position(3) normal(3) color(3) per vertex. */
class Mesh(
    private var vertices: FloatArray,
    private var indices: IntArray,
    var boundsRadius: Float = 1f
) {

    private var vbo = 0
    private var ibo = 0
    private var uploaded = false
    private var vboCapacity = 0
    private var iboCapacity = 0

    val vertexCount: Int get() = indices.size

    fun upload() {
        if (uploaded) return
        val vb = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(vertices).position(0)
        val ib = ByteBuffer.allocateDirect(indices.size * 4)
            .order(ByteOrder.nativeOrder()).asIntBuffer()
        ib.put(indices).position(0)

        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        vbo = ids[0]
        ibo = ids[1]

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vb, GLES30.GL_STATIC_DRAW
        )
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBufferData(
            GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, ib, GLES30.GL_STATIC_DRAW
        )
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        vboCapacity = vertices.size
        iboCapacity = indices.size
        uploaded = true
    }

    fun draw(program: Int, aPos: Int, aNormal: Int, aColor: Int) {
        if (!uploaded) upload()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 36, 0)
        GLES30.glEnableVertexAttribArray(aNormal)
        GLES30.glVertexAttribPointer(aNormal, 3, GLES30.GL_FLOAT, false, 36, 12)
        GLES30.glEnableVertexAttribArray(aColor)
        GLES30.glVertexAttribPointer(aColor, 3, GLES30.GL_FLOAT, false, 36, 24)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indices.size, GLES30.GL_UNSIGNED_INT, 0)

        GLES30.glDisableVertexAttribArray(aPos)
        GLES30.glDisableVertexAttribArray(aNormal)
        GLES30.glDisableVertexAttribArray(aColor)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        if (program < 0) Unit
    }

    fun release() {
        if (!uploaded) return
        GLES30.glDeleteBuffers(2, intArrayOf(vbo, ibo), 0)
        uploaded = false
        vboCapacity = 0
        iboCapacity = 0
    }
}

/** Accumulates triangles with per-vertex normals and colours, then bakes a Mesh. */
class MeshBuilder {

    private val verts = ArrayList<Float>(4096)
    private val idx = ArrayList<Int>(2048)

    private var maxRadius = 0f

    val isEmpty: Boolean get() = idx.isEmpty()

    fun vertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        color: Int
    ): Int {
        verts.add(x); verts.add(y); verts.add(z)
        verts.add(nx); verts.add(ny); verts.add(nz)
        verts.add(red(color)); verts.add(green(color)); verts.add(blue(color))
        val r = sqrt(x * x + y * y + z * z)
        if (r > maxRadius) maxRadius = r
        return verts.size / 9 - 1
    }

    fun triangle(
        p0: FloatArray, p1: FloatArray, p2: FloatArray,
        color: Int, normal: FloatArray? = null
    ) {
        val n = normal ?: faceNormal(p0, p1, p2)
        val a = vertex(p0[0], p0[1], p0[2], n[0], n[1], n[2], color)
        val b = vertex(p1[0], p1[1], p1[2], n[0], n[1], n[2], color)
        val c = vertex(p2[0], p2[1], p2[2], n[0], n[1], n[2], color)
        idx.add(a); idx.add(b); idx.add(c)
    }

    fun quad(
        p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray,
        color: Int, normal: FloatArray? = null
    ) {
        val n = normal ?: faceNormal(p0, p1, p2)
        triangle(p0, p1, p2, color, n)
        triangle(p0, p2, p3, color, n)
    }

    /** Adds a triangle against vertices already emitted with [vertex]. */
    fun addIndexedTriangle(a: Int, b: Int, c: Int) {
        idx.add(a); idx.add(b); idx.add(c)
    }

    /** Axis-aligned box with slightly different top colour for readability. */
    fun box(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        color: Int, topColor: Int = shade(color, 1.12f)
    ) {
        val x0 = cx - sx; val x1 = cx + sx
        val y0 = cy - sy; val y1 = cy + sy
        val z0 = cz - sz; val z1 = cz + sz

        val a = floatArrayOf(x0, y0, z0)
        val b = floatArrayOf(x1, y0, z0)
        val c = floatArrayOf(x1, y0, z1)
        val d = floatArrayOf(x0, y0, z1)
        val e = floatArrayOf(x0, y1, z0)
        val f = floatArrayOf(x1, y1, z0)
        val g = floatArrayOf(x1, y1, z1)
        val h = floatArrayOf(x0, y1, z1)

        quad(e, h, g, f, topColor, floatArrayOf(0f, 1f, 0f))
        quad(a, b, c, d, shade(color, 0.82f), floatArrayOf(0f, -1f, 0f))
        quad(d, c, g, h, shade(color, 0.94f), floatArrayOf(0f, 0f, 1f))
        quad(b, a, e, f, shade(color, 0.9f), floatArrayOf(0f, 0f, -1f))
        quad(c, b, f, g, shade(color, 1.02f), floatArrayOf(1f, 0f, 0f))
        quad(a, d, h, e, shade(color, 0.86f), floatArrayOf(-1f, 0f, 0f))
    }

    /** Flat-shaded cone: base ring at (cx, y0, cz), apex at (cx, y0 + height, cz). */
    fun cone(
        cx: Float, y0: Float, cz: Float,
        radius: Float, height: Float,
        color: Int, segments: Int = 7
    ) {
        val apex = floatArrayOf(cx, y0 + height, cz)
        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * 2f * PI.toFloat()
            val a1 = ((i + 1f) / segments) * 2f * PI.toFloat()
            val p0 = floatArrayOf(cx + cos(a0) * radius, y0, cz + sin(a0) * radius)
            val p1 = floatArrayOf(cx + cos(a1) * radius, y0, cz + sin(a1) * radius)
            triangle(p0, p1, apex, color)
            triangle(
                floatArrayOf(cx, y0, cz), p0, p1,
                shade(color, 0.8f)
            )
        }
    }

    /** Low-poly ellipsoid used for bird bodies, fruit and rocks. */
    fun sphere(
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        color: Int, rings: Int = 5, segments: Int = 8
    ) {
        for (r in 0 until rings) {
            val t0 = (r.toFloat() / rings) * PI.toFloat()
            val t1 = ((r + 1f) / rings) * PI.toFloat()
            for (s in 0 until segments) {
                val p0 = (s.toFloat() / segments) * 2f * PI.toFloat()
                val p1 = ((s + 1f) / segments) * 2f * PI.toFloat()
                val a = floatArrayOf(
                    cx + sin(t0) * cos(p0) * rx, cy + cos(t0) * ry, cz + sin(t0) * sin(p0) * rz
                )
                val b = floatArrayOf(
                    cx + sin(t0) * cos(p1) * rx, cy + cos(t0) * ry, cz + sin(t0) * sin(p1) * rz
                )
                val c = floatArrayOf(
                    cx + sin(t1) * cos(p1) * rx, cy + cos(t1) * ry, cz + sin(t1) * sin(p1) * rz
                )
                val d = floatArrayOf(
                    cx + sin(t1) * cos(p0) * rx, cy + cos(t1) * ry, cz + sin(t1) * sin(p0) * rz
                )
                val tone = shade(color, 0.82f + 0.22f * (r.toFloat() / rings))
                quad(a, b, c, d, tone)
            }
        }
    }

    fun build(program: Int): Mesh {
        val mesh = Mesh(verts.toFloatArray(), idx.toIntArray(), maxRadius)
        mesh.upload()
        if (program < 0) Unit
        return mesh
    }

    private fun faceNormal(a: FloatArray, b: FloatArray, c: FloatArray): FloatArray {
        val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
        val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len < 0.00001f) return floatArrayOf(0f, 1f, 0f)
        nx /= len; ny /= len; nz /= len
        return floatArrayOf(nx, ny, nz)
    }
}

// ---------------------------------------------------------------------------
// Colour helpers
// ---------------------------------------------------------------------------

fun red(c: Int): Float = ((c shr 16) and 0xff) / 255f
fun green(c: Int): Float = ((c shr 8) and 0xff) / 255f
fun blue(c: Int): Float = (c and 0xff) / 255f

fun shade(color: Int, factor: Float): Int {
    val r = (((color shr 16) and 0xff) * factor).toInt().coerceIn(0, 255)
    val g = (((color shr 8) and 0xff) * factor).toInt().coerceIn(0, 255)
    val b = ((color and 0xff) * factor).toInt().coerceIn(0, 255)
    return (r shl 16) or (g shl 8) or b
}

fun mixColor(c1: Int, c2: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    val r = (((c1 shr 16) and 0xff) + (((c2 shr 16) and 0xff) - ((c1 shr 16) and 0xff)) * k).toInt()
    val g = (((c1 shr 8) and 0xff) + (((c2 shr 8) and 0xff) - ((c1 shr 8) and 0xff)) * k).toInt()
    val b = ((c1 and 0xff) + ((c2 and 0xff) - (c1 and 0xff)) * k).toInt()
    return (r shl 16) or (g shl 8) or b
}

// ---------------------------------------------------------------------------
// Matrix scratch helpers (Android's Matrix class, laid out column-major)
// ---------------------------------------------------------------------------

object Mat {
    fun identity(): FloatArray {
        val m = FloatArray(16)
        Matrix.setIdentityM(m, 0)
        return m
    }

    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(16)
        Matrix.multiplyMM(out, 0, a, 0, b, 0)
        return out
    }

    fun translate(tx: Float, ty: Float, tz: Float): FloatArray {
        val m = FloatArray(16)
        Matrix.setIdentityM(m, 0)
        Matrix.translateM(m, 0, tx, ty, tz)
        return m
    }

    fun rotate(angleRad: Float, ax: Float, ay: Float, az: Float): FloatArray {
        val m = FloatArray(16)
        Matrix.setIdentityM(m, 0)
        Matrix.rotateM(m, 0, angleRad * 180f / PI.toFloat(), ax, ay, az)
        return m
    }

    fun scale(sx: Float, sy: Float, sz: Float): FloatArray {
        val m = FloatArray(16)
        Matrix.setIdentityM(m, 0)
        Matrix.scaleM(m, 0, sx, sy, sz)
        return m
    }

    /** Euler YXZ transform used for birds and predators. */
    fun pose(x: Float, y: Float, z: Float, yaw: Float, pitch: Float, roll: Float): FloatArray {
        val m = FloatArray(16)
        Matrix.setIdentityM(m, 0)
        Matrix.translateM(m, 0, x, y, z)
        Matrix.rotateM(m, 0, yaw * 180f / PI.toFloat(), 0f, 1f, 0f)
        Matrix.rotateM(m, 0, pitch * 180f / PI.toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(m, 0, roll * 180f / PI.toFloat(), 0f, 0f, 1f)
        return m
    }

    fun transformPoint(m: FloatArray, x: Float, y: Float, z: Float): FloatArray {
        val out = FloatArray(4)
        Matrix.multiplyMV(out, 0, m, 0, floatArrayOf(x, y, z, 1f), 0)
        return out
    }
}

// ---------------------------------------------------------------------------
// GPU particle pool: CPU-billboarded additive quads with a single dynamic buffer
// ---------------------------------------------------------------------------

class ParticleSystem(private val capacity: Int = 640) {

    private val data = FloatArray(capacity * 6 * 9)   // 6 verts per billboard quad
    private val px = FloatArray(capacity)
    private val py = FloatArray(capacity)
    private val pz = FloatArray(capacity)
    private val vx = FloatArray(capacity)
    private val vy = FloatArray(capacity)
    private val vz = FloatArray(capacity)
    private val life = FloatArray(capacity)
    private val maxLife = FloatArray(capacity)
    private val size = FloatArray(capacity)
    private val color = IntArray(capacity)
    private val drag = FloatArray(capacity)
    private val gravity = FloatArray(capacity)

    private var next = 0

    private var vbo = 0
    private var buffer: FloatBuffer? = null

    fun spawn(
        x: Float, y: Float, z: Float,
        colorHex: Int, count: Int, speed: Float,
        lifeSec: Float = 0.9f, size: Float = 0.45f, dragK: Float = 1.8f, gravityK: Float = -3.2f
    ) {
        val rng = Rng((System.nanoTime() and 0xffff).toInt())
        for (i in 0 until count) {
            val i0 = next
            next = (next + 1) % capacity
            val theta = rng.next() * 2f * PI.toFloat()
            val phi = (rng.next() - 0.5f) * PI.toFloat()
            px[i0] = x; py[i0] = y; pz[i0] = z
            vx[i0] = cos(theta) * cos(phi) * speed * (0.4f + rng.next() * 0.9f)
            vy[i0] = sin(phi) * speed * (0.4f + rng.next() * 0.9f)
            vz[i0] = sin(theta) * cos(phi) * speed * (0.4f + rng.next() * 0.9f)
            life[i0] = lifeSec * (0.6f + rng.next() * 0.7f)
            maxLife[i0] = life[i0]
            this.size[i0] = size * (0.6f + rng.next() * 0.9f)
            color[i0] = colorHex
            drag[i0] = dragK
            gravity[i0] = gravityK
        }
    }

    fun update(dt: Float) {
        for (i in 0 until capacity) {
            if (life[i] <= 0f) continue
            life[i] -= dt
            val d = 1f - drag[i] * dt
            vx[i] *= d; vz[i] *= d
            vy[i] = vy[i] * d + gravity[i] * dt
            px[i] += vx[i] * dt
            py[i] += vy[i] * dt
            pz[i] += vz[i] * dt
        }
    }

    /** Single particle with an explicit world velocity (rain, snow, embers, sparks). */
    fun spawnStream(
        x: Float, y: Float, z: Float,
        vx0: Float, vy0: Float, vz0: Float,
        colorHex: Int, lifeSec: Float, size0: Float, gravityK: Float = 0f
    ) {
        val i0 = next
        next = (next + 1) % capacity
        px[i0] = x; py[i0] = y; pz[i0] = z
        vx[i0] = vx0; vy[i0] = vy0; vz[i0] = vz0
        life[i0] = lifeSec; maxLife[i0] = lifeSec
        size[i0] = size0
        color[i0] = colorHex
        drag[i0] = 0.25f
        gravity[i0] = gravityK
    }

    fun clear() {
        for (i in 0 until capacity) life[i] = 0f
    }

    /** Rebuilds the billboard vertex stream around the camera's view basis. */
    fun buildVertexData(
        camRightX: Float, camRightY: Float, camRightZ: Float,
        camUpX: Float, camUpY: Float, camUpZ: Float
    ) {
        var o = 0
        for (i in 0 until capacity) {
            if (life[i] <= 0f) continue
            val t = (life[i] / maxLife[i]).coerceIn(0f, 1f)
            val s = size[i] * (0.35f + t * 0.9f)
            val cx = px[i]; val cy = py[i]; val cz = pz[i]
            val rx = camRightX * s; val ry = camRightY * s; val rz = camRightZ * s
            val ux = camUpX * s; val uy = camUpY * s; val uz = camUpZ * s

            val r = red(color[i]); val g = green(color[i]); val b = blue(color[i])
            val fade = t

            // two triangles, all sharing colour and a face normal towards the camera
            val nx = camUpY * camRightZ - camUpZ * camRightY
            val ny = camUpZ * camRightX - camUpX * camRightZ
            val nz = camUpX * camRightY - camUpY * camRightX

            fun v(x: Float, y: Float, z: Float, alpha: Float) {
                data[o++] = x; data[o++] = y; data[o++] = z
                data[o++] = nx; data[o++] = ny; data[o++] = nz
                data[o++] = r * alpha; data[o++] = g * alpha; data[o++] = b * alpha
            }

            v(cx - rx - ux, cy - ry - uy, cz - rz - uz, fade)
            v(cx + rx - ux, cy + ry - uy, cz + rz - uz, fade)
            v(cx + rx + ux, cy + ry + uy, cz + rz + uz, fade)
            v(cx - rx - ux, cy - ry - uy, cz - rz - uz, fade)
            v(cx + rx + ux, cy + ry + uy, cz + rz + uz, fade)
            v(cx - rx + ux, cy - ry + uy, cz - rz + uz, fade)
        }
        // zero the tail of the buffer so stale particles are not drawn
        while (o < data.size) data[o++] = 0f
    }

    fun draw(program: Int, aPos: Int, aNormal: Int, aColor: Int, vertexCountHint: Int) {
        if (vbo == 0) {
            val ids = IntArray(1)
            GLES30.glGenBuffers(1, ids, 0)
            vbo = ids[0]
            buffer = ByteBuffer.allocateDirect(data.size * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer()
        }
        val fb = buffer ?: return
        fb.clear()
        fb.put(data)
        fb.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, fb, GLES30.GL_DYNAMIC_DRAW)

        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 36, 0)
        GLES30.glEnableVertexAttribArray(aNormal)
        GLES30.glVertexAttribPointer(aNormal, 3, GLES30.GL_FLOAT, false, 36, 12)
        GLES30.glEnableVertexAttribArray(aColor)
        GLES30.glVertexAttribPointer(aColor, 3, GLES30.GL_FLOAT, false, 36, 24)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, capacity * 6)

        GLES30.glDisableVertexAttribArray(aPos)
        GLES30.glDisableVertexAttribArray(aNormal)
        GLES30.glDisableVertexAttribArray(aColor)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        if (vertexCountHint < 0) Unit
    }

    fun release() {
        if (vbo != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
            vbo = 0
        }
    }
}

private class Rng(seed: Int) {
    private var a = seed
    fun next(): Float {
        a += 0x6D2B79F5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0f
    }
}

fun absF(v: Float) = abs(v)
fun bufOf(size: Int): FloatBuffer =
    ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

fun intBufOf(size: Int): IntBuffer =
    ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
