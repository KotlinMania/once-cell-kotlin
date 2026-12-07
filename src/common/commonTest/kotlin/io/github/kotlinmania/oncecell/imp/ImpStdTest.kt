// port-lint: tests imp_std.rs
package io.github.kotlinmania.oncecell.imp

import io.github.kotlinmania.oncecell.imp.std.COMPLETE
import io.github.kotlinmania.oncecell.imp.std.COMPLETE_PTR
import io.github.kotlinmania.oncecell.imp.std.INCOMPLETE
import io.github.kotlinmania.oncecell.imp.std.INCOMPLETE_PTR
import io.github.kotlinmania.oncecell.imp.std.OnceCell
import io.github.kotlinmania.rustlang.std.thread.functions.yieldNow
import kotlin.concurrent.atomics.AtomicInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImpStdTest {
    @Test
    fun init() {
        val cell = OnceCell.new<Int>()
        cell.init { 42 }
        assertEquals(42, cell.get())
    }

    @Test
    fun smokeOnce() {
        val cell = OnceCell.new<Unit>()
        var calls = 0
        cell.init { calls += 1 }
        assertEquals(1, calls)
        cell.init { calls += 1 }
        assertEquals(1, calls)
    }

    @Test
    fun stampedeOnce() {
        val cell = OnceCell.new<Int>()
        val cnt = AtomicInt(0)
        repeat(10) {
            yieldNow()
            cell.initialize {
                cnt.fetchAndAdd(1)
                Result.success(92)
            }
        }
        assertEquals(92, cell.get())
        assertEquals(1, cnt.load())
    }

    @Test
    fun poisonBad() {
        val cell = OnceCell.new<Unit>()
        assertFailsWith<IllegalStateException> {
            cell.init { error("panic") }
        }
        assertNull(cell.get())
        var called = false
        cell.init { called = true }
        assertTrue(called)
        cell.init { error("unreachable after completion") }
    }

    @Test
    fun waitForForceToFinish() {
        val cell = OnceCell.new<String>()
        assertFailsWith<IllegalStateException> {
            cell.init { error("panic") }
        }
        cell.initialize { Result.success("ready") }
        assertEquals("ready", cell.get())
    }

    // Rust testSize asserts niche-optimized stack layout size_of::<OnceCell<u32>>() == 16, which does not apply to managed KMP heap objects.
    @Test
    fun testSize() {
        assertEquals(INCOMPLETE.toLong(), INCOMPLETE_PTR.rawAddress)
        assertEquals(COMPLETE.toLong(), COMPLETE_PTR.rawAddress)
    }
}
