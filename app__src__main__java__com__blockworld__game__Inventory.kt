package com.blockworld.game

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * The bag: 36 slots (0..8 are the hotbar, 9..35 the rest), a 2x2 craft grid (36..39), its result,
 * and the stack held by the finger. Every method is synchronized: the screen thread and the
 * render thread both use it. Breaking a block in survival adds it here, placing takes it away.
 */
class Inventory {
    /** What a slot holds, as the screens read it. */
    class Stack(val id: Int, val n: Int, val d: Int)

    companion object {
        const val SIZE = 36
        const val HOTBAR = 9
        const val CRAFT0 = 36
        const val CRAFT_N = 4
        /** Every slot the bag screen can touch: the bag and the craft grid. */
        const val TOTAL = 40
        /** The crafted result (take only). */
        const val RESULT = 40
    }

    private val sId = IntArray(TOTAL)
    private val sN = IntArray(TOTAL)
    private val sD = IntArray(TOTAL)
    private var rId = 0
    private var rN = 0
    private var cId = 0
    private var cN = 0
    private var cD = 0

    @Synchronized fun idAt(k: Int): Int = if (k in 0 until SIZE) sId[k] else 0

    @Synchronized fun countAt(k: Int): Int = if (k in 0 until SIZE) sN[k] else 0

    @Synchronized fun durAt(k: Int): Int = if (k in 0 until SIZE) sD[k] else 0

    @Synchronized fun slot(k: Int): Stack =
        if (k in 0 until TOTAL) Stack(sId[k], sN[k], sD[k]) else Stack(0, 0, 0)

    @Synchronized fun result(): Stack = Stack(rId, rN, Items.maxDur(rId))

    @Synchronized fun cursor(): Stack = Stack(cId, cN, cD)

    @Synchronized fun hasCursor(): Boolean = cId != 0

    private fun clear(k: Int) {
        sId[k] = 0
        sN[k] = 0
        sD[k] = 0
    }

    private fun put(k: Int, id: Int, n: Int, d: Int) {
        sId[k] = id
        sN[k] = n
        sD[k] = d
    }

    /** A weapon always carries its durability; other items have none. */
    private fun newDur(id: Int, d: Int): Int =
        if (Items.weapon(id) == null) 0 else if (d > 0) d else Items.maxDur(id)

    /** Puts n items into the bag, stacks first, then empty slots. Returns how many did not fit. */
    @Synchronized fun add(id: Int, n: Int = 1, d: Int = 0): Int {
        if (!Items.valid(id)) return n
        var left = n
        val max = Items.maxStack(id)
        if (max > 1) {
            for (k in 0 until SIZE) {
                if (left <= 0) break
                if (sId[k] == id && sN[k] < max) {
                    val m = Math.min(left, max - sN[k])
                    sN[k] += m
                    left -= m
                }
            }
        }
        for (k in 0 until SIZE) {
            if (left <= 0) break
            if (sId[k] == 0) {
                val m = Math.min(left, max)
                put(k, id, m, newDur(id, d))
                left -= m
            }
        }
        return left
    }

    /** Sets a bag slot to a stack (the creative palette uses it). */
    @Synchronized fun setSlot(k: Int, id: Int, n: Int) {
        if (k !in 0 until SIZE) return
        if (!Items.valid(id) || n <= 0) clear(k) else put(k, id, Math.min(n, Items.maxStack(id)), newDur(id, 0))
    }

    /** One item leaves a bag slot (placing a block). */
    @Synchronized fun takeOne(k: Int) {
        if (k !in 0 until SIZE || sId[k] == 0) return
        sN[k] -= 1
        if (sN[k] <= 0) clear(k)
    }

    /** One hit with the weapon in slot k. Returns true when the weapon broke. */
    @Synchronized fun damage(k: Int): Boolean {
        if (k !in 0 until SIZE || sId[k] == 0 || Items.weapon(sId[k]) == null) return false
        sD[k] -= 1
        if (sD[k] > 0) return false
        clear(k)
        return true
    }

    /** How many items of this id still fit in the bag. */
    private fun capacity(id: Int): Int {
        var c = 0
        val max = Items.maxStack(id)
        for (k in 0 until SIZE) {
            if (sId[k] == 0) c += max
            else if (sId[k] == id) c += max - sN[k]
        }
        return c
    }

    /** A tap on slot k: pick the stack up, put it down, merge it, or swap. Taps on the result take it. */
    @Synchronized fun click(k: Int) {
        if (k == RESULT) {
            takeResult(false)
            return
        }
        if (k !in 0 until TOTAL) return
        if (cId == 0) {
            if (sId[k] != 0) {
                cId = sId[k]
                cN = sN[k]
                cD = sD[k]
                clear(k)
            }
        } else if (sId[k] == 0) {
            put(k, cId, cN, cD)
            cId = 0
            cN = 0
            cD = 0
        } else if (sId[k] == cId && Items.maxStack(cId) > 1) {
            val m = Math.min(cN, Items.maxStack(cId) - sN[k])
            sN[k] += m
            cN -= m
            if (cN <= 0) {
                cId = 0
                cN = 0
                cD = 0
            }
        } else {
            val oId = sId[k]
            val oN = sN[k]
            val oD = sD[k]
            put(k, cId, cN, cD)
            cId = oId
            cN = oN
            cD = oD
        }
        if (k >= CRAFT0) recompute()
    }

    /** Long press: the whole stack goes to the other part of the bag (or from the craft grid to the bag). */
    @Synchronized fun quickMove(k: Int) {
        if (k == RESULT) {
            takeResult(true)
            return
        }
        if (k !in 0 until TOTAL || sId[k] == 0) return
        val range: IntRange = when {
            k < HOTBAR -> HOTBAR until SIZE
            k < SIZE -> 0 until HOTBAR
            else -> 0 until SIZE
        }
        val id = sId[k]
        val max = Items.maxStack(id)
        val d = sD[k]
        var left = sN[k]
        if (max > 1) {
            for (j in range) {
                if (left <= 0) break
                if (sId[j] == id && sN[j] < max) {
                    val m = Math.min(left, max - sN[j])
                    sN[j] += m
                    left -= m
                }
            }
        }
        for (j in range) {
            if (left <= 0) break
            if (sId[j] == 0) {
                val m = Math.min(left, max)
                put(j, id, m, newDur(id, d))
                left -= m
            }
        }
        if (left <= 0) clear(k) else sN[k] = left
        if (k >= CRAFT0) recompute()
    }

    private fun craftIds(): IntArray = IntArray(CRAFT_N) { sId[CRAFT0 + it] }

    private fun craftCounts(): IntArray = IntArray(CRAFT_N) { sN[CRAFT0 + it] }

    private fun recompute() {
        val r = Items.findRecipe(craftIds(), craftCounts())
        rId = r?.result ?: 0
        rN = r?.count ?: 0
    }

    /** Takes the crafted item: to the hand, or straight into the bag. The ingredients are used up. */
    private fun takeResult(toBag: Boolean) {
        val r = Items.findRecipe(craftIds(), craftCounts()) ?: return
        if (toBag) {
            if (capacity(r.result) < r.count) return
            add(r.result, r.count, Items.maxDur(r.result))
        } else {
            if (cId == 0) {
                cId = r.result
                cN = r.count
                cD = Items.maxDur(r.result)
            } else if (cId == r.result && Items.maxStack(cId) - cN >= r.count) {
                cN += r.count
            } else {
                return
            }
        }
        for (j in r.inputs.indices) {
            var left = r.amounts[j]
            for (k in CRAFT0 until TOTAL) {
                if (left <= 0) break
                if (sId[k] == r.inputs[j]) {
                    val m = Math.min(left, sN[k])
                    sN[k] -= m
                    left -= m
                    if (sN[k] <= 0) clear(k)
                }
            }
        }
        recompute()
    }

    /** Closing the bag: the craft grid and the item in the hand go back into the bag. */
    @Synchronized fun returnPending() {
        for (k in CRAFT0 until TOTAL) {
            if (sId[k] != 0) {
                val left = add(sId[k], sN[k], sD[k])
                if (left <= 0) {
                    clear(k)
                } else {
                    sN[k] = left
                }
            }
        }
        if (cId != 0) {
            val left = add(cId, cN, cD)
            if (left <= 0) {
                cId = 0
                cN = 0
                cD = 0
            } else {
                cN = left
            }
        }
        recompute()
    }

    /** The bag as numbers: ids, counts, durabilities (bag slots only). */
    @Synchronized fun exportBag(): IntArray {
        val out = IntArray(SIZE * 3)
        for (k in 0 until SIZE) {
            out[k] = sId[k]
            out[SIZE + k] = sN[k]
            out[SIZE * 2 + k] = sD[k]
        }
        return out
    }

    @Synchronized fun importBag(a: IntArray) {
        for (k in 0 until SIZE) {
            val id = a[k]
            val n = a[SIZE + k]
            val d = a[SIZE * 2 + k]
            if (!Items.valid(id) || n <= 0) {
                clear(k)
            } else {
                put(k, id, Math.min(n, Items.maxStack(id)), newDur(id, d))
            }
        }
    }
}

/** Saves the bag in inventory.dat and gives a first bag to a new world. */
object InventoryStore {
    private const val MAGIC = 0x42574931

    private fun file(ctx: Context): File = File(ctx.filesDir, "inventory.dat")

    fun delete(ctx: Context) {
        try {
            file(ctx).delete()
        } catch (t: Throwable) {
            Log.e("BlockWorld", "inventory delete failed", t)
        }
    }

    fun save(ctx: Context, inv: Inventory) {
        try {
            val data = inv.exportBag()
            val tmp = File(ctx.filesDir, "inventory.tmp")
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { out ->
                out.writeInt(MAGIC)
                for (v in data) out.writeInt(v)
            }
            val dst = file(ctx)
            if (dst.exists()) dst.delete()
            tmp.renameTo(dst)
        } catch (t: Throwable) {
            Log.e("BlockWorld", "inventory save failed", t)
        }
    }

    /** Reads the saved bag. Returns false when there is none, or it cannot be read. */
    fun load(ctx: Context, inv: Inventory): Boolean {
        val f = file(ctx)
        if (!f.exists()) return false
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(f))).use { inp ->
                if (inp.readInt() != MAGIC) {
                    false
                } else {
                    val data = IntArray(Inventory.SIZE * 3) { inp.readInt() }
                    inv.importBag(data)
                    true
                }
            }
        } catch (t: Throwable) {
            Log.e("BlockWorld", "inventory load failed", t)
            false
        }
    }

    /**
     * The first bag of a world. Players of version 0.7 keep their old hotbar (block ids kept in the
     * preferences); a new player gets a small kit of building blocks.
     */
    fun starter(inv: Inventory, prefs: SharedPreferences) {
        val old = prefs.getString("hotbar", null)
        if (old != null) {
            prefs.edit().remove("hotbar").apply()
            try {
                val parts = old.split(",")
                if (parts.size == 9) {
                    for (i in 0 until 9) {
                        val b = parts[i].trim().toInt()
                        if (b > 0 && b < Blk.COUNT && b != Blk.WATER && b != Blk.BEDROCK) inv.setSlot(i, b, 32)
                    }
                }
            } catch (e: Exception) {
                // the old hotbar could not be read: the bag stays empty
            }
            return
        }
        inv.add(Blk.DIRT, 32)
        inv.add(Blk.COBBLE, 32)
        inv.add(Blk.PLANKS, 16)
        inv.add(Blk.WOOD, 16)
        inv.add(Blk.STONE, 16)
    }
}
