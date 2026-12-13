package com.jotter.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncStateTest {
    @Test
    fun signedOutAsksToSignIn() =
        assertEquals(SyncPill("Sign in to sync", PillAction.SIGN_IN), syncPill(false, 3, 1, false))

    @Test
    fun nothingQueuedShowsNothing() = assertNull(syncPill(true, 0, 0, false))

    @Test
    fun queuedNotesAreCounted() =
        assertEquals(SyncPill("1 waiting to sync", PillAction.SYNC), syncPill(true, 1, 0, false))

    @Test
    fun runningCannotBeTapped() =
        assertEquals(SyncPill("Syncing", PillAction.NONE), syncPill(true, 2, 0, true))

    @Test
    fun failuresOutrankTheQueue() =
        assertEquals(SyncPill("2 didn’t sync", PillAction.SYNC), syncPill(true, 4, 2, false))
}
