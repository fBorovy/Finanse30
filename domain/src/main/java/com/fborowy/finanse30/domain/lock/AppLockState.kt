package com.fborowy.finanse30.domain.lock

/** How long the user can be away from the app before it asks for the phone's lock again. */
const val RELOCK_AFTER_MILLIS = 60_000L

/**
 * Whether the app, when its lock is on, should ask for the phone's lock. It starts locked, stays
 * unlocked while the user is away for up to [relockAfterMillis], and locks after a longer absence.
 * Times come from a clock that only moves forward while the app runs, such as the time since the
 * phone started; a time that went backwards locks too.
 */
class AppLockState(private val relockAfterMillis: Long = RELOCK_AFTER_MILLIS) {

    var isLocked: Boolean = true
        private set

    private var leftAtMillis: Long? = null

    /** The user proved it's them. */
    fun unlock() {
        isLocked = false
        leftAtMillis = null
    }

    /** The app went to the background at [nowMillis]. */
    fun leave(nowMillis: Long) {
        if (!isLocked) leftAtMillis = nowMillis
    }

    /** The app came back to the foreground at [nowMillis]. */
    fun returnTo(nowMillis: Long) {
        val left = leftAtMillis ?: return
        leftAtMillis = null
        if (nowMillis - left !in 0..relockAfterMillis) isLocked = true
    }
}
