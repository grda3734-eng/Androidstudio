package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.domain.dependency.RichVersionConstraint
import com.codebloom.androidstudio.domain.dependency.VersionRangeResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RichVersionConstraintTest {

    @Test
    fun strictlyWins() {
        val c = RichVersionConstraint.Constraint(strictly = "1.5")
        assertEquals("1.5",
            RichVersionConstraint.selectVersion(c, listOf("1.0", "2.0")))
    }

    @Test
    fun preferChosenIfAvailable() {
        val c = RichVersionConstraint.Constraint(prefer = "2.0")
        assertEquals("2.0",
            RichVersionConstraint.selectVersion(c, listOf("1.0", "2.0", "3.0")))
    }

    @Test
    fun rejectFilters() {
        val c = RichVersionConstraint.Constraint(reject = listOf("2.0"))
        assertEquals("1.0",
            RichVersionConstraint.selectVersion(c, listOf("1.0", "2.0")))
    }

    @Test
    fun rejectsAllReturnsNull() {
        val c = RichVersionConstraint.Constraint(reject = listOf("1.0", "2.0"))
        assertNull(RichVersionConstraint.selectVersion(c, listOf("1.0", "2.0")))
    }

    @Test
    fun highestWhenNoConstraint() {
        val c = RichVersionConstraint.Constraint()
        assertEquals("3.0",
            RichVersionConstraint.selectVersion(c, listOf("1.0", "2.0", "3.0")))
    }
}
