package com.fborowy.finanse30.domain.model

/** What restoring a backup did. Only [RESTORED] changes the data. */
enum class RestoreResult {
    RESTORED,

    /** The file isn't a Finanse30 backup, or it's damaged. */
    NOT_A_BACKUP,

    /** The backup comes from a newer version of the app, whose data this one can't read. */
    FROM_NEWER_VERSION,
}
