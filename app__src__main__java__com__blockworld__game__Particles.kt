package com.blockworld.game

/**
 * Small pieces that fly out: chips of a texture (a broken block, a hit creature) and coloured sparks
 * (a weapon hitting something). Render thread only.
 */
class Particles {
    private val max = 220
    /** Size in texels of the piece of a tile that one chip shows (6 of 32 before, now scaled with the tile size). */
    private val chip = Atlas.T * 3 / 16
    private val px = FloatArray(max)
    private val py = FloatArray(max)
    private val pz = FloatArray(max)
    private val vx = FloatArray(max)
    private val vy = FloatArray(max)
    private val vz = FloatArray(max)
    private val ttl = FloatArray(max)
    private val sz = FloatArray(max)
    private val tu = IntArray(max)
    private val tv = IntArray(max)
    /** Tint of each piece (128 = normal colour, 255 = twice as bright). */
    private val cr = IntArray(max)
    private val cg = IntArray(max)
    private val cb = IntArray(max)
    private var n = 0
    private val rnd = java.util.Random()

    val count: Int get() = n

    fun burst(x: Int, y: Int, z: Int, block: Int) {
        burstTile(x + 0.5f, y + 0.5f, z + 0.5f, 1.0f, Blk.tile(block, 2), 16)
    }

    /** Chips of any texture tile, spread around a point (creatures use this when they are hit). */
    fun burstTile(x: Float, y: Float, z: Float, spread: Float, tile: Int, count: Int) {
        for (k in 0 until count) {
            spawn(
                x + (rnd.nextFloat() - 0.5f) * spread,
                y + (rnd.nextFloat() - 0.5f) * spread,
                z + (rnd.nextFloat() - 0.5f) * spread,
                (rnd.nextFloat() - 0.5f) * 3.5f,
                rnd.nextFloat() * 3.5f + 0.5f,
                (rnd.nextFloat() - 0.5f) * 3.5f,
                tile, 128, 128, 128,
                0.04f + rnd.nextFloat() * 0.05f,
                0.5f + rnd.nextFloat() * 0.6f
            )
        }
    }

    /** Coloured sparks (tint r, g, b) of a texture tile, thrown in every direction at about speed. */
    fun burstFx(x: Float, y: Float, z: Float, tile: Int, count: Int, r: Int, g: Int, b: Int, speed: Float, life: Float) {
        for (k in 0 until count) {
            spawn(
                x, y, z,
                (rnd.nextFloat() - 0.5f) * 2f * speed,
                (rnd.nextFloat() * 0.8f + 0.2f) * speed,
                (rnd.nextFloat() - 0.5f) * 2f * speed,
                tile, r, g, b,
                0.03f + rnd.nextFloat() * 0.03f,
                life * (0.6f + rnd.nextFloat() * 0.6f)
            )
        }
    }

    /** A ring of sparks lying on the ground around a point: the shock of a heavy blow. */
    fun burstRing(x: Float, y: Float, z: Float, tile: Int, count: Int, r: Int, g: Int, b: Int, speed: Float) {
        for (k in 0 until count) {
            val a = 6.2831853f * k / count
            val cs = Math.cos(a.toDouble()).toFloat()
            val sn = Math.sin(a.toDouble()).toFloat()
            spawn(x + cs * 0.35f, y, z + sn * 0.35f, cs * speed, 1.2f, sn * speed, tile, r, g, b, 0.035f, 0.35f)
        }
    }

    private fun spawn(
        x: Float, y: Float, z: Float,
        dx: Float, dy: Float, dz: Float,
        tile: Int, r: Int, g: Int, b: Int,
        s0: Float, l0: Float
    ) {
        if (n >= max) return
        val i = n++
        px[i] = x
        py[i] = y
        pz[i] = z
        vx[i] = dx
        vy[i] = dy
        vz[i] = dz
        ttl[i] = l0
        sz[i] = s0
        tu[i] = (tile and Atlas.MASK) * Atlas.T + rnd.nextInt(Atlas.T - chip)
        tv[i] = (tile shr Atlas.SHIFT) * Atlas.T + rnd.nextInt(Atlas.T - chip)
        cr[i] = r
        cg[i] = g
        cb[i] = b
    }

    fun update(dt: Float, world: World) {
        var i = 0
        while (i < n) {
            ttl[i] -= dt
            if (ttl[i] <= 0f) {
                n--
                px[i] = px[n]; py[i] = py[n]; pz[i] = pz[n]
                vx[i] = vx[n]; vy[i] = vy[n]; vz[i] = vz[n]
                ttl[i] = ttl[n]; sz[i] = sz[n]
                tu[i] = tu[n]; tv[i] = tv[n]
                cr[i] = cr[n]; cg[i] = cg[n]; cb[i] = cb[n]
                continue
            }
            vy[i] -= 18f * dt
            val nx = px[i] + vx[i] * dt
            val ny = py[i] + vy[i] * dt
            val nz = pz[i] + vz[i] * dt
            if (Blk.solid(world.get(floorF(nx), floorF(ny), floorF(nz)))) {
                vx[i] *= 0.5f
                vz[i] *= 0.5f
                vy[i] = if (vy[i] < -1f) -vy[i] * 0.25f else 0f
            } else {
                px[i] = nx
                py[i] = ny
                pz[i] = nz
            }
            i++
        }
    }

    /** Adds camera facing quads to buf. Positions are relative to (ox, 0, oz). */
    fun build(buf: VertexBuf, world: World, ox: Int, oz: Int, yaw: Float) {
        val rx = Math.cos(yaw.toDouble()).toFloat()
        val rz = Math.sin(yaw.toDouble()).toFloat()
        val uvs = 65535f / Atlas.SIZE
        for (i in 0 until n) {
            val l = world.lightAt(floorF(px[i]), floorF(py[i]), floorF(pz[i]))
            val sky = (l shr 4) * 17
            val bl = (l and 15) * 17
            val s = sz[i]
            val cx = px[i] - ox
            val cz = pz[i] - oz
            val cy = py[i]
            val u0 = ((tu[i] + 0.05f) * uvs + 0.5f).toInt()
            val u1 = ((tu[i] + chip - 0.05f) * uvs + 0.5f).toInt()
            val v0 = ((tv[i] + 0.05f) * uvs + 0.5f).toInt()
            val v1 = ((tv[i] + chip - 0.05f) * uvs + 0.5f).toInt()
            // corners: bottom-left, top-left, top-right, bottom-right
            val ax = Math.round((cx - rx * s) * 16f)
            val az = Math.round((cz - rz * s) * 16f)
            val bx = Math.round((cx + rx * s) * 16f)
            val bz = Math.round((cz + rz * s) * 16f)
            val yb = Math.round((cy - s) * 16f)
            val yt = Math.round((cy + s) * 16f)
            val tr = cr[i]
            val tg = cg[i]
            val tb = cb[i]
            buf.vertex(ax, yb, az, u0, v1, tr, tg, tb, 255, sky, bl, 255, 0)
            buf.vertex(ax, yt, az, u0, v0, tr, tg, tb, 255, sky, bl, 255, 0)
            buf.vertex(bx, yt, bz, u1, v0, tr, tg, tb, 255, sky, bl, 255, 0)
            buf.vertex(ax, yb, az, u0, v1, tr, tg, tb, 255, sky, bl, 255, 0)
            buf.vertex(bx, yt, bz, u1, v0, tr, tg, tb, 255, sky, bl, 255, 0)
            buf.vertex(bx, yb, bz, u1, v1, tr, tg, tb, 255, sky, bl, 255, 0)
        }
    }
}
