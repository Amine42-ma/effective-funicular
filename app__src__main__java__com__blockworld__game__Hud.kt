package com.blockworld.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View

/** Block pictures (small isometric cubes) built from the texture atlas. */
object BlockIcons {
    private val cache = HashMap<Int, Bitmap>()

    fun get(block: Int, size: Int): Bitmap {
        val key = block * 4096 + size
        val c = cache[key]
        if (c != null) return c
        val bmp = render(block, size)
        cache[key] = bmp
        return bmp
    }

    private fun tileBmp(tile: Int): Bitmap =
        Bitmap.createBitmap(Atlas.tilePixels(tile), Atlas.T, Atlas.T, Bitmap.Config.ARGB_8888)

    private fun face(cv: Canvas, bmp: Bitmap, dst: FloatArray, paint: Paint) {
        val w = Atlas.T.toFloat()
        val src = floatArrayOf(0f, 0f, w, 0f, 0f, w)
        val m = Matrix()
        m.setPolyToPoly(src, 0, dst, 0, 3)
        cv.drawBitmap(bmp, m, paint)
    }

    private fun render(b: Int, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        val paint = Paint()
        paint.isFilterBitmap = true // 64 px tiles are shrunk into small icons, so smooth them
        paint.isAntiAlias = false
        val s = size.toFloat()
        if (Blk.cross(b)) {
            val tb = tileBmp(Blk.tile(b, 0))
            val m = Matrix()
            val k = s * 0.9f / Atlas.T
            m.setScale(k, k)
            m.postTranslate(s * 0.05f, s * 0.05f)
            cv.drawBitmap(tb, m, paint)
            return out
        }
        // top
        face(cv, tileBmp(Blk.tile(b, 0)), floatArrayOf(0f, 0.25f * s, 0.5f * s, 0f, 0.5f * s, 0.5f * s), paint)
        // left (south) side, a bit darker
        paint.colorFilter = LightingColorFilter(0xCCCCCC, 0)
        face(cv, tileBmp(Blk.tile(b, 3)), floatArrayOf(0f, 0.25f * s, 0.5f * s, 0.5f * s, 0f, 0.75f * s), paint)
        // right (east) side, darker still
        paint.colorFilter = LightingColorFilter(0x9E9E9E, 0)
        face(cv, tileBmp(Blk.tile(b, 5)), floatArrayOf(0.5f * s, 0.5f * s, s, 0.25f * s, 0.5f * s, s), paint)
        return out
    }
}

/** A thin bar under an item: green when new, red when almost broken. frac is 0..1. */
fun drawDurability(c: Canvas, x: Float, y: Float, w: Float, frac: Float, d: Float) {
    val f = frac.coerceIn(0f, 1f)
    val p = Paint()
    p.color = Color.argb(200, 0, 0, 0)
    c.drawRect(x, y, x + w, y + 2.5f * d, p)
    p.color = Color.rgb(
        Math.min(255, (255f * (1.2f - f)).toInt()),
        Math.min(255, (220f * f + 30f).toInt()),
        60
    )
    c.drawRect(x, y, x + w * f, y + 2.5f * d, p)
}

/** The row of 9 quick slots at the bottom of the screen: they show the first 9 slots of the bag. */
class HotbarView(ctx: Context, slotDp: Float, private val inv: Inventory) : View(ctx) {
    var selected = 0
    var onSelect: ((Int) -> Unit)? = null

    private val d = ctx.resources.displayMetrics.density
    private val slot = slotDp * d
    private val gap = 4f * d
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = Paint()
    private val count = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        bg.color = Color.argb(140, 0, 0, 0)
        line.style = Paint.Style.STROKE
        icon.isFilterBitmap = false
        count.color = Color.WHITE
        count.textAlign = Paint.Align.RIGHT
        count.setShadowLayer(3f * d, 1f * d, 1f * d, Color.BLACK)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension((slot * 9 + gap * 10).toInt(), (slot + gap * 2).toInt())
    }

    override fun onDraw(c: Canvas) {
        val iconSize = (slot - 8f * d).toInt()
        for (i in 0 until 9) {
            val x = gap + i * (slot + gap)
            val y = gap
            rect.set(x, y, x + slot, y + slot)
            c.drawRoundRect(rect, 6f * d, 6f * d, bg)
            val id = inv.idAt(i)
            if (id != 0) {
                val bmp = if (Items.isBlock(id)) BlockIcons.get(id, iconSize) else ItemIcons.get(id, iconSize)
                rect.set(x + 4f * d, y + 4f * d, x + slot - 4f * d, y + slot - 4f * d)
                c.drawBitmap(bmp, null, rect, icon)
                val n = inv.countAt(i)
                if (n > 1) {
                    count.textSize = 11f * d
                    c.drawText(n.toString(), x + slot - 4f * d, y + slot - 4f * d, count)
                }
                val w = Items.weapon(id)
                if (w != null && w.durability > 0) {
                    val frac = inv.durAt(i).toFloat() / w.durability
                    drawDurability(c, x + 4f * d, y + slot - 6f * d, slot - 8f * d, frac, d)
                }
            }
            rect.set(x, y, x + slot, y + slot)
            if (i == selected) {
                line.color = Color.WHITE
                line.strokeWidth = 3f * d
            } else {
                line.color = Color.argb(120, 255, 255, 255)
                line.strokeWidth = 1f * d
            }
            c.drawRoundRect(rect, 6f * d, 6f * d, line)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            var i = ((e.x - gap / 2f) / (slot + gap)).toInt()
            if (i < 0) i = 0
            if (i > 8) i = 8
            selected = i
            invalidate()
            val cb = onSelect
            if (cb != null) cb(i)
        }
        return true
    }
}

private const val SWING_MS = 260f

/** A number that floats up from a point in the world (damage done to a creature). */
private class FloatText(val x: Float, val y: Float, val z: Float, val text: String, val crit: Boolean, val born: Long)

/**
 * What the player sees over the game: the crosshair (with ticks when a hit lands), the hearts in the
 * top right corner, the weapon in the hand (it swings when the player attacks), the damage numbers,
 * the joystick. Touches go through to the game.
 */
class HudOverlay(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sp = Paint(Paint.FILTER_BITMAP_FLAG)
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rectTmp = RectF()
    private val heart = Path()
    private val texts = ArrayList<FloatText>()

    @Volatile private var active = false
    @Volatile private var bx = 0f
    @Volatile private var by = 0f
    @Volatile private var kx = 0f
    @Volatile private var ky = 0f

    @Volatile private var health = 20f
    @Volatile private var maxHealth = 20f
    @Volatile var showHearts = true

    /** Gives the view-projection matrix of the current frame; the screen sets it. */
    var vpProvider: (() -> FloatArray)? = null

    private var flashUntil = 0L
    private var hitMarkUntil = 0L
    private var hitMarkCrit = false
    private var held = 0
    private var swingStart = -1L

    /** Hearts in the top right corner; hurt = true also flashes the screen red. */
    fun setHealth(h: Float, m: Float, hurt: Boolean) {
        health = h
        maxHealth = m
        if (hurt) flashUntil = SystemClock.uptimeMillis() + 450L
        postInvalidate()
    }

    /** The item in the hand (0 for none). */
    fun setHeld(id: Int) {
        held = id
        postInvalidate()
    }

    /** The hand swings: a weapon in the hand plays its swing. */
    fun swing() {
        swingStart = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    /** A hit landed on a creature: ticks on the crosshair and a number over it. */
    fun hitMark(x: Float, y: Float, z: Float, text: String, crit: Boolean) {
        val now = SystemClock.uptimeMillis()
        hitMarkUntil = now + 220L
        hitMarkCrit = crit
        if (texts.size >= 12) texts.removeAt(0)
        texts.add(FloatText(x, y, z, text, crit, now))
        postInvalidateOnAnimation()
    }

    private fun heartPath(cx: Float, cy: Float, s: Float): Path {
        heart.reset()
        heart.moveTo(cx, cy + s * 0.5f)
        heart.cubicTo(cx - s * 1.0f, cy - s * 0.05f, cx - s * 0.55f, cy - s * 0.65f, cx, cy - s * 0.22f)
        heart.cubicTo(cx + s * 0.55f, cy - s * 0.65f, cx + s * 1.0f, cy - s * 0.05f, cx, cy + s * 0.5f)
        heart.close()
        return heart
    }

    fun setJoystick(on: Boolean, baseX: Float, baseY: Float, knobX: Float, knobY: Float) {
        active = on
        bx = baseX
        by = baseY
        kx = knobX
        ky = knobY
        postInvalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val cx = width / 2f
        val cy = height / 2f
        val len = 9f * d
        p.style = Paint.Style.STROKE
        p.color = Color.argb(150, 0, 0, 0)
        p.strokeWidth = 4f * d
        c.drawLine(cx - len, cy, cx + len, cy, p)
        c.drawLine(cx, cy - len, cx, cy + len, p)
        p.color = Color.argb(230, 255, 255, 255)
        p.strokeWidth = 2f * d
        c.drawLine(cx - len, cy, cx + len, cy, p)
        c.drawLine(cx, cy - len, cx, cy + len, p)
        if (now < hitMarkUntil) {
            // four ticks around the crosshair when a hit lands (gold for a critical hit)
            p.color = if (hitMarkCrit) Color.rgb(255, 215, 80) else Color.WHITE
            p.strokeWidth = 2.5f * d
            val a = 5f * d
            val b = 12f * d
            c.drawLine(cx - a, cy - a, cx - b, cy - b, p)
            c.drawLine(cx + a, cy - a, cx + b, cy - b, p)
            c.drawLine(cx - a, cy + a, cx - b, cy + b, p)
            c.drawLine(cx + a, cy + a, cx + b, cy + b, p)
        }

        if (showHearts) drawHearts(c)

        if (now < flashUntil) {
            p.style = Paint.Style.FILL
            p.color = Color.argb((130 * (flashUntil - now) / 450f).toInt(), 200, 0, 0)
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        }

        drawHeld(c, now)
        drawTexts(c, now)

        if (active) {
            p.style = Paint.Style.FILL
            p.color = Color.argb(40, 255, 255, 255)
            c.drawCircle(bx, by, 60f * d, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f * d
            p.color = Color.argb(120, 255, 255, 255)
            c.drawCircle(bx, by, 60f * d, p)
            p.style = Paint.Style.FILL
            p.color = Color.argb(150, 255, 255, 255)
            c.drawCircle(kx, ky, 24f * d, p)
        }

        val swinging = swingStart >= 0L && (now - swingStart).toFloat() < SWING_MS
        if (swinging || now < flashUntil || now < hitMarkUntil || texts.isNotEmpty()) {
            postInvalidateOnAnimation()
        }
    }

    /** Hearts in the top right corner, with the number of half hearts left. */
    private fun drawHearts(c: Canvas) {
        val count = (maxHealth / 2f).toInt()
        val size = 8.5f * d
        val gap = 3f * d
        val total = count * (size * 2f + gap) - gap
        val left = width - 14f * d - total
        val y = 20f * d
        var x = left + size
        val h = health
        for (i in 0 until count) {
            val full = h >= 2f * (i + 1)
            val half = !full && h >= 2f * i + 1f
            p.style = Paint.Style.FILL
            p.color = Color.argb(150, 40, 40, 44)
            c.drawPath(heartPath(x, y, size), p)
            if (full || half) {
                c.save()
                if (half) c.clipRect(x - size * 1.1f, y - size, x, y + size)
                p.color = Color.rgb(226, 40, 52)
                c.drawPath(heartPath(x, y, size), p)
                c.restore()
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.5f * d
            p.color = Color.argb(210, 0, 0, 0)
            c.drawPath(heartPath(x, y, size), p)
            x += size * 2f + gap
        }
        tp.style = Paint.Style.FILL
        tp.color = Color.WHITE
        tp.textSize = 13f * d
        tp.textAlign = Paint.Align.RIGHT
        tp.setShadowLayer(3f * d, 1f * d, 1f * d, Color.BLACK)
        val shown = Math.ceil(h.toDouble()).toInt()
        c.drawText(shown.toString() + " / " + maxHealth.toInt(), left - 8f * d, y + 4.5f * d, tp)
    }

    /** Wind-up, strike, rest: the angle of the weapon during a swing (degrees, clockwise). */
    private fun swingAngle(t: Float): Float {
        return if (t < 0.45f) {
            val u = t / 0.45f
            val e = 1f - (1f - u) * (1f - u)
            -50f + 80f * e
        } else {
            val u = (t - 0.45f) / 0.55f
            30f - 30f * u
        }
    }

    /** The weapon (or a block) in the hand, bottom right, with its swing and the trail of the blade. */
    private fun drawHeld(c: Canvas, now: Long) {
        val id = held
        if (id == 0) return
        val size = 104f * d
        val px = width - 190f * d
        val py = height - 26f * d
        val swinging = swingStart >= 0L && (now - swingStart).toFloat() < SWING_MS
        val t = if (swinging) (now - swingStart).toFloat() / SWING_MS else 1f
        val angle = if (swinging) swingAngle(t) else 0f
        val w = Items.weapon(id)
        if (w == null) {
            val s = size * 0.7f
            rectTmp.set(px, py - s, px + s, py)
            c.drawBitmap(BlockIcons.get(id, s.toInt()), null, rectTmp, sp)
            return
        }
        if (swinging) {
            // the blade leaves a trail from the top, where the wind-up ends, to where it is now
            val r = size * 1.25f
            rectTmp.set(px - r, py - r, px + r, py + r)
            val sweep = (-45f + angle) - (-95f)
            if (sweep > 0f) {
                val alpha = (255f * (1f - t)).toInt().coerceIn(0, 255)
                arc.style = Paint.Style.STROKE
                arc.strokeCap = Paint.Cap.ROUND
                arc.strokeWidth = 12f * d
                arc.color = (alpha shl 24) or (w.blade and 0xFFFFFF)
                c.drawArc(rectTmp, -95f, sweep, false, arc)
            }
        }
        c.save()
        c.rotate(angle, px, py)
        rectTmp.set(px, py - size, px + size, py)
        c.drawBitmap(ItemIcons.get(id, size.toInt()), null, rectTmp, sp)
        c.restore()
    }

    /** Numbers over the creatures that were hit: they float up and fade. */
    private fun drawTexts(c: Canvas, now: Long) {
        val iter = texts.iterator()
        while (iter.hasNext()) {
            val t = iter.next()
            if (now - t.born > 900L) iter.remove()
        }
        if (texts.isEmpty()) return
        val m = vpProvider?.invoke() ?: return
        for (t in texts) {
            val age = (now - t.born).toFloat() / 1000f
            val s = project(t.x, t.y, t.z, m) ?: continue
            val rise = age * 46f * d
            val alpha = if (age < 0.5f) 255 else ((1f - (age - 0.5f) / 0.4f) * 255f).toInt().coerceIn(0, 255)
            tp.style = Paint.Style.FILL
            tp.textAlign = Paint.Align.CENTER
            tp.textSize = (if (t.crit) 20f else 15f) * d
            tp.color = (alpha shl 24) or (if (t.crit) 0xFFD74F else 0xFFFFFF)
            tp.setShadowLayer(3f * d, 0f, d, Color.argb(alpha, 0, 0, 0))
            c.drawText(t.text, s[0], s[1] - rise, tp)
        }
    }

    /** Screen position (pixels) of a world point, or null when it is behind the camera. */
    private fun project(x: Float, y: Float, z: Float, m: FloatArray): FloatArray? {
        val cw = m[3] * x + m[7] * y + m[11] * z + m[15]
        if (cw <= 0.05f) return null
        val cx = m[0] * x + m[4] * y + m[8] * z + m[12]
        val cy = m[1] * x + m[5] * y + m[9] * z + m[13]
        return floatArrayOf((cx / cw + 1f) * 0.5f * width, (1f - cy / cw) * 0.5f * height)
    }
}
