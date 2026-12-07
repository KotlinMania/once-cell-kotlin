// port-lint: tests imp_cs.rs
package io.github.kotlinmania.oncecell.imp

import io.github.kotlinmania.oncecell.imp.cs.OnceCell
import kotlin.concurrent.atomics.AtomicInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImpCsTest {
    @Test
    fun smokeCriticalSectionOnceCell() {
        val cell = OnceCell.new<Int>()
        assertFalse(cell.isInitialized())
        assertNull(cell.getMut())

        val failed = cell.initialize { Result.failure(IllegalArgumentException("init error")) }
        assertTrue(failed.isFailure)
        assertFalse(cell.isInitialized())

        val calls = AtomicInt(0)
        repeat(4) {
            val res =
                cell.initialize {
                    calls.fetchAndAdd(1)
                    Result.success(92)
                }
            assertTrue(res.isSuccess)
        }
        assertEquals(1, calls.load())
        assertTrue(cell.isInitialized())
        assertEquals(92, cell.getUnchecked())
        assertEquals(92, cell.getMut())
        assertEquals(92, cell.intoInner())
    }

    @Test
    fun withValueAndEmptyIntoInner() {
        val empty = OnceCell.new<String>()
        assertNull(empty.intoInner())

        val preset = OnceCell.withValue("ready")
        assertTrue(preset.isInitialized())
        assertEquals("ready", preset.getUnchecked())
        assertEquals("ready", preset.intoInner())
    }
}
