// port-lint: source imp_pl.rs
package io.github.kotlinmania.oncecell.imp.pl

import io.github.kotlinmania.rustlang.core.cell.UnsafeCell
import io.github.kotlinmania.rustlang.core.sync.atomic.AtomicU8
import io.github.kotlinmania.rustlang.core.sync.atomic.Ordering
import io.github.kotlinmania.rustlang.core.sync.atomic.compareExchangeWeak
import io.github.kotlinmania.rustlang.core.sync.atomic.fetchAdd
import io.github.kotlinmania.rustlang.core.sync.atomic.load
import io.github.kotlinmania.rustlang.core.sync.atomic.new
import io.github.kotlinmania.rustlang.core.sync.atomic.store
import io.github.kotlinmania.rustlang.std.sys.sync.futex.Futex
import io.github.kotlinmania.rustlang.std.sys.sync.futex.futexWait
import io.github.kotlinmania.rustlang.std.sys.sync.futex.futexWakeAll
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

internal const val INCOMPLETE: UByte = 0x0u
internal const val RUNNING: UByte = 0x1u
internal const val COMPLETE: UByte = 0x2u

internal class Guard(
    internal val state: AtomicU8,
    internal val waiters: Futex,
    internal var newState: UByte,
) : AutoCloseable {
    private var dropped: Boolean = false

    override fun close() {
        drop()
    }

    public fun drop() {
        if (dropped) {
            return
        }
        dropped = true
        state.store(newState, Ordering.Release)
        waiters.fetchAdd(1u, Ordering.AcqRel)
        futexWakeAll(waiters)
    }
}

internal fun initializeInner(
    state: AtomicU8,
    waiters: Futex,
    init: () -> Boolean,
) {
    while (true) {
        when (val exchange = state.compareExchangeWeak(INCOMPLETE, RUNNING, Ordering.Acquire, Ordering.Acquire)) {
            is RustResult.Ok -> {
                Guard(state = state, waiters = waiters, newState = INCOMPLETE).use { guard ->
                    if (init()) {
                        guard.newState = COMPLETE
                    }
                }
                return
            }

            is RustResult.Err -> {
                when (exchange.value) {
                    COMPLETE -> {
                        return
                    }

                    RUNNING -> {
                        val seq = waiters.load(Ordering.Acquire)
                        if (state.load(Ordering.Acquire) == RUNNING) {
                            futexWait(waiters, seq, null)
                        }
                    }

                    INCOMPLETE -> {
                        continue
                    }

                    else -> {
                        check(false)
                    }
                }
            }
        }
    }
}

internal class OnceCell<T : Any> private constructor(
    initial: T?,
) {
    private val state: AtomicU8 = AtomicU8.new(if (initial == null) INCOMPLETE else COMPLETE)
    private val waiters: Futex = Futex.new(0u)
    private val value: UnsafeCell<T?> = UnsafeCell.new(initial)

    public constructor() : this(null)

    /**
     * Synchronizes with store to value via Release / Acquire.
     */
    public fun isInitialized(): Boolean = state.load(Ordering.Acquire) == COMPLETE

    /**
     * Synchronizes with store to value via [isInitialized] or waiter parking;
     * writes value at most once under exclusive [RUNNING] state.
     */
    public fun initialize(f: () -> Result<T>): Result<Unit> {
        var fOpt: (() -> Result<T>)? = f
        var res: Result<Unit> = Result.success(Unit)
        initializeInner(state, waiters) {
            val initFn = checkNotNull(fOpt)
            fOpt = null
            initFn().fold(
                onSuccess = { newValue ->
                    check(value.value == null)
                    value.value = newValue
                    true
                },
                onFailure = { err ->
                    res = Result.failure(err)
                    false
                },
            )
        }
        return res
    }

    @kotlin.jvm.JvmName("awaitCompletion")
    public fun wait() {
        while (state.load(Ordering.Acquire) != COMPLETE) {
            val seq = waiters.load(Ordering.Acquire)
            if (state.load(Ordering.Acquire) != COMPLETE) {
                futexWait(waiters, seq, null)
            }
        }
    }

    /**
     * Gets the reference to the underlying value without checking if the cell
     * is initialized.
     */
    public fun getUnchecked(): T {
        check(isInitialized())
        return checkNotNull(value.asRefUnchecked())
    }

    /**
     * Gets the mutable reference to the underlying value, or `null` if empty.
     */
    public fun getMut(): T? = if (isInitialized()) value.asMutUnchecked() else null

    /**
     * Consumes this [OnceCell], returning the wrapped value or `null` if empty.
     */
    public fun intoInner(): T? {
        if (!isInitialized()) {
            return null
        }
        return value.intoInner()
    }

    public companion object {
        public fun <T : Any> new(): OnceCell<T> = OnceCell()

        public fun <T : Any> withValue(value: T): OnceCell<T> = OnceCell(value)
    }
}
