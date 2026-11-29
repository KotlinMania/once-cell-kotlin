// port-lint: source race.rs
@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package io.github.kotlinmania.oncecell.race

import io.github.kotlinmania.rustlang.core.fmt.DebugTuple
import io.github.kotlinmania.rustlang.core.marker.PhantomData
import io.github.kotlinmania.rustlang.core.num.nonzero.tryFromNonZeroULong
import io.github.kotlinmania.rustlang.core.ptr.MutPtr
import io.github.kotlinmania.rustlang.core.ptr.nonnull.NonNull
import io.github.kotlinmania.rustlang.core.sync.atomic.AtomicU64
import io.github.kotlinmania.rustlang.core.sync.atomic.Ordering
import io.github.kotlinmania.rustlang.core.sync.atomic.compareExchange
import io.github.kotlinmania.rustlang.core.sync.atomic.load
import io.github.kotlinmania.rustlang.core.sync.atomic.new
import kotlin.concurrent.atomics.AtomicReference
import io.github.kotlinmania.rustlang.core.clone.clone as rustClone
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * Initializer callback for race cells.
 */
public fun interface RaceInitializer<out T> {
    public operator fun invoke(): T
}

/**
 * Initializer callback returning a [Result] for race cells.
 */
internal fun interface RaceTryInitializer<out T> {
    public operator fun invoke(): Result<T>
}

/**
 * An empty type representing an uninhabited type.
 */
public enum class Void

/**
 * A thread-safe cell which can be written to only once.
 *
 * Stores non-zero unsigned integer values where 0 represents an uninitialized cell.
 */
public class OnceNonZeroUsize private constructor(
    initial: ULong?,
) {
    private val inner: AtomicU64 = AtomicU64.new(initial ?: 0uL)

    public constructor() : this(null)

    /**
     * Gets the underlying value.
     */
    public fun get(): ULong? {
        val v = inner.load(Ordering.Acquire)
        return if (v == 0uL) null else v
    }

    /**
     * Gets the underlying value without checking if the cell is initialized.
     */
    public fun getUnchecked(): ULong = inner.load(Ordering.Relaxed)

    /**
     * Sets the contents of this cell to [value].
     *
     * Returns [SetResult.Ok] if the cell was empty and [SetResult.Err] carrying
     * [Unit] if it was full.
     */
    public fun set(value: ULong): SetResult<Unit> {
        require(tryFromNonZeroULong(value).isOk()) { "OnceNonZeroUsize value must be non-zero" }
        return when (compareExchange(value)) {
            is RustResult.Ok -> SetResult.Ok
            is RustResult.Err -> SetResult.Err(Unit)
        }
    }

    /**
     * Gets the contents of the cell, initializing it with [f] if the cell was
     * empty.
     *
     * If several threads concurrently run [getOrInit], more than one [f] can
     * be called. However, all threads will return the same value, produced by
     * some [f].
     */
    public fun getOrInit(f: () -> ULong): ULong =
        getOrTryInit { Result.success(f()) }.getOrThrow()

    /**
     * Gets the contents of the cell, initializing it with [f] if
     * the cell was empty. If the cell was empty and [f] failed, an
     * error is returned.
     *
     * If several threads concurrently run [getOrInit], more than one [f] can
     * be called. However, all threads will return the same value, produced by
     * some [f].
     */
    internal fun getOrTryInit(f: RaceTryInitializer<ULong>): Result<ULong> {
        val existing = get()
        if (existing != null) {
            return Result.success(existing)
        }
        return init(f)
    }

    private fun init(f: RaceTryInitializer<ULong>): Result<ULong> {
        val produced = f()
        if (produced.isFailure) return produced
        val nz = produced.getOrThrow()
        require(tryFromNonZeroULong(nz).isOk()) { "OnceNonZeroUsize value must be non-zero" }
        var resultVal = nz
        val exchange = compareExchange(nz)
        if (exchange is RustResult.Err) {
            resultVal = exchange.value
        }
        return Result.success(resultVal)
    }

    private fun compareExchange(valParam: ULong): RustResult<ULong, ULong> =
        inner.compareExchange(0uL, valParam, Ordering.Release, Ordering.Acquire)

    public fun asConstPtr(): ULong? {
        val v = inner.load(Ordering.Acquire)
        val nonNull = NonNull.new(MutPtr(v.toLong())) ?: return null
        return nonNull.pointer.rawAddress.toULong()
    }

    internal fun fmtTo(out: StringBuilder) {
        val current = get()
        if (current == null) {
            out.append("OnceNonZeroUsize(Uninit)")
        } else {
            DebugTuple(out, "OnceNonZeroUsize").field(current).finish()
        }
    }

    public fun fmt(): String = toString()

    public fun drop() {}

    override fun equals(other: Any?): Boolean =
        other is OnceNonZeroUsize && get() == other.get()

    override fun hashCode(): Int = get()?.hashCode() ?: 0

    override fun toString(): String = buildString { fmtTo(this) }

    public companion object {
        /**
         * Creates a new empty cell.
         */
        public fun new(): OnceNonZeroUsize = OnceNonZeroUsize()

        public fun default(): OnceNonZeroUsize = new()

        /**
         * Creates a new initialized cell.
         */
        public fun withValue(value: ULong): OnceNonZeroUsize {
            require(tryFromNonZeroULong(value).isOk()) { "OnceNonZeroUsize value must be non-zero" }
            return OnceNonZeroUsize(value)
        }
    }
}

/**
 * A thread-safe cell which can be written to only once.
 */
public class OnceBool private constructor(
    private val inner: OnceNonZeroUsize,
) {
    public constructor() : this(OnceNonZeroUsize.new())

    /**
     * Gets the underlying value.
     */
    public fun get(): Boolean? = inner.get()?.let { fromUsize(it) }

    /**
     * Sets the contents of this cell to [value].
     *
     * Returns [SetResult.Ok] if the cell was empty and [SetResult.Err] carrying
     * [Unit] if it was full.
     */
    public fun set(value: Boolean): SetResult<Unit> =
        when (inner.set(toUsize(value))) {
            is SetResult.Ok -> SetResult.Ok
            is SetResult.Err -> SetResult.Err(Unit)
        }

    /**
     * Gets the contents of the cell, initializing it with [f] if the cell was
     * empty.
     *
     * If several threads concurrently run [getOrInit], more than one [f] can
     * be called. However, all threads will return the same value, produced by
     * some [f].
     */
    public fun getOrInit(f: () -> Boolean): Boolean =
        fromUsize(inner.getOrInit { toUsize(f()) })

    /**
     * Gets the contents of the cell, initializing it with [f] if
     * the cell was empty. If the cell was empty and [f] failed, an
     * error is returned.
     *
     * If several threads concurrently run [getOrInit], more than one [f] can
     * be called. However, all threads will return the same value, produced by
     * some [f].
     */
    internal fun getOrTryInit(f: RaceTryInitializer<Boolean>): Result<Boolean> =
        inner.getOrTryInit { f().map { toUsize(it) } }.map { fromUsize(it) }

    internal fun fmtTo(out: StringBuilder) {
        val current = get()
        if (current == null) {
            out.append("OnceBool(Uninit)")
        } else {
            DebugTuple(out, "OnceBool").field(current).finish()
        }
    }

    public fun fmt(): String = toString()

    public fun drop() {}

    override fun equals(other: Any?): Boolean =
        other is OnceBool && get() == other.get()

    override fun hashCode(): Int = get()?.hashCode() ?: 0

    override fun toString(): String = buildString { fmtTo(this) }

    public companion object {
        /**
         * Creates a new empty cell.
         */
        public fun new(): OnceBool = OnceBool()

        public fun default(): OnceBool = new()

        public fun fromUsize(value: ULong): Boolean = value == 1uL

        public fun toUsize(value: Boolean): ULong = if (value) 1uL else 2uL
    }
}

/**
 * A thread-safe cell which can be written to only once.
 */
public class OnceRef<T : Any> private constructor(
    initial: T?,
) {
    private val inner: AtomicReference<T?> = AtomicReference(initial)
    private val ghost: PhantomData<T?> = PhantomData()

    public constructor() : this(null)

    internal fun marker(): PhantomData<T?> = ghost

    /**
     * Gets a reference to the underlying value.
     */
    public fun get(): T? = inner.load()

    /**
     * Sets the contents of this cell to [value].
     *
     * Returns [SetResult.Ok] if the cell was empty and [SetResult.Err] carrying
     * [Unit] if it was full.
     */
    public fun set(value: T): SetResult<Unit> =
        if (compareExchange(value)) {
            SetResult.Ok
        } else {
            SetResult.Err(Unit)
        }

    /**
     * Gets the contents of the cell, initializing it with [f] if the cell was
     * empty.
     *
     * If several threads concurrently run [getOrInit], more than one [f] can
     * be called. However, all threads will return the same value, produced by
     * some [f].
     */
    public fun getOrInit(f: RaceInitializer<T>): T =
        getOrTryInit { Result.success(f()) }.getOrThrow()

    /**
     * Gets the contents of the cell, initializing it with [f] if
     * the cell was empty. If the cell was empty and [f] failed, an
     * error is returned.
     *
     * If several threads concurrently run [getOrInit], more than one [f] can
     * be called. However, all threads will return the same value, produced by
     * some [f].
     */
    internal fun getOrTryInit(f: RaceTryInitializer<T>): Result<T> {
        val existing = get()
        if (existing != null) {
            return Result.success(existing)
        }
        return init(f)
    }

    private fun init(f: RaceTryInitializer<T>): Result<T> {
        val produced = f()
        if (produced.isFailure) return produced
        val value = produced.getOrThrow()
        if (!compareExchange(value)) {
            return Result.success(checkNotNull(inner.load()))
        }
        return Result.success(value)
    }

    private fun compareExchange(value: T): Boolean =
        inner.compareAndSet(null, value)

    internal fun fmtTo(out: StringBuilder) {
        val current = get()
        if (current == null) {
            out.append("OnceRef(Uninit)")
        } else {
            DebugTuple(out, "OnceRef").field(current).finish()
        }
    }

    public fun fmt(): String = toString()

    public fun drop() {}

    override fun equals(other: Any?): Boolean =
        other is OnceRef<*> && get() == other.get()

    override fun hashCode(): Int = get()?.hashCode() ?: 0

    override fun toString(): String = buildString { fmtTo(this) }

    public companion object {
        /**
         * Creates a new empty cell.
         */
        public fun <T : Any> new(): OnceRef<T> = OnceRef()

        public fun <T : Any> default(): OnceRef<T> = new()

        internal fun dummy() {}
    }
}

/**
 * A thread-safe cell which can be written to only once.
 */
public class OnceBox<T : Any> private constructor(
    initial: T?,
) {
    private val inner: AtomicReference<T?> = AtomicReference(initial)
    private val ghost: PhantomData<T?> = PhantomData()

    public constructor() : this(null)

    internal fun marker(): PhantomData<T?> = ghost

    /**
     * Gets a reference to the underlying value.
     */
    public fun get(): T? = inner.load()

    /**
     * Sets the contents of this cell to [value].
     *
     * Returns [SetResult.Ok] if the cell was empty and [SetResult.Err] carrying
     * [value] if it was full.
     */
    public fun set(value: T): SetResult<T> =
        if (inner.compareAndSet(null, value)) {
            SetResult.Ok
        } else {
            SetResult.Err(value)
        }

    /**
     * Gets the contents of the cell, initializing it with [f] if the cell was
     * empty.
     *
     * If several threads concurrently run [getOrInit], more than one [f] can
     * be called. However, all threads will return the same value, produced by
     * some [f].
     */
    public fun getOrInit(f: RaceInitializer<T>): T =
        getOrTryInit { Result.success(f()) }.getOrThrow()

    /**
     * Gets the contents of the cell, initializing it with [f] if
     * the cell was empty. If the cell was empty and [f] failed, an
     * error is returned.
     *
     * If several threads concurrently run [getOrInit], more than one [f] can
     * be called. However, all threads will return the same value, produced by
     * some [f].
     */
    internal fun getOrTryInit(f: RaceTryInitializer<T>): Result<T> {
        val existing = get()
        if (existing != null) {
            return Result.success(existing)
        }
        return init(f)
    }

    private fun init(f: RaceTryInitializer<T>): Result<T> {
        val produced = f()
        if (produced.isFailure) return produced
        val value = produced.getOrThrow()
        if (!inner.compareAndSet(null, value)) {
            return Result.success(checkNotNull(inner.load()))
        }
        return Result.success(value)
    }

    public fun copy(): OnceBox<T> {
        val current = get()
        return if (current != null) withValue(current) else new()
    }

    public fun clone(): OnceBox<T> {
        val current = get()
        return if (current != null) withValue(current.rustClone()) else new()
    }

    internal fun fmtTo(out: StringBuilder) {
        val current = get()
        if (current == null) {
            out.append("OnceBox(Uninit)")
        } else {
            DebugTuple(out, "OnceBox").field(current).finish()
        }
    }

    public fun fmt(): String = toString()

    public fun drop() {}

    override fun equals(other: Any?): Boolean =
        other is OnceBox<*> && get() == other.get()

    override fun hashCode(): Int = get()?.hashCode() ?: 0

    override fun toString(): String = buildString { fmtTo(this) }

    public companion object {
        /**
         * Creates a new empty cell.
         */
        public fun <T : Any> new(): OnceBox<T> = OnceBox()

        public fun <T : Any> default(): OnceBox<T> = new()

        /**
         * Creates a new cell with the given value.
         */
        public fun <T : Any> withValue(value: T): OnceBox<T> = OnceBox(value)
    }
}

internal fun dummy() {}
public sealed class SetResult<out T : Any> {
    public abstract val isOk: Boolean
    public val isErr: Boolean get() = !isOk
    public open val error: T? get() = null

    public data object Ok : SetResult<Nothing>() {
        override val isOk: Boolean get() = true
    }

    public data class Err<T : Any>(
        public val value: T,
    ) : SetResult<T>() {
        override val isOk: Boolean get() = false
        override val error: T get() = value
    }
}
