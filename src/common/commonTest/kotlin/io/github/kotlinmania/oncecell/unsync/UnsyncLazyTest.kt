// port-lint: tests tests/it/unsync_lazy.rs
package io.github.kotlinmania.oncecell.unsync

import io.github.kotlinmania.rustlang.std.sync.nonpoison.mutex.Mutex
import kotlin.concurrent.atomics.AtomicInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class UnsyncLazyTest {
    @Test
    fun lazyNew() {
        val called = AtomicInt(0)
        val x =
            Lazy.new {
                called.fetchAndAdd(1)
                92
            }

        assertEquals(0, called.load())

        val y = x.value - 30
        assertEquals(62, y)
        assertEquals(1, called.load())

        val y2 = x() - 30
        assertEquals(62, y2)
        assertEquals(1, called.load())

        assertEquals(62, Lazy.force(x) - 30)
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
    fun lazyIntoValue() {
        val uninit = Lazy.new<Int> { error("unreachable") }
        assertIs<LazyValueResult.Initializer<Int>>(Lazy.intoValue(uninit))

        val init = Lazy.new { 92 }
        assertEquals(92, Lazy.force(init))
        val value = Lazy.intoValue(init)
        assertIs<LazyValueResult.Value<Int>>(value)
        assertEquals(92, value.value)
    }

    @Test
    fun lazyPoisoning() {
        val x = Lazy.new<String> { error("kaboom") }
        repeat(2) {
            assertFailsWith<IllegalStateException> { x.value }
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
    fun debugFormatAndTypedLazyFacades() {
        val lazy = Lazy.new { 92 }
        assertEquals("Lazy { cell: OnceCell(Uninit), init: .. }", lazy.toString())
        assertEquals(92, lazy.value)
        assertEquals("Lazy { cell: OnceCell(92), init: .. }", lazy.toString())

        val strLazy = StringLazy.new { "unsync-string" }
        assertNull(strLazy.get())
        assertEquals("unsync-string", strLazy.value)
        assertEquals("unsync-string", strLazy.get())

        val intLazy = IntLazy.new { 271 }
        assertNull(intLazy.get())
        assertEquals(271, intLazy.force())
        assertEquals(271, intLazy.get())
    }
}
