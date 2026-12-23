package io.tether

import org.junit.Assert.*
import org.junit.Test

class PolicyTest {
    @Test
    fun elapsedLock() {
        assertFalse(mustLock(31000, 1001, false))
        assertTrue(mustLock(31000, 1000, false))
        assertTrue(mustLock(1000, null, true))
    }

    @Test
    fun images() {
        assertTrue(validImage(1280, 720, "image/jpeg"))
        for (dim in listOf(0, -1, Int.MAX_VALUE, 1281)) assertFalse(
            validImage(dim, 10, "image/jpeg")
        )
        assertFalse(validImage(1, 721, "image/jpeg"))
        assertFalse(validImage(1, 1, "image/png"))
    }
}
