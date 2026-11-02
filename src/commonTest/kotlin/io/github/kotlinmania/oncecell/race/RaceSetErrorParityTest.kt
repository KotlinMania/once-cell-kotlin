package io.github.kotlinmania.oncecell.race

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class RaceSetErrorParityTest {
    private fun assertUnitError(result: SetResult<Unit>) {
        val rejected = assertIs<SetResult.Err<*>>(result)
        assertEquals(Unit, rejected.value)
    }

    @Test
    fun nonzeroRejectionIsUnitAndPreservesTheFirstValue() {
        val cell = OnceNonZeroUsize.new()
        assertIs<SetResult.Ok>(cell.set(7uL))
        assertUnitError(cell.set(9uL))
        assertEquals(7uL, cell.get())
    }

    @Test
    fun booleanRejectionIsUnitAndPreservesFalse() {
        val cell = OnceBool.new()
        assertIs<SetResult.Ok>(cell.set(false))
        assertUnitError(cell.set(true))
        assertEquals(false, cell.get())
    }

    private data class Value(
        val text: String,
    )

    @Test
    fun referenceRejectionIsUnitAndPreservesIdentity() {
        val first = Value("equal")
        val second = Value("equal")
        val cell = OnceRef.new<Value>()
        assertIs<SetResult.Ok>(cell.set(first))
        assertUnitError(cell.set(second))
        assertSame(first, cell.get())
    }

    @Test
    fun boxRejectionReturnsTheCandidateInsteadOfUnit() {
        val first = Value("equal")
        val second = Value("equal")
        val cell = OnceBox.new<Value>()
        assertIs<SetResult.Ok>(cell.set(first))
        val rejected = assertIs<SetResult.Err<Value>>(cell.set(second))
        assertSame(second, rejected.value)
        assertSame(first, cell.get())
    }
}
