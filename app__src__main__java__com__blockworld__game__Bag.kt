package com.blockworld.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * The bag screen, laid out like the Minecraft inventory: a grey panel with the 27 bag slots,
 * the 9 hotbar slots, the 2x2 craft grid with its result, and the stack held by the finger.
 * A tap picks a stack up or puts it down. Dragging from one slot to another moves a stack.
 * Holding a finger on a slot moves the whole stack to the other part of the bag.
 */
class BagView(
    ctx: Context,
    private val gr: GameRenderer,
    private val onClose: () -> Unit,
    private val onPalette: () -> Unit
) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val inv = gr.inv
    private var unit = 40f * d
    private var pad = 10f * d
    private var px = 0f
    private var py = 0f
    private var pw = 0f
    private var ph = 0f
    private var topY = 0f
    private val slots = Array(Inventory.TOTAL + 1) { RectF() }
    private val closeRect = RectF()
    private val palRect = RectF()
    private val arrow = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = Paint(Paint.FILTER_BITMAP_FLAG)
    private val panelColor = Color.rgb(198, 198, 198)
    private val slotColor = Color.rgb(139, 139, 139)
    private val slotDark = Color.rgb(55, 55, 55)
    private val textColor = Color.rgb(64, 64, 64)
    private var curX = -1f
    private var curY = -1f
    private var downK = -1
    private var longDone = false

    private val longPress = Runnable {
        val k = downK
        if (k >= 0) {
            longDone = true
            inv.quickMove(k)
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val titleH = 30f * d
        pad = 10f * d
        unit = Math.min(46f * d, (h * 0.94f - titleH - 2f * pad) / 6.4f)
        pw = 9f * unit + 2f * pad
        ph = titleH + pad + 6.4f * unit + pad
        px = (w - pw) / 2f
        py = (h - ph) / 2f
        topY = py + titleH + pad
        val gap = 0.4f * unit
        val bagTop = topY + 2f * unit + gap
        for (k in 0 until Inventory.SIZE) {
            if (k < Inventory.HOTBAR) {
                place(k, k.toFloat(), bagTop + 3f * unit)
            } else {
                place(k, ((k - 9) % 9).toFloat(), bagTop + ((k - 9) / 9) * unit)
            }
        }
        for (j in 0 until Inventory.CRAFT_N) {
            place(Inventory.CRAFT0 + j, 3f + (j % 2), topY + (j / 2) * unit)
        }
        place(Inventory.RESULT, 6f, topY + 0.5f * unit)
        closeRect.set(px + pad + 7f * unit, topY, px + pad + 9f * unit - 0.1f * unit, topY + 0.85f * unit)
        palRect.set(px + pad + 7f * unit, topY + 1.05f * unit, px + pad + 9f * unit - 0.1f * unit, topY + 1.9f * unit)
    }

    private fun place(k: Int, col: Float, y: Float) {
        val sz = unit * 0.9f
        val off = (unit - sz) / 2f
        val x = px + pad + col * unit + off
        slots[k].set(x, y + off, x + sz, y + off + sz)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.argb(150, 0, 0, 0))
        val frame = RectF(px, py, px + pw, py + ph)
        fill.style = Paint.Style.FILL
        fill.color = panelColor
        c.drawRect(frame, fill)
        edge.style = Paint.Style.STROKE
        edge.strokeWidth = 3f * d
        edge.color = slotDark
        c.drawRect(frame, edge)

        // the title: the item in the hand, or the name of the bag
        val cs = inv.cursor()
        text.style = Paint.Style.FILL
        text.textAlign = Paint.Align.CENTER
        text.textSize = 16f * d
        text.color = textColor
        text.clearShadowLayer()
        val title = if (cs.id != 0) Items.name(cs.id) else "الحقيبة"
        c.drawText(title, px + pw / 2f, py + 22f * d, text)

        // stats on the left, next to the craft grid
        val p = gr.player
        val held = inv.idAt(gr.selectedSlot)
        val w = Items.weapon(held)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 11f * d
        val lx = px + pad
        c.drawText("الدم " + Math.ceil(p.health.toDouble()).toInt() + " / " + p.maxHealth.toInt(), lx, topY + 0.6f * unit, text)
        c.drawText("في اليد: " + (if (held == 0) "لا شيء" else Items.name(held)), lx, topY + 1.15f * unit, text)
        if (w != null) {
            c.drawText(
                "الضرر " + w.damage.toInt() + "   المتانة " + inv.durAt(gr.selectedSlot) + " / " + w.durability,
                lx, topY + 1.7f * unit, text
            )
        }

        // arrow from the craft grid to the result
        val ax = px + pad + 5f * unit
        val ay = topY + 0.5f * unit
        arrow.reset()
        arrow.moveTo(ax + 0.16f * unit, ay - 0.12f * unit)
        arrow.lineTo(ax + 0.56f * unit, ay - 0.12f * unit)
        arrow.lineTo(ax + 0.56f * unit, ay - 0.26f * unit)
        arrow.lineTo(ax + 0.84f * unit, ay)
        arrow.lineTo(ax + 0.56f * unit, ay + 0.26f * unit)
        arrow.lineTo(ax + 0.56f * unit, ay + 0.12f * unit)
        arrow.lineTo(ax + 0.16f * unit, ay + 0.12f * unit)
        arrow.close()
        fill.style = Paint.Style.FILL
        fill.color = slotColor
        c.drawPath(arrow, fill)

        // every slot: the bag, the hotbar, the craft grid and the result
        for (k in 0..Inventory.RESULT) {
            drawSlot(c, slots[k])
            val s = if (k == Inventory.RESULT) inv.result() else inv.slot(k)
            drawStack(c, s, slots[k])
        }

        drawButton(c, closeRect, "إغلاق")
        if (gr.creative) drawButton(c, palRect, "الكتل")

        // the stack in the hand follows the finger
        if (cs.id != 0 && curX >= 0f) {
            val h = unit * 0.45f
            drawStack(c, cs, RectF(curX - h, curY - h, curX + h, curY + h))
        }
    }

    private fun drawSlot(c: Canvas, r: RectF) {
        fill.style = Paint.Style.FILL
        fill.color = slotColor
        c.drawRect(r, fill)
        edge.style = Paint.Style.STROKE
        edge.strokeWidth = 2f * d
        edge.color = slotDark
        c.drawLine(r.left, r.bottom, r.left, r.top, edge)
        c.drawLine(r.left, r.top, r.right, r.top, edge)
        edge.color = Color.WHITE
        c.drawLine(r.right, r.top, r.right, r.bottom, edge)
        c.drawLine(r.right, r.bottom, r.left, r.bottom, edge)
    }

    private fun drawButton(c: Canvas, r: RectF, label: String) {
        fill.style = Paint.Style.FILL
        fill.color = slotColor
        c.drawRect(r, fill)
        edge.style = Paint.Style.STROKE
        edge.strokeWidth = 2f * d
        edge.color = slotDark
        c.drawRect(r, edge)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 13f * d
        text.color = textColor
        c.drawText(label, r.centerX(), r.centerY() + 4.5f * d, text)
    }

    private fun drawStack(c: Canvas, s: Inventory.Stack, r: RectF) {
        if (s.id == 0) return
        val m = r.width() * 0.1f
        val size = (r.width() - 2f * m).toInt().coerceAtLeast(8)
        val dst = RectF(r.left + m, r.top + m, r.right - m, r.bottom - m)
        val bmp = if (Items.isBlock(s.id)) BlockIcons.get(s.id, size) else ItemIcons.get(s.id, size)
        c.drawBitmap(bmp, null, dst, icon)
        val w = Items.weapon(s.id)
        if (w != null && w.durability > 0) {
            drawDurability(c, r.left + m, r.bottom - 4f * d, r.width() - 2f * m, s.d.toFloat() / w.durability, d)
        }
        if (s.n > 1) {
            text.textAlign = Paint.Align.RIGHT
            text.textSize = 13f * d
            text.color = Color.WHITE
            text.setShadowLayer(2f * d, 1f * d, 1f * d, Color.BLACK)
            c.drawText(s.n.toString(), r.right - 2f * d, r.bottom - 3f * d, text)
            text.clearShadowLayer()
        }
    }

    private fun slotAt(x: Float, y: Float): Int {
        for (k in 0..Inventory.RESULT) {
            if (slots[k].contains(x, y)) return k
        }
        return -1
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x
        val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (closeRect.contains(x, y)) {
                    onClose()
                    return true
                }
                if (gr.creative && palRect.contains(x, y)) {
                    onPalette()
                    return true
                }
                downK = slotAt(x, y)
                longDone = false
                curX = x
                curY = y
                if (downK >= 0) postDelayed(longPress, 380L)
            }
            MotionEvent.ACTION_MOVE -> {
                curX = x
                curY = y
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                val k1 = downK
                val k2 = slotAt(x, y)
                if (!longDone) {
                    if (!inv.hasCursor()) {
                        // pick up where the finger went down; a drag puts the stack where it came up
                        if (k1 >= 0) inv.click(k1)
                        if (inv.hasCursor() && k2 >= 0 && k2 != k1) inv.click(k2)
                    } else if (k2 >= 0) {
                        inv.click(k2)
                    }
                }
                downK = -1
                curX = x
                curY = y
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                downK = -1
            }
        }
        invalidate()
        return true
    }
}
