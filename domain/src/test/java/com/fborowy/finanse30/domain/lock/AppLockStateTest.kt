package com.fborowy.finanse30.domain.lock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockStateTest {

    private val lock = AppLockState(relockAfterMillis = 60_000)

    @Test
    fun `a fresh start is locked until the user unlocks`() {
        assertTrue(lock.isLocked)
        lock.unlock()
        assertFalse(lock.isLocked)
    }

    @Test
    fun `coming back within the minute stays unlocked`() {
        lock.unlock()
        lock.leave(nowMillis = 1_000)
        lock.returnTo(nowMillis = 61_000)
        assertFalse(lock.isLocked)
    }

    @Test
    fun `coming back after more than a minute locks`() {
        lock.unlock()
        lock.leave(nowMillis = 1_000)
        lock.returnTo(nowMillis = 61_001)
        assertTrue(lock.isLocked)
    }

    @Test
    fun `each absence is timed on its own`() {
        lock.unlock()
        lock.leave(nowMillis = 0)
        lock.returnTo(nowMillis = 50_000)
        lock.leave(nowMillis = 100_000)
        lock.returnTo(nowMillis = 150_000)
        assertFalse(lock.isLocked)
    }

    @Test
    fun `a clock that went backwards locks`() {
        lock.unlock()
        lock.leave(nowMillis = 10_000)
        lock.returnTo(nowMillis = 5_000)
        assertTrue(lock.isLocked)
    }

    @Test
    fun `leaving while locked doesn't start an absence that unlocks`() {
        lock.leave(nowMillis = 0)
        lock.returnTo(nowMillis = 1_000)
        assertTrue(lock.isLocked)
    }

    @Test
    fun `coming back without having left changes nothing`() {
        lock.unlock()
        lock.returnTo(nowMillis = 999_999)
        assertFalse(lock.isLocked)
    }
}
