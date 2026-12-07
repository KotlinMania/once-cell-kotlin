// port-lint: tests tests/it/unsync_once_cell.rs
package io.github.kotlinmania.oncecell.unsync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UnsyncOnceCellTest {
    @Test
    fun onceCell() {
        val c = OnceCell.new<Int>()
        assertNull(c.get())
        c.getOrInit { 92 }
        assertEquals(92, c.get())

        c.getOrInit { error("Kabom!") }
        assertEquals(92, c.get())
    }

    @Test
    fun onceCellWithValue() {
        val cell = OnceCell.withValue(12)
        assertEquals(12, cell.get())
    }

    @Test
    fun onceCellGetMut() {
        val c = OnceCell.new<Int>()
        assertNull(c.getMut())
        c.set(90)
        val current = c.getMut()!!
        c.take()
        c.set(current + 2)
        assertEquals(92, c.getMut())
    }

    // onceCellDrop relies on deterministic RAII Drop on scope exit, which managed KMP GC does not perform synchronously.
    @Test
    fun onceCellDropEmpty() {
        val empty = OnceCell.new<String>()
        assertNull(empty.intoInner())
    }

    @Test
    fun clone() {
        val s = OnceCell.new<String>()
        val empty = s.copy()
        assertNull(empty.get())

        s.set("hello")
        val populated = s.copy()
        assertEquals("hello", populated.get())
    }

    @Test
    fun getOrTryInit() {
        val cell = OnceCell.new<String>()
        assertNull(cell.get())

        val thrown = runCatching { cell.getOrTryInit { error("boom!") } }
        assertTrue(thrown.isFailure)
        assertNull(cell.get())

        val failed = cell.getOrTryInit { Result.failure(IllegalStateException("nope")) }
        assertTrue(failed.isFailure)

        val ok = cell.getOrTryInit { Result.success("hello") }
        assertEquals(Result.success("hello"), ok)
        assertEquals("hello", cell.get())
    }

    @Test
    fun fromImpl() {
        assertEquals("value", OnceCell.withValue("value").get())
        assertNotEquals("bar", OnceCell.withValue("foo").get())
    }

    @Test
    fun partialeqImpl() {
        assertTrue(OnceCell.withValue("value") == OnceCell.withValue("value"))
        assertFalse(OnceCell.withValue("foo") == OnceCell.withValue("bar"))

        assertTrue(OnceCell.new<String>() == OnceCell.new<String>())
        assertFalse(OnceCell.new<String>() == OnceCell.withValue("value"))
    }

    @Test
    fun intoInner() {
        val empty = OnceCell.new<String>()
        assertNull(empty.intoInner())
        val cell = OnceCell.new<String>()
        cell.set("hello")
        assertEquals("hello", cell.intoInner())
    }

    @Test
    fun debugImpl() {
        val cell = OnceCell.new<List<String>>()
        assertEquals("OnceCell(Uninit)", cell.toString())
        cell.set(listOf("hello", "world"))
        assertEquals("OnceCell([hello, world])", cell.toString())
    }

    @Test
    fun reentrantInit() {
        val x = OnceCell.new<Int>()
        val ex =
            assertFailsWith<IllegalStateException> {
                x.getOrInit {
                    x.getOrInit { 92 }
                    62
                }
            }
        assertTrue(ex.message?.contains("reentrant init") == true)
    }

    @Test
    fun aliasingInGet() {
        val x = OnceCell.new<Int>()
        assertTrue(x.set(42).isOk)
        val atX = x.get()!!
        assertTrue(x.set(27).isErr)
        assertEquals(42, atX)
    }

    @Test
    fun arrrrrrrrrrrrrrrrrrrrrr() {
        val cell = OnceCell.new<String>()
        run {
            val s = ""
            assertTrue(cell.set(s).isOk)
        }
        assertEquals("", cell.get())
    }

    @Test
    fun unsyncStringAndIntOnceCellTypedFacades() {
        val strCell = StringOnceCell()
        assertNull(strCell.get())
        val firstSet = strCell.set("alpha")
        assertTrue(firstSet.isOk)
        assertNull(firstSet.error)
        val duplicateSet = strCell.set("beta")
        assertTrue(duplicateSet.isErr)
        assertEquals("beta", duplicateSet.error)
        val existingInsert = strCell.tryInsert("gamma")
        assertTrue(existingInsert.isExisting)
        assertEquals("alpha", existingInsert.current)
        assertEquals("gamma", existingInsert.value)
        assertEquals("alpha", strCell.take())
        assertNull(strCell.get())

        val intCell = IntOnceCell()
        assertEquals(92, intCell.getOrInit { 92 })
        assertEquals(92, intCell.intoInner())
    }
}
