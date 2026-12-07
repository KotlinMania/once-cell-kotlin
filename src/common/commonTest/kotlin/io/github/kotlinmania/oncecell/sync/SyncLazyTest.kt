// port-lint: tests tests/it/sync_lazy.rs
package io.github.kotlinmania.oncecell.sync

import io.github.kotlinmania.rustlang.std.sync.nonpoison.mutex.Mutex
import kotlin.concurrent.atomics.AtomicInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class SyncLazyTest {
    @Test
    fun lazyNew() {
        val called = AtomicInt(0)
        val lazy =
            Lazy.new {
                called.fetchAndAdd(1)
                92
            }

        assertEquals(0, called.load())
        assertEquals(62, lazy.value - 30)
        assertEquals(1, called.load())
        assertEquals(62, Lazy.force(lazy) - 30)
        assertEquals(1, called.load())
    }

    @Test
    fun lazyDerefMut() {
        val called = AtomicInt(0)
        val x =
            Lazy.new {
                called.fetchAndAdd(1)
                intArrayOf(92)
            }
        assertEquals(0, called.load())

        val y = x.deref()[0] - 30
        assertEquals(62, y)
        assertEquals(1, called.load())

        val mutRef = x.derefMut()
        mutRef[0] /= 2
        assertEquals(46, x.value[0])
        assertEquals(1, called.load())
    }

    @Test
    fun lazyForceMut() {
        val called = AtomicInt(0)
        val x =
            Lazy.new {
                called.fetchAndAdd(1)
                AtomicInt(92)
            }
        assertEquals(0, called.load())
        val v = Lazy.forceMut(x)
        assertEquals(1, called.load())

        v.store(46)
        assertEquals(46, x.value.load())
        assertEquals(1, called.load())
    }

    @Test
    fun lazyGetMut() {
        val called = AtomicInt(0)
        val x =
            Lazy.new {
                called.fetchAndAdd(1)
                AtomicInt(92)
            }

        assertEquals(0, called.load())
        assertNull(Lazy.get(x))
        assertNull(Lazy.getMut(x))

        assertEquals(92, x.value.load())
        val mutRef = Lazy.getMut(x)!!
        assertEquals(1, called.load())

        mutRef.store(46)
        assertEquals(46, x.value.load())
        assertEquals(1, called.load())
    }

    @Test
    fun lazyDefault() {
        val called = AtomicInt(0)

        class Foo(
            var field: Int,
        )

        val lazy =
            Lazy.default {
                called.fetchAndAdd(1)
                Mutex.new(Foo(42))
            }

        assertEquals(0, called.load())
        lazy.value.lock().use { guard ->
            assertEquals(42, guard.value.field)
        }
        assertEquals(1, called.load())

        lazy.value.lock().use { guard ->
            guard.value.field = 21
        }
        lazy.value.lock().use { guard ->
            assertEquals(21, guard.value.field)
        }
        assertEquals(1, called.load())
    }

    @Test
    fun staticLazy() {
        val xs =
            Lazy.new {
                val acc = mutableListOf<Int>()
                acc += 1
                acc += 2
                acc += 3
                acc.toList()
            }
        assertEquals(listOf(1, 2, 3), xs.value)
        assertEquals(listOf(1, 2, 3), xs.value)
    }

    @Test
    fun staticLazyViaFn() {
        val cell = OnceCell.new<List<Int>>()

        fun xs(): List<Int> =
            cell.getOrInit {
                val acc = mutableListOf<Int>()
                acc += 1
                acc += 2
                acc += 3
                acc
            }

        assertEquals(listOf(1, 2, 3), xs())
        assertEquals(listOf(1, 2, 3), xs())
    }

    @Test
    fun lazyIntoValue() {
        val uninitialized = Lazy.new { 92 }
        assertIs<LazyValueResult.Initializer<Int>>(Lazy.intoValue(uninitialized))

        val initialized = Lazy.new { 92 }
        assertEquals(92, Lazy.force(initialized))
        val value = Lazy.intoValue(initialized)
        assertIs<LazyValueResult.Value<Int>>(value)
        assertEquals(92, value.value)
    }

    @Test
    fun lazyPoisoning() {
        val x = Lazy.new<String> { throw RuntimeException("kaboom") }
        repeat(2) {
            assertFailsWith<RuntimeException> { Lazy.force(x) }
        }
    }

    @Test
    fun arrrrrrrrrrrrrrrrrrrrrr() {
        val lazy: Lazy<String>
        run {
            val s = ""
            lazy = Lazy.new { s }
        }
        assertEquals("", lazy.value)
    }

    @Test
    fun lazyIsSyncSend() {
        val lazy = Lazy.new { "sync-send" }
        assertEquals("sync-send", lazy.value)
    }

    @Test
    fun debugFormatAndTypedLazyFacades() {
        val lazy = Lazy.new { 92 }
        assertEquals("Lazy { cell: OnceCell(Uninit), init: .. }", lazy.toString())
        assertEquals(92, lazy.value)
        assertEquals("Lazy { cell: OnceCell(92), init: .. }", lazy.toString())

        val strLazy = StringLazy.new { "computed-string" }
        assertNull(strLazy.get())
        assertEquals("computed-string", strLazy.value)
        assertEquals("computed-string", strLazy.get())

        val intLazy = IntLazy.new { 314 }
        assertNull(intLazy.get())
        assertEquals(314, intLazy.force())
        assertEquals(314, intLazy.get())
    }
}
