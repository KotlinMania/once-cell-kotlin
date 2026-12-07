package io.github.kotlinmania.oncecell.unsync

import io.github.kotlinmania.rustlang.core.cell.Cell
import io.github.kotlinmania.rustlang.core.cell.lazy.State
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.fmt.DebugTuple
import io.github.kotlinmania.rustlang.core.cell.lazy.LazyCell as CoreLazyCell

/**
 * Initializer callback for [Lazy].
 */
public fun interface LazyInitializer<out T : Any> {
    public operator fun invoke(): T
}

/**
 * A value which is initialized on the first access.
 *
 * # Example
 * ```kotlin
 * val lazy: Lazy<Int> = Lazy.new {
 *     println("initializing")
 *     92
 * }
 * println("ready")
 * println(lazy.value)
 * println(lazy.value)
 * ```
 */
// generic by design: arbitrary type container
public class Lazy<T : Any> private constructor(
    init: LazyInitializer<T>,
) {
    private val initializerSlot: Cell<LazyInitializer<T>?> = Cell.new(init)
    private val inner: CoreLazyCell<T, () -> T> =
        CoreLazyCell.new {
            val fn =
                initializerSlot.take { null }
                    ?: throw IllegalStateException("Lazy instance has previously been poisoned")
            fn()
        }

    /** The value of this lazy, computed on first read. */
    public val value: T
        get() = force(this)

    public operator fun invoke(): T = force(this)

    /** Returns the result of this lazy value if it was initialized, otherwise `null`. */
    public fun get(): T? = get(this)

    public fun deref(): T = value

    public fun derefMut(): T = forceMut(this)

    internal fun fmtTo(out: StringBuilder) {
        val cellRendered =
            buildString {
                val current = CoreLazyCell.get(inner)
                if (current == null) {
                    append("OnceCell(Uninit)")
                } else {
                    DebugTuple(this, "OnceCell").field(current).finish()
                }
            }
        DebugStruct(out, "Lazy")
            .field("cell", cellRendered)
            .field("init", "..")
            .finish()
    }

    public fun fmt(): String = toString()

    override fun toString(): String = buildString { fmtTo(this) }

    public companion object {
        /** Creates a new lazy value with the given initializing function. */
        public fun <T : Any> new(init: LazyInitializer<T>): Lazy<T> = Lazy(init)

        @Deprecated("Binary compatibility bridge for Function0 callers", level = DeprecationLevel.HIDDEN)
        public fun <T : Any> new(init: () -> T): Lazy<T> = Lazy(LazyInitializer { init() })

        /** Creates a new lazy value using the given default initializing function. */
        public fun <T : Any> default(init: LazyInitializer<T>): Lazy<T> = new(init)

        /**
         * Forces the evaluation of this lazy value and returns a reference to
         * the result.
         */
        public fun <T : Any> force(thisLazy: Lazy<T>): T = CoreLazyCell.force(thisLazy.inner)

        /**
         * Forces the evaluation of this lazy value and returns a mutable
         * reference to the result.
         */
        public fun <T : Any> forceMut(thisLazy: Lazy<T>): T = CoreLazyCell.forceMut(thisLazy.inner)

        /** Gets the result of this lazy value if it was initialized, otherwise `null`. */
        public fun <T : Any> get(thisLazy: Lazy<T>): T? = CoreLazyCell.get(thisLazy.inner)

        /** Gets the mutable result of this lazy value if it was initialized, otherwise `null`. */
        public fun <T : Any> getMut(thisLazy: Lazy<T>): T? = CoreLazyCell.getMut(thisLazy.inner)

        /**
         * Consumes this [Lazy] returning the stored value.
         *
         * Returns [LazyValueResult.Value] if the [Lazy] is initialized and
         * [LazyValueResult.Initializer] otherwise.
         */
        public fun <T : Any> intoValue(thisLazy: Lazy<T>): LazyValueResult<T> =
            when (val currentState = thisLazy.inner.state.value) {
                is State.Init -> {
                    thisLazy.inner.state.value = State.Poisoned()
                    LazyValueResult.Value(currentState.value)
                }

                is State.Uninit -> {
                    val fn =
                        thisLazy.initializerSlot.take { null }
                            ?: throw IllegalStateException("Lazy instance has previously been poisoned")
                    thisLazy.inner.state.value = State.Poisoned()
                    LazyValueResult.Initializer(fn)
                }

                is State.Poisoned -> {
                    throw IllegalStateException("Lazy instance has previously been poisoned")
                }
            }
    }
}

/**
 * Strongly-typed [Lazy] holding a [String] value, optimized for Swift Export.
 */
public class StringLazy(
    init: () -> String,
) {
    private val delegate: Lazy<String> = Lazy.new { init() }

    public val value: String
        get() = delegate.value

    public fun force(): String = Lazy.force(delegate)

    public fun get(): String? = delegate.get()

    public fun deref(): String = delegate.deref()

    public fun derefMut(): String = delegate.derefMut()

    public fun fmt(): String = delegate.fmt()

    override fun toString(): String = delegate.toString()

    public companion object {
        public fun new(init: () -> String): StringLazy = StringLazy(init)

        public fun default(init: () -> String): StringLazy = new(init)

        public fun force(thisLazy: StringLazy): String = thisLazy.force()

        public fun get(thisLazy: StringLazy): String? = thisLazy.get()
    }
}

/**
 * Strongly-typed [Lazy] holding an [Int] value, optimized for Swift Export.
 */
public class IntLazy(
    init: () -> Int,
) {
    private val delegate: Lazy<Int> = Lazy.new { init() }

    public val value: Int
        get() = delegate.value

    public fun force(): Int = Lazy.force(delegate)

    public fun get(): Int? = delegate.get()

    public fun deref(): Int = delegate.deref()

    public fun derefMut(): Int = delegate.derefMut()

    public fun fmt(): String = delegate.fmt()

    override fun toString(): String = delegate.toString()

    public companion object {
        public fun new(init: () -> Int): IntLazy = IntLazy(init)

        public fun default(init: () -> Int): IntLazy = new(init)

        public fun force(thisLazy: IntLazy): Int = thisLazy.force()

        public fun get(thisLazy: IntLazy): Int? = thisLazy.get()
    }
}

public sealed class LazyValueResult<out T : Any> {
    public data class Value<T : Any>(
        public val value: T,
    ) : LazyValueResult<T>()

    public data class Initializer<T : Any>(
        public val initializer: LazyInitializer<T>,
    ) : LazyValueResult<T>()
}
