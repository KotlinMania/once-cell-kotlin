// port-lint: source imp_std.rs
package io.github.kotlinmania.oncecell.imp.std

import io.github.kotlinmania.rustlang.core.cell.Cell
import io.github.kotlinmania.rustlang.core.cell.UnsafeCell
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.num.wrappingSub
import io.github.kotlinmania.rustlang.core.ptr.MutPtr
import io.github.kotlinmania.rustlang.core.ptr.nonnull.NonNull
import io.github.kotlinmania.rustlang.core.sync.atomic.AtomicBool
import io.github.kotlinmania.rustlang.core.sync.atomic.Ordering
import io.github.kotlinmania.rustlang.core.sync.atomic.compareExchange
import io.github.kotlinmania.rustlang.core.sync.atomic.load
import io.github.kotlinmania.rustlang.core.sync.atomic.new
import io.github.kotlinmania.rustlang.core.sync.atomic.store
import io.github.kotlinmania.rustlang.core.sync.atomic.swap
import io.github.kotlinmania.rustlang.std.sys.sync.futex.Futex
import io.github.kotlinmania.rustlang.std.sys.sync.futex.futexWait
import io.github.kotlinmania.rustlang.std.sys.sync.futex.futexWakeAll
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

internal enum class Void

internal const val INCOMPLETE: UInt = 0x0u
internal const val RUNNING: UInt = 0x1u
internal const val COMPLETE: UInt = 0x2u
internal val INCOMPLETE_PTR: MutPtr = MutPtr(INCOMPLETE.toLong())
internal val COMPLETE_PTR: MutPtr = checkNotNull(NonNull.new(MutPtr(COMPLETE.toLong()))).asPtr()
internal const val STATE_MASK: UInt = 0x3u
private const val QUEUED: UInt = 0x4u

/**
 * Strict-provenance pointer address extraction helper.
 */
internal fun addr(ptr: Long): Long = ptr

/**
 * Strict-provenance pointer address replacement helper.
 */
internal fun withAddr(
    ptr: Long,
    addr: Long,
): Long {
    val selfAddr = addr(ptr)
    val offset = addr.wrappingSub(selfAddr)
    return ptr + offset
}

/**
 * Applies [f] to the address component of [ptr].
 */
internal fun mapAddr(
    ptr: Long,
    f: (Long) -> Long,
): Long = withAddr(ptr, f(addr(ptr)))

/**
 * Representation of a node in the waiter queue while initialization is in the [RUNNING] state.
 */
internal class Waiter(
    internal val thread: Cell<Long?> = Cell.new(null),
    internal val signaled: AtomicBool = AtomicBool.new(false),
    internal val next: Waiter? = null,
) {
    internal fun markSignaled() {
        signaled.store(true, Ordering.Release)
    }
}

/**
 * Drains and notifies the queue of waiters on drop.
 */
internal class Guard(
    internal val queue: Futex,
    internal var newQueue: UInt,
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
        val prevQueue = queue.swap(newQueue, Ordering.AcqRel)
        val state = addr(prevQueue.toLong()).toUInt() and STATE_MASK
        check(state == RUNNING)
        if ((prevQueue and QUEUED) != 0u) {
            futexWakeAll(queue)
        }
    }
}

internal fun wait(
    queue: Futex,
    currQueue: UInt,
) {
    val currState = addr(currQueue.toLong()).toUInt() and STATE_MASK
    var observed = currQueue
    val node = Waiter()
    while (true) {
        if ((addr(observed.toLong()).toUInt() and STATE_MASK) != currState) {
            node.markSignaled()
            return
        }
        val nextWord = mapAddr(observed.toLong()) { q -> q or QUEUED.toLong() }.toUInt()
        if (observed != nextWord) {
            when (val exchange = queue.compareExchange(observed, nextWord, Ordering.Release, Ordering.Relaxed)) {
                is RustResult.Ok -> {}
                is RustResult.Err -> {
                    observed = exchange.value
                    continue
                }
            }
        }
        futexWait(queue, nextWord, null)
        observed = queue.load(Ordering.Acquire)
    }
}

internal fun initializeOrWait(
    queue: Futex,
    init: (() -> Boolean)?,
) {
    var currQueue = queue.load(Ordering.Acquire)
    while (true) {
        val currState = addr(currQueue.toLong()).toUInt() and STATE_MASK
        if (currState == COMPLETE) {
            return
        }
        if (currState == INCOMPLETE && init != null) {
            val nextQueue =
                mapAddr(currQueue.toLong()) { q ->
                    (q and STATE_MASK.toLong().inv()) or RUNNING.toLong()
                }.toUInt()
            when (val exchange = queue.compareExchange(currQueue, nextQueue, Ordering.Acquire, Ordering.Acquire)) {
                is RustResult.Ok -> {}
                is RustResult.Err -> {
                    currQueue = exchange.value
                    continue
                }
            }
            Guard(queue = queue, newQueue = INCOMPLETE).use { guard ->
                if (init()) {
                    guard.newQueue = COMPLETE
                }
            }
            return
        }
        if ((currState == INCOMPLETE && init == null) || currState == RUNNING) {
            wait(queue, currQueue)
            currQueue = queue.load(Ordering.Acquire)
        } else {
            check(false)
        }
    }
}

internal class OnceCell<T : Any> private constructor(
    initial: T?,
) {
    private val queue: Futex = Futex.new(if (initial == null) INCOMPLETE else COMPLETE)
    private val value: UnsafeCell<T?> = UnsafeCell.new(initial)

    public constructor() : this(null)

    /**
     * Synchronizes with store to value via Release / Acquire.
     */
    public fun isInitialized(): Boolean = queue.load(Ordering.Acquire) == COMPLETE

    /**
     * Synchronizes with store to value via atomic state transitions; writes
     * value at most once because [COMPLETE] never transitions back to [INCOMPLETE].
     */
    public fun initialize(f: () -> Result<T>): Result<Unit> {
        var fOpt: (() -> Result<T>)? = f
        var res: Result<Unit> = Result.success(Unit)
        initializeOrWait(queue) {
            val initFn = checkNotNull(fOpt)
            fOpt = null
            initFn().fold(
                onSuccess = { newValue ->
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

    public fun init(f: () -> T) {
        initialize { Result.success(f()) }
    }

    public fun get(): T? = if (isInitialized()) getUnchecked() else null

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

    @kotlin.jvm.JvmName("awaitCompletion")
    public fun wait() {
        initializeOrWait(queue, null)
    }

    public fun fmt(): String = toString()

    override fun toString(): String =
        buildString {
            DebugStruct(this, "OnceCell")
                .field("queue", queue.load(Ordering.Relaxed))
                .field("value", get())
                .finish()
        }

    public companion object {
        public fun <T : Any> new(): OnceCell<T> = OnceCell()

        public fun <T : Any> withValue(value: T): OnceCell<T> = OnceCell(value)
    }
}
