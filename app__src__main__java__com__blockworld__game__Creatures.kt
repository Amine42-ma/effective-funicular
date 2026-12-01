package com.blockworld.game

import java.util.Random

/** Texture tiles of the player in the atlas (made together with assets/atlas.png). The animal tiles 64-126 are empty now. */
object Tiles {
    private val MAP = hashMapOf<String, Int>(
        "PLAYER_SKIN" to 127,
        "PLAYER_FACE" to 128,
        "PLAYER_HAIR" to 129,
        "PLAYER_TORSO_FRONT" to 130,
        "PLAYER_TORSO_BACK" to 131,
        "PLAYER_TORSO_SIDE" to 132,
        "PLAYER_SLEEVE" to 133,
        "PLAYER_HAND" to 134,
        "PLAYER_BELT" to 135,
        "PLAYER_PANTS" to 136,
        "PLAYER_BOOTS" to 137,
        "PLAYER_HAT" to 138,
        "PLAYER_HAT_BAND" to 139,
        "PLAYER_BACKPACK" to 140,
        "PLAYER_STRAP" to 141
    )

    fun id(name: String): Int {
        val v = MAP[name]
        return v ?: 0
    }
}

/**
 * One box of a creature's body. Sizes are stored as half sizes. A part may swing around a pivot:
 * legs and heads turn around the X axis, tails and necks around the Y axis, wings around the Z axis.
 */
class Part(
    val kind: Int,
    val cx: Float, val cy: Float, val cz: Float,
    val hx: Float, val hy: Float, val hz: Float,
    val front: Int, val other: Int,
    val amp: Float, val phase: Float,
    val pvx: Float, val pvy: Float, val pvz: Float
) {
    companion object {
        const val NONE = 0
        const val LEG = 1
        const val SWAY = 2
        const val BOB = 3
        const val FLAP = 4
        const val JAW = 5
    }
}

/** A kind of creature: size, speed, behaviour and the boxes of its body. */
class EType(
    val id: Int,
    val key: String,
    val name: String,
    val w: Float,
    val h: Float,
    val hp: Float,
    val walk: Float,
    val run: Float,
    val mode: Int,
    val dmg: Float,
    val reach: Float,
    val cooldown: Float,
    val aggro: Float,
    val step: Int,
    val hop: Float,
    val weight: Int,
    val group: Int,
    val maxCount: Int,
    val habitat: Int,
    val voice: Int,
    val parts: Array<Part>
) {
    /** The tile used for the chips that fly out when the creature is hit. */
    val skinTile: Int
        get() = if (parts.isNotEmpty()) parts[0].other else 0
}

/** One living creature. */
class Entity(val type: EType, var x: Double, var y: Double, var z: Double) {
    var vx = 0.0
    var vy = 0.0
    var vz = 0.0
    var yaw = 0f
    var targetYaw = 0f
    var hp = type.hp
    var onGround = false
    var inWater = false
    var hurt = 0f
    var anger = 0f
    var flee = 0f
    var stateT = 0f
    var walkNow = false
    var walk = 0f
    var move = 0f
    var life = 0f
    var atkCd = 0f
    var jaw = 0f
    var flap = 0f
    var voiceT = 4f
    var cruiseY = 0.0
    var hover = 0f
    var retreat = 0f
    var checkT = 0f
    var scale = 1f
    var tint = 128
    var dead = false
    /** Seconds since the creature died. A dead dinosaur falls over for [Creatures.DEATH_TIME] seconds, then is removed. */
    var deadT = 0f
    /** Seconds since the bite animation began (negative: not attacking). Used by the mesh dinosaurs. */
    var atkT = -1f
    /** World light at the body, packed as (sky shl 4) or block; set when the creature is drawn with a mesh. */
    var lit = 0
}

/** What the creatures need from the game. */
interface CreatureHost {
    fun hurtPlayer(amount: Float, fromX: Double, fromZ: Double)
    fun creatureKilled(e: Entity)
    fun burst(x: Float, y: Float, z: Float, tile: Int, count: Int)
}

/** The creature models and the creature table, written as text and read once at start. */
object CreatureData {
    private const val MODELS = """
@TRIC
none 0 1.3 0 2.0 1.4 4.4 PLAYER_SKIN -
none 0 1.9 -1.9 1.4 1.4 1.2 PLAYER_SKIN -
@ANKY
none 0 1.1 0 1.8 1.2 4.4 PLAYER_SKIN -
none 0 1.2 -1.9 1.4 1.2 1.1 PLAYER_SKIN -
@RAPTOR
none 0 0.8 0 0.9 0.8 1.6 PLAYER_SKIN -
none 0 1.0 -0.9 0.8 0.6 0.9 PLAYER_SKIN -
@SPINO
none 0 1.8 0 1.8 2.2 4.6 PLAYER_SKIN -
none 0 3.4 -0.6 1.2 1.0 2.0 PLAYER_SKIN -
@BRACH
none 0 2.0 0 1.6 1.4 4.0 PLAYER_SKIN -
none 0 4.0 -3.2 1.0 1.2 1.2 PLAYER_SKIN -
@TREX
none 0 1.8 0 2.0 1.8 3.6 PLAYER_SKIN -
none 0 2.4 -2.0 1.4 1.2 1.2 PLAYER_SKIN -
@ALLO
none 0 1.3 0 1.2 1.2 2.6 PLAYER_SKIN -
none 0 1.9 -1.8 1.0 0.9 1.0 PLAYER_SKIN -
@CERAT
none 0 0.9 0 1.0 0.9 1.8 PLAYER_SKIN -
none 0 1.2 -1.5 0.8 0.6 0.8 PLAYER_SKIN -
@STEGO
none 0 1.3 0 1.4 1.2 2.8 PLAYER_SKIN -
none 0 1.6 -2.2 0.9 0.8 0.9 PLAYER_SKIN -
"""

    private const val TYPES = """
# key name w h hp walk run mode dmg reach cooldown aggro step hop weight group maxCount habitat voice
TRIC ترايسيراتوبس 2.0 2.8 40 1.0 3.0 2 4 1.6 1.6 0 1 0 3 1 6 7 0
ANKY أنكيلوصور 1.8 2.3 50 0.8 2.2 2 3 1.5 2.0 0 1 0 3 1 6 11 0
RAPTOR فيلوسيرابتور 0.9 1.7 18 2.0 5.5 3 3 1.0 0.9 9 1 0.45 4 3 6 7 0
SPINO سبينوصور 1.8 4.0 60 1.2 3.5 3 6 1.8 1.8 12 1 0 1 1 2 36 0
BRACH براكيوصور 2.4 5.2 150 0.8 2.0 0 0 0.5 9 0 1 0 2 1 3 35 0
TREX تيرانوصور 2.2 3.4 120 1.6 5.0 3 8 2.4 1.6 14 2 0 1 1 2 11 0
ALLO ثيروبود_مجهول 1.4 2.6 45 1.5 4.5 3 5 1.8 1.4 10 1 0 2 1 3 11 0
CERAT سيراتوصور 1.2 1.6 40 1.4 4.0 3 4 1.6 1.2 8 1 0.3 2 2 4 7 0
STEGO ستيغوصور 1.6 2.4 70 0.9 2.6 2 5 1.6 2.0 0 1 0 2 1 4 3 0
"""

    private val models = HashMap<String, ArrayList<Part>>()
    val types: Array<EType>

    init {
        parseModels()
        types = parseTypes()
    }

    private fun parseModels() {
        val ws = Regex("\\s+")
        var cur: ArrayList<Part>? = null
        for (raw in MODELS.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("@")) {
                val l = ArrayList<Part>()
                models[line.substring(1).trim()] = l
                cur = l
                continue
            }
            val list = cur ?: continue
            try {
                val t = line.split(ws)
                val n = t.size
                val kind = when (t[0]) {
                    "leg" -> Part.LEG
                    "sway" -> Part.SWAY
                    "bob" -> Part.BOB
                    "flap" -> Part.FLAP
                    "jaw" -> Part.JAW
                    else -> Part.NONE
                }
                val cx = t[1].toFloat()
                val cy = t[2].toFloat()
                val cz = t[3].toFloat()
                val sx = t[4].toFloat()
                val sy = t[5].toFloat()
                val sz = t[6].toFloat()
                val tile = Tiles.id(t[7])
                val front = if (t[8] == "-") tile else Tiles.id(t[8])
                val amp = if (n >= 11) t[9].toFloat() else 0f
                val ph = if (n >= 11) t[10].toFloat() else 0f
                var pvx = cx
                var pvy = if (kind == Part.LEG) cy + sy * 0.5f else cy
                var pvz = cz
                if (n >= 14) {
                    pvx = t[11].toFloat()
                    pvy = t[12].toFloat()
                    pvz = t[13].toFloat()
                }
                list.add(Part(kind, cx, cy, cz, sx * 0.5f, sy * 0.5f, sz * 0.5f, front, tile, amp, ph, pvx, pvy, pvz))
            } catch (e: Exception) {
                android.util.Log.e("BlockWorld", "bad model line: " + line)
            }
        }
    }

    private fun parseTypes(): Array<EType> {
        val ws = Regex("\\s+")
        val out = ArrayList<EType>()
        for (raw in TYPES.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            try {
                val t = line.split(ws)
                val parts = models[t[0]] ?: continue
                out.add(
                    EType(
                        out.size, t[0], t[1].replace('_', ' '),
                        t[2].toFloat(), t[3].toFloat(), t[4].toFloat(), t[5].toFloat(), t[6].toFloat(),
                        t[7].toInt(), t[8].toFloat(), t[9].toFloat(), t[10].toFloat(), t[11].toFloat(),
                        t[12].toInt(), t[13].toFloat(), t[14].toInt(), t[15].toInt(), t[16].toInt(),
                        t[17].toInt(), t[18].toInt(), parts.toTypedArray()
                    )
                )
            } catch (e: Exception) {
                android.util.Log.e("BlockWorld", "bad creature line: " + line)
            }
        }
        return out.toTypedArray()
    }
}

/** Spawns, moves, draws and fights the creatures (animals and dinosaurs). Render thread only. */
class Creatures(private val world: World, private val sfx: Sfx) {
    val list = ArrayList<Entity>()
    /** The visible creatures that are drawn with a skinned mesh (filled by build()). */
    val skinned = ArrayList<Entity>()
    @Volatile var enabled = true
    /** 0 peaceful, 1 normal, 2 hard. */
    @Volatile var difficulty = 1
    @Volatile var count = 0
    /** Distance of the last pick() hit. */
    var pickT = 0.0

    private val rnd = Random()
    private var spawnT = 1f
    private val slabTmp = DoubleArray(2)
    private val cornerBuf = IntArray(24)

    companion object {
        const val MODE_PASSIVE = 0
        const val MODE_SKITTISH = 1
        const val MODE_NEUTRAL = 2
        const val MODE_HOSTILE = 3
        const val MODE_GIANT = 4
        const val MODE_FLYER = 5

        const val H_PLAINS = 1
        const val H_FOREST = 2
        const val H_JUNGLE = 4
        const val H_DESERT = 8
        const val H_SNOW = 16
        const val H_SWAMP = 32
        const val H_ROCK = 64

        /** How long a dead dinosaur stays on screen while it falls over. */
        const val DEATH_TIME = 1.8f
        private const val MAX_TOTAL = 34
        private const val UVS = 65535f / Atlas.SIZE
        private const val EPS = 0.04f
        private const val PI_F = 3.1415927f
        private const val TWO_PI_F = 6.2831853f
        private val SHADE = intArrayOf(255, 128, 204, 204, 166, 166)
        private val TRI = intArrayOf(0, 1, 2, 0, 2, 3)
    }

    fun clear() {
        list.clear()
        count = 0
    }

    // ---------- spawning ----------

    private fun habitat(b: Int, temp: Float, hum: Float): Int {
        if (b == Blk.SAND || b == Blk.REDSAND || b == Blk.SANDSTONE || (b >= Blk.TERRA_RED && b <= Blk.TERRA_BROWN)) return H_DESERT
        if (b == Blk.SNOW || b == Blk.SNOWGRASS) return H_SNOW
        if (b == Blk.MUD) return H_SWAMP
        if (b == Blk.STONE || b == Blk.BASALT || b == Blk.OBSIDIAN || b == Blk.GRAVEL) return H_ROCK
        if (b == Blk.GRASS) {
            if (temp > 0.56f && hum > 0.56f) return H_JUNGLE
            if (hum > 0.5f) return H_FOREST
            return H_PLAINS
        }
        return 0
    }

    private fun trySpawn(p: Player) {
        if (list.size >= MAX_TOTAL) return
        val types = CreatureData.types
        if (types.isEmpty()) return
        val ang = rnd.nextDouble() * 6.283185307
        val dist = 24.0 + rnd.nextDouble() * 44.0
        val sx = floorI(p.x + Math.cos(ang) * dist)
        val sz = floorI(p.z + Math.sin(ang) * dist)
        val ch = world.chunks[World.key(Math.floorDiv(sx, CS), Math.floorDiv(sz, CS))] ?: return
        if (!ch.meshed) return
        val gy = surfaceY(sx, sz)
        if (gy < SEA) return
        val hab = habitat(world.get(sx, gy, sz), world.temperature(sx, sz), world.humidity(sx, sz))
        if (hab == 0) return

        val counts = IntArray(types.size)
        for (e in list) counts[e.type.id]++
        var total = 0
        for (t in types) {
            if (allowed(t, hab, counts)) total += t.weight
        }
        if (total <= 0) return
        var r = rnd.nextInt(total)
        var chosen: EType? = null
        for (t in types) {
            if (!allowed(t, hab, counts)) continue
            r -= t.weight
            if (r < 0) {
                chosen = t
                break
            }
        }
        val t = chosen ?: return
        val n = 1 + rnd.nextInt(t.group)
        for (k in 0 until n) {
            if (list.size >= MAX_TOTAL || counts[t.id] + k >= t.maxCount) break
            val x = sx + (if (k == 0) 0 else rnd.nextInt(5) - 2)
            val z = sz + (if (k == 0) 0 else rnd.nextInt(5) - 2)
            val g = surfaceY(x, z)
            if (g < SEA) continue
            val e = Entity(t, x + 0.5, g + 1.0, z + 0.5)
            e.yaw = rnd.nextFloat() * TWO_PI_F
            e.targetYaw = e.yaw
            e.scale = 0.92f + rnd.nextFloat() * 0.16f
            e.tint = 112 + rnd.nextInt(32)
            e.voiceT = 3f + rnd.nextFloat() * 12f
            e.stateT = rnd.nextFloat() * 3f
            if (t.mode == MODE_FLYER) {
                e.hover = rnd.nextFloat() * 5f
                e.cruiseY = g + 12.0 + e.hover
                e.y = e.cruiseY
            }
            list.add(e)
        }
    }

    /** Height of the highest block of a column that is not air or a plant (trees and water count). -1 if none. */
    private fun topY(x: Int, z: Int): Int {
        for (y in CH - 2 downTo 1) {
            val b = world.get(x, y, z)
            if (b != Blk.AIR && !Blk.cross(b)) return y
        }
        return -1
    }

    /** Height of the ground a creature can stand on at the real surface of a column. -1 when that is a tree, water or lava. */
    private fun surfaceY(x: Int, z: Int): Int {
        val y = topY(x, z)
        if (y < 1) return -1
        if (!Blk.ground(world.get(x, y, z))) return -1
        if (Blk.solid(world.get(x, y + 1, z)) || Blk.solid(world.get(x, y + 2, z))) return -1
        return y
    }

    private fun allowed(t: EType, hab: Int, counts: IntArray): Boolean {
        if ((t.habitat and hab) == 0) return false
        if (counts[t.id] >= t.maxCount) return false
        if (difficulty == 0 && (t.mode == MODE_HOSTILE || t.mode == MODE_FLYER)) return false
        return true
    }

    // ---------- update ----------

    /** safe: the player cannot be hurt (creative mode or dead). */
    fun update(dt: Float, p: Player, safe: Boolean, host: CreatureHost) {
        if (!enabled) {
            if (list.isNotEmpty()) list.clear()
            count = 0
            return
        }
        spawnT -= dt
        if (spawnT <= 0f) {
            spawnT = if (list.size < 16) 0.4f else 1.5f
            trySpawn(p)
        }
        var i = 0
        while (i < list.size) {
            val e = list[i]
            val dx = e.x - p.x
            val dz = e.z - p.z
            val d2 = dx * dx + dz * dz
            if (d2 > 110.0 * 110.0 || e.y < -10.0 || (e.dead && (e.deadT > DEATH_TIME || SkinModels.get(e.type.key) == null))) {
                list.removeAt(i)
                continue
            }
            if (chunkReady(e)) update1(e, dt, p, safe, host, d2)
            i++
        }
        separate()
        count = list.size
    }

    private fun chunkReady(e: Entity): Boolean =
        world.chunks.containsKey(World.key(Math.floorDiv(floorI(e.x), CS), Math.floorDiv(floorI(e.z), CS)))

    private fun update1(e: Entity, dt: Float, p: Player, safe: Boolean, host: CreatureHost, d2: Double) {
        val t = e.type
        if (e.dead) {
            // a dead creature only falls over: no thinking, no moving, no attacking
            e.deadT += dt
            e.vx = 0.0
            e.vz = 0.0
            e.move = 0f
            e.atkT = -1f
            e.hurt = Math.max(0f, e.hurt - dt)
            physics(e, dt, false, false)
            return
        }
        e.life += dt
        if (e.hurt > 0f) e.hurt -= dt
        if (e.anger > 0f) e.anger -= dt
        if (e.flee > 0f) e.flee -= dt
        if (e.atkCd > 0f) e.atkCd -= dt
        if (e.atkT >= 0f) {
            e.atkT += dt
            val sk = SkinModels.get(t.key)
            if (sk == null || e.atkT > sk.atkTime) e.atkT = -1f
        }
        if (e.jaw > 0f) e.jaw = Math.max(0f, e.jaw - dt * 2.5f)
        e.stateT -= dt
        e.voiceT -= dt

        val dxp = p.x - e.x
        val dzp = p.z - e.z
        val dist = Math.sqrt(d2)
        val calm = safe || difficulty == 0

        if (e.voiceT <= 0f) {
            e.voiceT = 7f + rnd.nextFloat() * 14f
            val range = if (t.w > 1.5f) 70.0 else 26.0
            if (dist < range) sfx.playVoice(t.voice, (1.0 - dist / range).toFloat())
        }

        if (t.mode == MODE_FLYER) {
            flyer(e, dt, p, calm, host, dist, dxp, dzp)
        } else {
            walker(e, dt, p, calm, host, dist, dxp, dzp)
        }

        if (e.hp <= 0f && !e.dead) {
            e.dead = true
            host.burst(e.x.toFloat(), (e.y + t.h * 0.5).toFloat(), e.z.toFloat(), t.skinTile, 14)
        }
    }

    private fun walker(
        e: Entity, dt: Float, p: Player, calm: Boolean, host: CreatureHost,
        dist: Double, dxp: Double, dzp: Double
    ) {
        val t = e.type
        val dirToPlayer = Math.atan2(dxp, -dzp).toFloat()
        val aggro = t.aggro * (if (difficulty == 2) 1.3f else 1f)
        var chase = false
        var fleeing = false
        when (t.mode) {
            MODE_PASSIVE -> if (e.flee > 0f) fleeing = true
            MODE_SKITTISH -> if (e.flee > 0f || dist < aggro) fleeing = true
            MODE_NEUTRAL -> if (e.anger > 0f && !calm) chase = true
            MODE_HOSTILE -> if (!calm && (dist < aggro || (e.anger > 0f && dist < aggro * 2f))) chase = true
        }

        var heading = e.targetYaw
        var speed = 0f
        if (chase) {
            heading = dirToPlayer
            speed = t.run
        } else if (fleeing) {
            heading = dirToPlayer + PI_F
            speed = t.run
        } else {
            if (e.stateT <= 0f) {
                if (rnd.nextFloat() < 0.35f) {
                    e.walkNow = false
                    e.stateT = 1.5f + rnd.nextFloat() * 3.5f
                } else {
                    e.walkNow = true
                    e.targetYaw = rnd.nextFloat() * TWO_PI_F
                    e.stateT = 2f + rnd.nextFloat() * 4f
                }
            }
            heading = e.targetYaw
            speed = if (e.walkNow) t.walk else 0f
        }

        // turn towards the heading
        var dyaw = heading - e.yaw
        while (dyaw > PI_F) dyaw -= TWO_PI_F
        while (dyaw < -PI_F) dyaw += TWO_PI_F
        val maxTurn = (if (chase || fleeing) 6f else 3f) * dt
        e.yaw += if (dyaw > maxTurn) maxTurn else if (dyaw < -maxTurn) -maxTurn else dyaw
        if (Math.abs(dyaw) > 1.2f) speed *= 0.3f

        // do not walk off cliffs or into water or lava while wandering
        if (speed > 0f && !chase && !fleeing) {
            val ahead = t.w * 0.5 + 0.8
            val ax = e.x + Math.sin(e.yaw.toDouble()) * ahead
            val az = e.z - Math.cos(e.yaw.toDouble()) * ahead
            if (!safeStep(ax, e.y, az)) {
                e.targetYaw = e.yaw + 2.0f + rnd.nextFloat() * 2.2f
                e.stateT = 1.0f
                speed = 0f
            }
        }

        // bite
        if (chase) {
            val rng = t.reach + t.w * 0.5f + 0.3f
            if (dist <= rng.toDouble()) {
                speed = 0f
                if (e.atkCd <= 0f && p.y < e.y + t.h && p.y + 1.8 > e.y) {
                    e.atkCd = t.cooldown
                    e.jaw = 1f
                    e.atkT = 0f
                    host.hurtPlayer(t.dmg, e.x, e.z)
                    sfx.playVoice(t.voice, 0.8f)
                }
            }
        }

        if (e.inWater) speed *= 0.5f
        val ys = e.yaw.toDouble()
        val acc = Math.min(1.0, 8.0 * dt)
        e.vx += (Math.sin(ys) * speed - e.vx) * acc
        e.vz += (-Math.cos(ys) * speed - e.vz) * acc
        physics(e, dt, speed > 0f, chase || fleeing)

        // animation state
        val hs = Math.sqrt(e.vx * e.vx + e.vz * e.vz).toFloat()
        val sk = SkinModels.get(t.key)
        if (sk != null) {
            // one gait cycle (2 pi) covers exactly one stride of the model, so the feet do not slide
            e.walk += hs * dt * TWO_PI_F / (sk.stride * sk.scale * e.scale)
            if (e.walk > TWO_PI_F * 1000f) e.walk -= TWO_PI_F * 1000f
        } else {
            e.walk += hs * dt * 7f / (0.6f + t.h * 0.5f)
        }
        val tm = Math.min(1f, hs / Math.max(0.5f, t.walk))
        e.move += (tm - e.move) * Math.min(1f, 8f * dt)
        e.flap = if (e.onGround) 0.12f else 1f
    }

    private fun flyer(
        e: Entity, dt: Float, p: Player, calm: Boolean, host: CreatureHost,
        dist: Double, dxp: Double, dzp: Double
    ) {
        val t = e.type
        val sdt = dt.toDouble()
        if (e.retreat > 0f) e.retreat -= dt
        val dyp = p.y + 1.2 - e.y
        val attack = !calm && e.retreat <= 0f && dist < t.aggro * (if (difficulty == 2) 1.3f else 1f)
        var tx = e.x
        var tz = e.z
        var ty = e.cruiseY
        var speed = t.walk
        if (attack) {
            tx = p.x
            tz = p.z
            ty = p.y + 1.2
            speed = t.run
        } else if (e.retreat > 0f) {
            tx = e.x - dxp * 4.0
            tz = e.z - dzp * 4.0
            ty = e.cruiseY + 6.0
            speed = t.run
        } else {
            if (e.stateT <= 0f) {
                e.stateT = 2f + rnd.nextFloat() * 4f
                e.targetYaw = e.yaw + (rnd.nextFloat() - 0.5f) * 2.4f
            }
            tx = e.x + Math.sin(e.targetYaw.toDouble()) * 10.0
            tz = e.z - Math.cos(e.targetYaw.toDouble()) * 10.0
        }

        // keep a safe height above the ground
        e.checkT -= dt
        if (e.checkT <= 0f) {
            e.checkT = 1.5f
            val g = topY(floorI(e.x), floorI(e.z))
            if (g >= 0) e.cruiseY = Math.min(g + 12.0 + e.hover, CH - 3.0)
        }

        val want = Math.atan2(tx - e.x, -(tz - e.z)).toFloat()
        var dyaw = want - e.yaw
        while (dyaw > PI_F) dyaw -= TWO_PI_F
        while (dyaw < -PI_F) dyaw += TWO_PI_F
        val maxTurn = 3.5f * dt
        e.yaw += if (dyaw > maxTurn) maxTurn else if (dyaw < -maxTurn) -maxTurn else dyaw

        val ys = e.yaw.toDouble()
        val acc = Math.min(1.0, 4.0 * sdt)
        e.vx += (Math.sin(ys) * speed - e.vx) * acc
        e.vz += (-Math.cos(ys) * speed - e.vz) * acc
        var vyT = (ty - e.y) * 1.5
        if (vyT > 4.0) vyT = 4.0
        if (vyT < -4.0) vyT = -4.0
        e.vy += (vyT - e.vy) * Math.min(1.0, 3.0 * sdt)

        val hw = t.w * 0.5
        val h = t.h.toDouble()
        val nx = e.x + e.vx * sdt
        if (!hits(nx, e.y, e.z, hw, h)) {
            e.x = nx
        } else {
            e.vx = 0.0
            e.cruiseY += 3.0
            e.targetYaw = e.yaw + 1.8f
            e.stateT = 2f
        }
        val nz = e.z + e.vz * sdt
        if (!hits(e.x, e.y, nz, hw, h)) {
            e.z = nz
        } else {
            e.vz = 0.0
            e.cruiseY += 3.0
            e.targetYaw = e.yaw + 1.8f
            e.stateT = 2f
        }
        if (e.cruiseY > CH - 3.0) e.cruiseY = CH - 3.0
        val ny = e.y + e.vy * sdt
        if (!hits(e.x, ny, e.z, hw, h)) e.y = ny else e.vy = 0.0

        e.move = 0.6f
        e.flap = 1f
        e.onGround = false

        // a swoop that reaches the player bites and then flies away
        if (attack && e.atkCd <= 0f) {
            val d3 = Math.sqrt(dxp * dxp + dyp * dyp + dzp * dzp)
            if (d3 < t.reach + 0.6) {
                e.atkCd = t.cooldown
                e.jaw = 1f
                e.retreat = 3.5f
                host.hurtPlayer(t.dmg, e.x, e.z)
                sfx.playVoice(t.voice, 0.8f)
            }
        }
    }

    /** True when there is something to stand on within 3 blocks below (y) and no water or lava on the way. */
    private fun safeStep(x: Double, y: Double, z: Double): Boolean {
        val bx = floorI(x)
        val bz = floorI(z)
        val fy = floorI(y)
        for (k in 0..3) {
            val b = world.get(bx, fy - k, bz)
            if (b == Blk.LAVA || b == Blk.WATER) return false
            if (Blk.solid(b)) return true
        }
        return false
    }

    private fun hits(x: Double, y: Double, z: Double, hw: Double, h: Double): Boolean {
        val x0 = floorI(x - hw)
        val x1 = floorI(x + hw)
        val y0 = floorI(y)
        val y1 = floorI(y + h - 0.01)
        val z0 = floorI(z - hw)
        val z1 = floorI(z + hw)
        for (bx in x0..x1) {
            for (by in y0..y1) {
                for (bz in z0..z1) {
                    if (Blk.solid(world.get(bx, by, bz))) return true
                }
            }
        }
        return false
    }

    private fun tryStep(e: Entity, nx: Double, nz: Double, hw: Double, h: Double): Boolean {
        if (!e.onGround) return false
        val maxS = e.type.step
        for (s in 1..maxS) {
            val up = s.toDouble()
            if (!hits(nx, e.y + up, nz, hw, h) && !hits(e.x, e.y + up, e.z, hw, h)) {
                e.x = nx
                e.z = nz
                e.y += up
                return true
            }
        }
        return false
    }

    private fun physics(e: Entity, dt: Float, wantMove: Boolean, hurry: Boolean) {
        val t = e.type
        val hw = t.w * 0.5
        val h = t.h.toDouble()
        val sdt = dt.toDouble()
        val fx = floorI(e.x)
        val fz = floorI(e.z)
        e.inWater = world.get(fx, floorI(e.y + 0.3), fz) == Blk.WATER
        if (world.get(fx, floorI(e.y + 0.3), fz) == Blk.LAVA) {
            e.hp -= 4f * dt
            e.hurt = 0.2f
        }
        // pushed into a block (one was placed on it): rise out of it
        if (hits(e.x, e.y, e.z, hw, h)) e.y += 4.0 * sdt

        var blocked = false
        val nx = e.x + e.vx * sdt
        if (!hits(nx, e.y, e.z, hw, h)) {
            e.x = nx
        } else if (!tryStep(e, nx, e.z, hw, h)) {
            e.vx = 0.0
            blocked = true
        }
        val nz = e.z + e.vz * sdt
        if (!hits(e.x, e.y, nz, hw, h)) {
            e.z = nz
        } else if (!tryStep(e, e.x, nz, hw, h)) {
            e.vz = 0.0
            blocked = true
        }
        if (blocked && wantMove && e.onGround) {
            if (t.hop > 0f) {
                e.vy = t.hop.toDouble()
                e.onGround = false
            } else if (!hurry) {
                e.targetYaw = e.yaw + 1.6f + rnd.nextFloat() * 1.6f
                e.stateT = 1.5f
            }
        }

        if (e.inWater) {
            e.vy += 14.0 * sdt
            if (e.vy > 2.0) e.vy = 2.0
        } else {
            if (wantMove && e.onGround && t.key == "RABBIT") e.vy = 5.5
            e.vy -= 26.0 * sdt
            if (e.vy < -35.0) e.vy = -35.0
        }
        val ny = e.y + e.vy * sdt
        if (!hits(e.x, ny, e.z, hw, h)) {
            e.y = ny
            e.onGround = false
        } else {
            if (e.vy < 0.0) e.onGround = true
            e.vy = 0.0
        }
    }

    private fun separate() {
        val n = list.size
        for (i in 0 until n) {
            val a = list[i]
            if (a.type.mode == MODE_FLYER) continue
            for (j in i + 1 until n) {
                val b = list[j]
                if (b.type.mode == MODE_FLYER) continue
                val dx = b.x - a.x
                val dz = b.z - a.z
                val r = (a.type.w + b.type.w) * 0.45
                val d2 = dx * dx + dz * dz
                if (d2 < r * r && d2 > 0.0001) {
                    val d = Math.sqrt(d2)
                    val k = (r - d) * 6.0
                    val ux = dx / d
                    val uz = dz / d
                    val wa = a.type.w / (a.type.w + b.type.w)
                    val wb = 1.0 - wa
                    a.vx -= ux * k * wb
                    a.vz -= uz * k * wb
                    b.vx += ux * k * wa
                    b.vz += uz * k * wa
                }
            }
        }
    }

    // ---------- fighting ----------

    private fun slab(o: Double, d: Double, lo: Double, hi: Double, r: DoubleArray): Boolean {
        if (Math.abs(d) < 1e-9) return o >= lo && o <= hi
        var t1 = (lo - o) / d
        var t2 = (hi - o) / d
        if (t1 > t2) {
            val tmp = t1
            t1 = t2
            t2 = tmp
        }
        if (t1 > r[0]) r[0] = t1
        if (t2 < r[1]) r[1] = t2
        return r[0] <= r[1]
    }

    /** The nearest creature on the line of sight (origin o, direction d) within maxD blocks. Its distance is left in pickT. */
    fun pick(ox: Double, oy: Double, oz: Double, dx: Double, dy: Double, dz: Double, maxD: Double): Entity? {
        var best: Entity? = null
        var bt = maxD
        for (e in list) {
            if (e.dead) continue
            val hw = e.type.w * 0.5 + 0.1
            val r = slabTmp
            r[0] = 0.0
            r[1] = bt
            if (!slab(ox, dx, e.x - hw, e.x + hw, r)) continue
            if (!slab(oy, dy, e.y - 0.05, e.y + e.type.h, r)) continue
            if (!slab(oz, dz, e.z - hw, e.z + hw, r)) continue
            bt = r[0]
            best = e
        }
        pickT = bt
        return best
    }

    /** The player hits a creature. */
    fun hit(e: Entity, dmg: Float, fromX: Double, fromZ: Double, host: CreatureHost) {
        if (e.dead) return
        val t = e.type
        e.hp -= dmg
        e.hurt = 0.4f
        val dx = e.x - fromX
        val dz = e.z - fromZ
        val l = Math.sqrt(dx * dx + dz * dz)
        if (l > 0.01) {
            val kb = 7.0 / (1.0 + t.w * t.h * 0.6)
            e.vx += dx / l * kb
            e.vz += dz / l * kb
        }
        if (e.onGround && t.w * t.h < 4f) {
            e.vy = 4.0
            e.onGround = false
        }
        when (t.mode) {
            MODE_PASSIVE -> e.flee = 5f
            MODE_SKITTISH -> e.flee = 5f
            MODE_NEUTRAL -> {
                e.anger = 10f
                alertPack(e)
            }
            MODE_HOSTILE -> {
                e.anger = 10f
                alertPack(e)
            }
            MODE_FLYER -> e.retreat = 2f
        }
        if (rnd.nextFloat() < 0.6f) sfx.playVoice(t.voice, 0.7f)
        if (e.hp <= 0f) {
            e.dead = true
            host.burst(e.x.toFloat(), (e.y + t.h * 0.5).toFloat(), e.z.toFloat(), t.skinTile, 18)
            host.creatureKilled(e)
        } else {
            host.burst(e.x.toFloat(), (e.y + t.h * 0.5).toFloat(), e.z.toFloat(), t.skinTile, 5)
        }
    }

    private fun alertPack(e: Entity) {
        for (o in list) {
            if (o === e || o.dead || o.type !== e.type) continue
            val dx = o.x - e.x
            val dz = o.z - e.z
            if (dx * dx + dz * dz < 400.0) o.anger = 10f
        }
    }

    // ---------- drawing ----------

    private fun angle(p: Part, e: Entity): Float {
        return when (p.kind) {
            Part.LEG -> p.amp * sinF(e.walk + p.phase) * e.move
            Part.SWAY -> p.amp * sinF(e.life * 2.4f + p.phase) * (0.35f + 0.65f * e.move)
            Part.BOB -> p.amp * sinF(e.life * 1.8f + p.phase)
            Part.FLAP -> p.amp * sinF(e.life * 9f + p.phase) * e.flap
            Part.JAW -> p.amp * e.jaw
            else -> 0f
        }
    }

    /**
     * Writes the boxes of every visible creature into buf. Positions are in 1/256 block, relative to (ox, 0, oz),
     * so the world shader must be drawn with a scale of 1/256 for this buffer.
     */
    fun build(buf: VertexBuf, ox: Int, oz: Int, frustum: Frustum, camX: Float, camZ: Float, maxDist: Float) {
        buf.clear()
        skinned.clear()
        val md2 = maxDist * maxDist
        for (e in list) {
            if (e.dead && (e.deadT > DEATH_TIME || SkinModels.get(e.type.key) == null)) continue
            val dx = (e.x - camX).toFloat()
            val dz = (e.z - camZ).toFloat()
            if (dx * dx + dz * dz > md2) continue
            val t = e.type
            val r = (if (t.w > t.h) t.w else t.h) * 0.8f + 2.0f
            val ex = e.x.toFloat()
            val ey = e.y.toFloat()
            val ez = e.z.toFloat()
            if (!frustum.box(ex - r, ey - 0.5f, ez - r, ex + r, ey + t.h + 1f, ez + r)) continue
            if (SkinModels.get(t.key) != null) {
                e.lit = world.lightAt(floorI(e.x), floorI(e.y + t.h * 0.5), floorI(e.z))
                skinned.add(e)
                continue
            }
            emit(buf, e, ox, oz)
        }
    }

    private fun emit(buf: VertexBuf, e: Entity, ox: Int, oz: Int) {
        val t = e.type
        val l = world.lightAt(floorI(e.x), floorI(e.y + t.h * 0.5), floorI(e.z))
        val sky = (l shr 4) * 17
        val bl = (l and 15) * 17
        var tr = e.tint
        var tg = e.tint
        var tb = e.tint
        if (e.hurt > 0f) {
            tr = 255
            tg = 80
            tb = 80
        }
        val sc = e.scale
        val c = cosF(e.yaw)
        val s = sinF(e.yaw)
        val bx = e.x - ox
        val bz = e.z - oz
        val corner = cornerBuf
        for (p in t.parts) {
            val a = angle(p, e)
            val ca = cosF(a)
            val sa = sinF(a)
            for (k in 0 until 8) {
                var lx = p.cx + (if ((k and 1) != 0) p.hx else -p.hx)
                var ly = p.cy + (if ((k and 2) != 0) p.hy else -p.hy)
                var lz = p.cz + (if ((k and 4) != 0) p.hz else -p.hz)
                if (p.kind != Part.NONE) {
                    var rx = lx - p.pvx
                    var ry = ly - p.pvy
                    var rz = lz - p.pvz
                    when (p.kind) {
                        Part.LEG, Part.BOB, Part.JAW -> {
                            val ny = ry * ca - rz * sa
                            val nz = ry * sa + rz * ca
                            ry = ny
                            rz = nz
                        }
                        Part.SWAY -> {
                            val nx = rx * ca + rz * sa
                            val nz = -rx * sa + rz * ca
                            rx = nx
                            rz = nz
                        }
                        Part.FLAP -> {
                            val nx = rx * ca - ry * sa
                            val ny = rx * sa + ry * ca
                            rx = nx
                            ry = ny
                        }
                    }
                    lx = p.pvx + rx
                    ly = p.pvy + ry
                    lz = p.pvz + rz
                }
                lx *= sc
                ly *= sc
                lz *= sc
                val wx = bx + (lx * c - lz * s)
                val wz = bz + (lx * s + lz * c)
                var wy = e.y + ly
                if (p.kind == Part.LEG && wy < e.y) wy = e.y
                corner[k * 3] = Math.round(wx * 256.0).toInt()
                corner[k * 3 + 1] = Math.round(wy * 256.0).toInt()
                corner[k * 3 + 2] = Math.round(wz * 256.0).toInt()
            }
            for (f in 0 until 6) {
                val tile = if (f == 2) p.front else p.other
                val tx = (tile and Atlas.MASK) * Atlas.T
                val ty = (tile shr Atlas.SHIFT) * Atlas.T
                val cf = Mesher.CORNER[f]
                val uf = Mesher.CUV[f]
                for (j in 0 until 6) {
                    val k = TRI[j]
                    val ci = cf[k * 3] + cf[k * 3 + 1] * 2 + cf[k * 3 + 2] * 4
                    val u = ((tx + (if (uf[k * 2] == 1) Atlas.T - EPS else EPS)) * UVS + 0.5f).toInt()
                    val v = ((ty + (if (uf[k * 2 + 1] == 1) Atlas.T - EPS else EPS)) * UVS + 0.5f).toInt()
                    buf.vertex(
                        corner[ci * 3], corner[ci * 3 + 1], corner[ci * 3 + 2], u, v,
                        tr, tg, tb, 255, sky, bl, SHADE[f], 0
                    )
                }
            }
        }
    }
}
