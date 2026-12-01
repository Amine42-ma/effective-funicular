package com.blockworld.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** A solid ARGB colour from its red, green and blue parts. */
fun solidColor(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

/**
 * Things that are not blocks: the materials, the weapons made from them and the crafting recipes.
 * Block ids stay below Blk.COUNT (59); item ids start at 64, so every stack is either a block or an item.
 */
object Items {
    const val STICK = 64
    const val COAL = 65
    const val IRON = 66
    const val GOLD = 67
    const val DIAMOND = 68

    const val SWORD_STONE = 80
    const val SWORD_IRON = 81
    const val SWORD_DIAMOND = 82
    const val BLADE_OBSIDIAN = 83
    const val AXE_BASALT = 84
    const val HAMMER_GOLD = 85
    const val SPEAR_AMBER = 86

    /** Every id is below this. */
    const val LIMIT = 96

    /** Kinds of hand: they change the look of the swing and of the hit. */
    const val KIND_FIST = 0
    const val KIND_SWORD = 1
    const val KIND_AXE = 2
    const val KIND_HAMMER = 3
    const val KIND_SPEAR = 4

    /** Bare hands. */
    const val FIST_DAMAGE = 3f
    const val FIST_COOLDOWN = 0.35f
    const val FIST_REACH = 3.8

    class Weapon(
        val name: String,
        val damage: Float,
        val cooldown: Float,
        val reach: Double,
        val durability: Int,
        val kind: Int,
        val blade: Int,
        val accent: Int
    )

    /** A shapeless recipe: the inputs may be in any cell of the 2x2 grid. */
    class Recipe(val inputs: IntArray, val amounts: IntArray, val result: Int, val count: Int)

    private val weapons = arrayOfNulls<Weapon>(LIMIT)
    private val names = Array(LIMIT) { "" }
    private val recipes = ArrayList<Recipe>()

    private fun defWeapon(id: Int, w: Weapon) {
        weapons[id] = w
        names[id] = w.name
    }

    private fun recipe(parts: List<Pair<Int, Int>>, result: Int, count: Int) {
        recipes.add(
            Recipe(
                IntArray(parts.size) { parts[it].first },
                IntArray(parts.size) { parts[it].second },
                result,
                count
            )
        )
    }

    init {
        names[STICK] = "عصا"
        names[COAL] = "فحم"
        names[IRON] = "قضيب حديد"
        names[GOLD] = "قضيب ذهب"
        names[DIAMOND] = "ألماسة"

        defWeapon(SWORD_STONE, Weapon("سيف حجري", 4f, 0.45f, 3.8, 131, KIND_SWORD, solidColor(160, 164, 170), solidColor(96, 96, 104)))
        defWeapon(SWORD_IRON, Weapon("سيف حديد", 6f, 0.42f, 3.8, 250, KIND_SWORD, solidColor(220, 222, 228), solidColor(150, 150, 160)))
        defWeapon(SWORD_DIAMOND, Weapon("سيف ألماس", 8f, 0.38f, 3.8, 1561, KIND_SWORD, solidColor(120, 230, 232), solidColor(60, 130, 160)))
        defWeapon(BLADE_OBSIDIAN, Weapon("نصل السبج", 9f, 0.5f, 3.8, 600, KIND_SWORD, solidColor(54, 32, 74), solidColor(170, 90, 220)))
        defWeapon(AXE_BASALT, Weapon("فأس البازلت", 7f, 0.7f, 3.6, 400, KIND_AXE, solidColor(74, 74, 82), solidColor(130, 130, 140)))
        defWeapon(HAMMER_GOLD, Weapon("مطرقة الذهب", 10f, 1.1f, 3.6, 300, KIND_HAMMER, solidColor(242, 194, 48), solidColor(176, 124, 26)))
        defWeapon(SPEAR_AMBER, Weapon("رمح الكهرمان", 5f, 0.6f, 5.2, 350, KIND_SPEAR, solidColor(232, 160, 58), solidColor(140, 80, 30)))

        recipe(listOf(Blk.PLANKS to 1), STICK, 2)
        recipe(listOf(Blk.COBBLE to 2, STICK to 1), SWORD_STONE, 1)
        recipe(listOf(IRON to 2, STICK to 1), SWORD_IRON, 1)
        recipe(listOf(DIAMOND to 2, STICK to 1), SWORD_DIAMOND, 1)
        recipe(listOf(Blk.OBSIDIAN to 2, GOLD to 1, STICK to 1), BLADE_OBSIDIAN, 1)
        recipe(listOf(Blk.BASALT to 3, STICK to 1), AXE_BASALT, 1)
        recipe(listOf(GOLD to 3, STICK to 1), HAMMER_GOLD, 1)
        recipe(listOf(Blk.AMBER to 2, STICK to 2), SPEAR_AMBER, 1)
    }

    /** The weapon with this id, or null for blocks and other items. */
    fun weapon(id: Int): Weapon? = if (id in 0 until LIMIT) weapons[id] else null

    fun isBlock(id: Int): Boolean = id > 0 && id < Blk.COUNT

    /** True for every block and every item that exists. */
    fun valid(id: Int): Boolean = isBlock(id) || (id in 0 until LIMIT && names[id].isNotEmpty())

    fun name(id: Int): String = when {
        isBlock(id) -> Blk.name(id)
        id in 0 until LIMIT -> names[id]
        else -> ""
    }

    fun maxStack(id: Int): Int = if (weapon(id) != null) 1 else 64

    fun maxDur(id: Int): Int = weapon(id)?.durability ?: 0

    /** The item that breaking this block gives (0 for none). */
    fun dropOf(b: Int): Int = when (b) {
        Blk.AIR, Blk.WATER, Blk.LAVA, Blk.BEDROCK, Blk.TALLGRASS,
        Blk.LEAVES, Blk.JUNGLELEAVES, Blk.SPRUCE -> 0
        Blk.GRASS, Blk.SNOWGRASS -> Blk.DIRT
        Blk.STONE -> Blk.COBBLE
        Blk.COAL -> COAL
        Blk.IRON -> IRON
        Blk.GOLD -> GOLD
        Blk.DIAMOND -> DIAMOND
        else -> b
    }

    /** The recipe that uses exactly these ingredients (ids and counts of the 2x2 grid), or null. */
    fun findRecipe(ids: IntArray, counts: IntArray): Recipe? {
        var total = 0
        for (i in ids.indices) {
            if (ids[i] != 0) total += counts[i]
        }
        if (total == 0) return null
        for (r in recipes) {
            var need = 0
            for (a in r.amounts) need += a
            if (need != total) continue
            var ok = true
            for (j in r.inputs.indices) {
                var have = 0
                for (i in ids.indices) {
                    if (ids[i] == r.inputs[j]) have += counts[i]
                }
                if (have != r.amounts[j]) {
                    ok = false
                    break
                }
            }
            if (ok) return r
        }
        return null
    }
}

/**
 * Pictures of the items, drawn with paths (no texture needed). A weapon is drawn diagonally:
 * the grip at the bottom left, the tip at the top right, so a swing turns it around that grip.
 */
object ItemIcons {
    private val cache = HashMap<Int, Bitmap>()
    private val OUTLINE = solidColor(34, 26, 20)
    private val HANDLE = solidColor(120, 78, 42)

    fun get(id: Int, size: Int): Bitmap {
        val key = id * 4096 + size
        val c = cache[key]
        if (c != null) return c
        val bmp = render(id, size)
        cache[key] = bmp
        return bmp
    }

    private fun render(id: Int, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val s = size.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val w = Items.weapon(id)
        if (w != null) {
            drawWeapon(c, p, s, w)
        } else if (id == Items.STICK) {
            bar(c, p, s, 0.2f, 0.8f, 0.8f, 0.2f, 0.14f, solidColor(150, 98, 52))
        } else if (id == Items.COAL) {
            poly(c, p, s, solidColor(44, 44, 50), 0.30f, 0.30f, 0.70f, 0.26f, 0.80f, 0.60f, 0.60f, 0.78f, 0.28f, 0.72f, 0.20f, 0.46f)
            dot(c, p, s, 0.40f, 0.42f, 0.05f, solidColor(90, 90, 98))
        } else if (id == Items.IRON) {
            ingot(c, p, s, solidColor(214, 214, 222))
        } else if (id == Items.GOLD) {
            ingot(c, p, s, solidColor(242, 194, 48))
        } else if (id == Items.DIAMOND) {
            poly(c, p, s, solidColor(120, 230, 232), 0.50f, 0.12f, 0.84f, 0.42f, 0.50f, 0.90f, 0.16f, 0.42f)
            plain(c, p, s, 0.16f, 0.42f, 0.84f, 0.42f, 0.03f, solidColor(200, 255, 255))
        }
        return out
    }

    private fun drawWeapon(c: Canvas, p: Paint, s: Float, w: Items.Weapon) {
        when (w.kind) {
            Items.KIND_AXE -> {
                bar(c, p, s, 0.14f, 0.90f, 0.56f, 0.48f, 0.10f, HANDLE)
                poly(c, p, s, w.blade, 0.50f, 0.52f, 0.68f, 0.22f, 0.92f, 0.12f, 0.88f, 0.46f, 0.62f, 0.62f)
                plain(c, p, s, 0.70f, 0.30f, 0.84f, 0.20f, 0.035f, w.accent)
            }
            Items.KIND_HAMMER -> {
                bar(c, p, s, 0.14f, 0.88f, 0.56f, 0.46f, 0.10f, HANDLE)
                c.save()
                c.rotate(45f, 0.68f * s, 0.34f * s)
                val r = RectF(0.44f * s, 0.21f * s, 0.92f * s, 0.47f * s)
                p.style = Paint.Style.FILL
                p.color = w.blade
                c.drawRoundRect(r, 0.05f * s, 0.05f * s, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 0.035f * s
                p.color = OUTLINE
                c.drawRoundRect(r, 0.05f * s, 0.05f * s, p)
                c.restore()
            }
            Items.KIND_SPEAR -> {
                bar(c, p, s, 0.06f, 0.94f, 0.80f, 0.20f, 0.07f, HANDLE)
                poly(c, p, s, w.blade, 0.96f, 0.04f, 0.87f, 0.31f, 0.69f, 0.13f)
                bar(c, p, s, 0.73f, 0.27f, 0.83f, 0.17f, 0.05f, w.accent)
            }
            else -> {
                bar(c, p, s, 0.16f, 0.84f, 0.34f, 0.66f, 0.12f, HANDLE)
                poly(c, p, s, w.blade, 0.30f, 0.60f, 0.40f, 0.70f, 0.92f, 0.08f)
                plain(c, p, s, 0.42f, 0.64f, 0.80f, 0.26f, 0.025f, 0xFFFFFFFF.toInt())
                bar(c, p, s, 0.255f, 0.575f, 0.425f, 0.745f, 0.07f, w.accent)
                dot(c, p, s, 0.15f, 0.85f, 0.065f, w.accent)
            }
        }
    }

    private fun ingot(c: Canvas, p: Paint, s: Float, color: Int) {
        poly(c, p, s, color, 0.14f, 0.62f, 0.28f, 0.36f, 0.72f, 0.36f, 0.86f, 0.62f, 0.72f, 0.80f, 0.28f, 0.80f)
        plain(c, p, s, 0.32f, 0.46f, 0.66f, 0.46f, 0.05f, 0x90FFFFFF.toInt())
    }

    /** A filled polygon with a dark outline; v holds x, y pairs in units of the icon size. */
    private fun poly(c: Canvas, p: Paint, s: Float, color: Int, vararg v: Float) {
        val path = Path()
        path.moveTo(v[0] * s, v[1] * s)
        var i = 2
        while (i + 1 < v.size) {
            path.lineTo(v[i] * s, v[i + 1] * s)
            i += 2
        }
        path.close()
        p.style = Paint.Style.FILL
        p.color = color
        c.drawPath(path, p)
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = 0.035f * s
        p.color = OUTLINE
        c.drawPath(path, p)
    }

    /** A thick stroke with a dark outline. */
    private fun bar(c: Canvas, p: Paint, s: Float, x0: Float, y0: Float, x1: Float, y1: Float, w: Float, color: Int) {
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = (w + 0.05f) * s
        p.color = OUTLINE
        c.drawLine(x0 * s, y0 * s, x1 * s, y1 * s, p)
        p.strokeWidth = w * s
        p.color = color
        c.drawLine(x0 * s, y0 * s, x1 * s, y1 * s, p)
    }

    /** A thin stroke without outline (highlights, edges). */
    private fun plain(c: Canvas, p: Paint, s: Float, x0: Float, y0: Float, x1: Float, y1: Float, w: Float, color: Int) {
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = w * s
        p.color = color
        c.drawLine(x0 * s, y0 * s, x1 * s, y1 * s, p)
    }

    private fun dot(c: Canvas, p: Paint, s: Float, x: Float, y: Float, r: Float, color: Int) {
        p.style = Paint.Style.FILL
        p.color = color
        c.drawCircle(x * s, y * s, r * s, p)
    }
}
