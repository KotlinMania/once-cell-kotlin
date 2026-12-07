package io.github.kotlinmania.oncecell

import io.github.kotlinmania.oncecell.race.OnceBool
import io.github.kotlinmania.oncecell.race.OnceBox
import io.github.kotlinmania.oncecell.race.OnceNonZeroUsize
import io.github.kotlinmania.oncecell.race.OnceRef
import io.github.kotlinmania.oncecell.sync.Lazy
import io.github.kotlinmania.oncecell.sync.OnceCell
import io.github.kotlinmania.rustlang.std.sync.barrier.Barrier
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.github.kotlinmania.oncecell.imp.cs.OnceCell as CsOnceCell
import io.github.kotlinmania.oncecell.imp.pl.OnceCell as PlOnceCell
import io.github.kotlinmania.oncecell.imp.std.OnceCell as StdImpOnceCell

private fun spawnWorker(
    failure: AtomicReference<Throwable?>,
    block: () -> Unit,
): Thread =
    thread(start = false, block = block).apply {
        setUncaughtExceptionHandler { _, throwable ->
            failure.compareAndSet(null, throwable)
        }
        start()
    }

private fun runConcurrentWorkers(
    threadCount: Int,
    body: (Int) -> Unit,
) {
    val startBarrier = Barrier.new(threadCount)
    val failure = AtomicReference<Throwable?>(null)
    val workers =
        List(threadCount) { idx ->
            spawnWorker(failure) {
                startBarrier.wait()
                body(idx)
            }
        }
    workers.forEach { it.join() }
    failure.load()?.let { throw it }
}

class OnceCellMultithreadedJvmTest {
    @Test
    fun syncOnceCellWaitAndGetDoesNotBlockAcrossThreads() {
        val cell = OnceCell.new<String>()
        val enterInit = Barrier.new(2)
        val finishInit = Barrier.new(2)
        val observedNullDuringInit = AtomicInt(0)
        val waitedValue = AtomicReference<String?>(null)
        val failure = AtomicReference<Throwable?>(null)

        val initJob =
            spawnWorker(failure) {
                cell.getOrInit {
                    enterInit.wait()
                    finishInit.wait()
                    "hello-across-threads"
                }
            }

        enterInit.wait()
        if (cell.get() == null) {
            observedNullDuringInit.store(1)
        }

        val waiterJob =
            spawnWorker(failure) {
                waitedValue.store(cell.wait())
            }

        finishInit.wait()
        initJob.join()
        waiterJob.join()
        failure.load()?.let { throw it }

        assertEquals(1, observedNullDuringInit.load())
        assertEquals("hello-across-threads", waitedValue.load())
        assertEquals("hello-across-threads", cell.get())
    }

    @Test
    fun syncOnceCellBarrierStampedeStress() {
        val nThreads = 8
        val nCells = 40
        val cells = List(nCells) { Pair(Barrier.new(nThreads), OnceCell.new<Int>()) }

        runConcurrentWorkers(nThreads) { tid ->
            for ((index, entry) in cells.withIndex()) {
                val (barrier, cell) = entry
                barrier.wait()
                val observed =
                    if (tid % 2 == 0) {
                        cell.wait()
                    } else {
                        cell.getOrInit { index }
                    }
                assertEquals(index, observed)
            }
        }
    }

    @Test
    fun syncLazyConcurrentSingleEvaluation() {
        val initCalls = AtomicInt(0)
        val barrier = Barrier.new(8)
        val lazy =
            Lazy.new {
                initCalls.fetchAndAdd(1)
                List(5) { it * it }
            }

        runConcurrentWorkers(8) {
            barrier.wait()
            assertEquals(listOf(0, 1, 4, 9, 16), lazy.value)
        }
        assertEquals(1, initCalls.load())
    }

    @Test
    fun raceCellsBarrierFirstWinsContention() {
        val usizeCell = OnceNonZeroUsize.new()
        val b1 = Barrier.new(2)
        val b2 = Barrier.new(2)
        val b3 = Barrier.new(2)

        runConcurrentWorkers(2) { tid ->
            if (tid == 0) {
                val r1 =
                    usizeCell.getOrInit {
                        b1.wait()
                        b2.wait()
                        92uL
                    }
                assertEquals(92uL, r1)
                b3.wait()
            } else {
                b1.wait()
                val r2 =
                    usizeCell.getOrInit {
                        b2.wait()
                        b3.wait()
                        62uL
                    }
                assertEquals(92uL, r2)
            }
        }
        assertEquals(92uL, usizeCell.get())

        val boxCell = OnceBox.new<String>()
        val boxBarrier = Barrier.new(8)
        val invocations = AtomicInt(0)
        runConcurrentWorkers(8) { tid ->
            val value =
                boxCell.getOrInit {
                    invocations.fetchAndAdd(1)
                    boxBarrier.wait()
                    "winner-$tid"
                }
            assertEquals(boxCell.get(), value)
        }
        assertEquals(8, invocations.load())

        val boolCell = OnceBool.new()
        val refCell = OnceRef.new<String>()
        runConcurrentWorkers(8) { tid ->
            boolCell.getOrInit { tid % 2 == 0 }
            refCell.getOrInit { "ref-$tid" }
        }
        assertTrue(boolCell.get() != null)
        assertTrue(refCell.get() != null)
    }

    @Test
    fun impBackendsMultithreadedContention() {
        val stdCell = StdImpOnceCell.new<Int>()
        val plCell = PlOnceCell.new<Int>()
        val csCell = CsOnceCell.new<Int>()
        val stdRuns = AtomicInt(0)
        val plRuns = AtomicInt(0)
        val csRuns = AtomicInt(0)

        runConcurrentWorkers(8) { tid ->
            if (tid == 0) {
                stdCell.initialize {
                    stdRuns.fetchAndAdd(1)
                    Result.success(101)
                }
                plCell.initialize {
                    plRuns.fetchAndAdd(1)
                    Result.success(202)
                }
            } else {
                stdCell.wait()
                plCell.wait()
            }
            csCell.initialize {
                csRuns.fetchAndAdd(1)
                Result.success(303)
            }
        }

        assertEquals(1, stdRuns.load())
        assertEquals(101, stdCell.getUnchecked())
        assertEquals(1, plRuns.load())
        assertEquals(202, plCell.getUnchecked())
        assertEquals(1, csRuns.load())
        assertEquals(303, csCell.getUnchecked())
    }

    @Test
    fun publishedJvmBinaryCompatibilityBridges() {
        val cell = OnceCell.new<String>()
        assertNull(cell.get())

        val initFn: () -> String = { "compat-ok" }
        val getOrInitMethod = OnceCell::class.java.getMethod("getOrInit", Function0::class.java)
        val initialized = getOrInitMethod.invoke(cell, initFn)
        assertEquals("compat-ok", initialized)
        assertEquals("compat-ok", cell.get())

        val tryCell = OnceCell.new<String>()
        val tryInitFn: () -> Result<String> = { Result.success("try-compat-ok") }
        val getOrTryInitMethod = OnceCell::class.java.getMethod("getOrTryInit-IoAF18A", Function0::class.java)
        val tryInitialized = getOrTryInitMethod.invoke(tryCell, tryInitFn)
        assertEquals("try-compat-ok", tryInitialized)
        assertEquals("try-compat-ok", tryCell.get())

        val companionInstance = Lazy.Companion
        val lazyFn: () -> Int = { 777 }
        val lazyNewMethod = companionInstance::class.java.getMethod("new", Function0::class.java)
        val lazyInstance = lazyNewMethod.invoke(companionInstance, lazyFn) as Lazy<*>
        assertEquals(777, lazyInstance.value)
    }
}
