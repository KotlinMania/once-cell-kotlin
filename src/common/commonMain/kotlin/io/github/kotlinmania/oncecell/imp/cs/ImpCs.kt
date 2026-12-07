// port-lint: source imp_cs.rs
package io.github.kotlinmania.oncecell.imp.cs

import io.github.kotlinmania.rustlang.core.sync.atomic.AtomicBool
import io.github.kotlinmania.rustlang.core.sync.atomic.Ordering
import io.github.kotlinmania.rustlang.core.sync.atomic.load
import io.github.kotlinmania.rustlang.core.sync.atomic.new
import io.github.kotlinmania.rustlang.core.sync.atomic.store
import io.github.kotlinmania.rustlang.std.sync.nonpoison.mutex.Mutex
import io.github.kotlinmania.oncecell.unsync.OnceCell as UnsyncOnceCell
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

internal class OnceCell<T : Any> private constructor(
    initial: T?,
) {
    private val initialized: AtomicBool = AtomicBool.new(initial != null)
    private val value: Mutex<UnsyncOnceCell<T>> =
        Mutex.new(
            if (initial == null) {
                UnsyncOnceCell.new()
            } else {
                UnsyncOnceCell.withValue(initial)
            },
        )

    public constructor() : this(null)

    public fun isInitialized(): Boolean = initialized.load(Ordering.Acquire)

    public fun initialize(f: () -> Result<T>): Result<Unit> {
        val outcome: RustResult<Unit, Throwable> =
            value.lock().use { guard ->
                guard.value.getOrTryInit { f() }.fold(
                    onSuccess = {
                        initialized.store(true, Ordering.Release)
                        RustResult.Ok(Unit)
                    },
                    onFailure = { RustResult.Err(it) },
                )
            }
        return when (outcome) {
            is RustResult.Ok -> Result.success(Unit)
            is RustResult.Err -> Result.failure(outcome.value)
        }
    }

    /**
     * Gets the reference to the underlying value without checking if the cell
     * is initialized.
     */
    public fun getUnchecked(): T {
        check(isInitialized())
        return value.lock().use { guard ->
            checkNotNull(guard.value.get())
        }
    }

    public fun getMut(): T? = value.getMut().get().getMut()

    public fun intoInner(): T? = value.intoInner().intoInner()

    public companion object {
        public fun <T : Any> new(): OnceCell<T> = OnceCell()

        public fun <T : Any> withValue(value: T): OnceCell<T> = OnceCell(value)
    }
}
