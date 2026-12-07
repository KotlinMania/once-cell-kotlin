@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package io.github.kotlinmania.oncecell.sync

import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.fmt.DebugTuple
import io.github.kotlinmania.rustlang.std.sync.once.OnceExclusiveState
import kotlin.concurrent.atomics.AtomicReference
import io.github.kotlinmania.rustlang.std.sync.lazylock.LazyLock as StdLazyLock

/**
 * Initializer callback for thread-safe [Lazy].
 */
public fun interface LazyInitializer<out T : Any> {
    public operator fun invoke(): T
}

/**
 * A value that is initialized on the first access.
 *
 * This type is thread-safe and can be used for shared lazy values.
 */
// generic by design: arbitrary type container
public class Lazy<T : Any> private constructor(
    init: LazyInitializer<T>,
) {
    private val initializerSlot: AtomicReference<LazyInitializer<T>?> = AtomicReference(init)
    private val inner: StdLazyLock<T, () -> T> =
        StdLazyLock.new {
            val fn =
                initializerSlot.exchange(null)
                    ?: throw IllegalStateException("Lazy instance has previously been poisoned")
            fn()
        }

    public val value: T
        get() = force(this)

    public operator fun invoke(): T = force(this)

    public fun get(): T? = get(this)

    public fun deref(): T = value

    public fun derefMut(): T = forceMut(this)

    internal fun fmtTo(out: StringBuilder) {
        val cellRendered =
            buildString {
                val current = StdLazyLock.get(inner)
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
        public fun <T : Any> new(init: LazyInitializer<T>): Lazy<T> = Lazy(init)

        @Deprecated("Binary compatibility bridge for 0.1.1 Function0 callers", level = DeprecationLevel.HIDDEN)
        public fun <T : Any> new(init: () -> T): Lazy<T> = Lazy(LazyInitializer { init() })

        public fun <T : Any> default(init: LazyInitializer<T>): Lazy<T> = new(init)

        public fun <T : Any> force(thisLazy: Lazy<T>): T = StdLazyLock.force(thisLazy.inner)

        public fun <T : Any> forceMut(thisLazy: Lazy<T>): T = force(thisLazy)

        public fun <T : Any> get(thisLazy: Lazy<T>): T? = StdLazyLock.get(thisLazy.inner)

        public fun <T : Any> getMut(thisLazy: Lazy<T>): T? = StdLazyLock.getMut(thisLazy.inner)

        public fun <T : Any> intoValue(thisLazy: Lazy<T>): LazyValueResult<T> =
            when (thisLazy.inner.once.state()) {
                OnceExclusiveState.Complete -> {
                    val v = StdLazyLock.getUnchecked(thisLazy.inner)
                    thisLazy.inner.drop()
                    thisLazy.inner.once.setState(OnceExclusiveState.Poisoned)
                    LazyValueResult.Value(v)
                }

                OnceExclusiveState.Incomplete -> {
                    val initializer =
                        thisLazy.initializerSlot.exchange(null)
                            ?: throw IllegalStateException("Lazy instance has previously been poisoned")
                    thisLazy.inner.once.setState(OnceExclusiveState.Poisoned)
                    LazyValueResult.Initializer(initializer)
                }

                OnceExclusiveState.Poisoned -> {
                    throw IllegalStateException("Lazy instance has previously been poisoned")
                }
            }
    }
}

/**
 * Strongly-typed thread-safe [Lazy] holding a [String] value, optimized for Swift Export.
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
 * Strongly-typed thread-safe [Lazy] holding an [Int] value, optimized for Swift Export.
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

internal fun dummy() {}

public sealed class LazyValueResult<out T : Any> {
    public data class Value<T : Any>(
        public val value: T,
    ) : LazyValueResult<T>()

    public data class Initializer<T : Any>(
        public val initializer: LazyInitializer<T>,
    ) : LazyValueResult<T>()
}
