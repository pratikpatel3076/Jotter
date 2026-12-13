package com.jotter.app

enum class PillAction { SIGN_IN, SYNC, NONE }

data class SyncPill(val text: String, val action: PillAction)

/** [queued] and [failed] count notes, not operations. Null hides the pill. */
fun syncPill(signedIn: Boolean, queued: Int, failed: Int, running: Boolean): SyncPill? = when {
    !signedIn -> SyncPill("Sign in to sync", PillAction.SIGN_IN)
    running -> SyncPill("Syncing", PillAction.NONE)
    failed > 0 -> SyncPill("$failed didn’t sync", PillAction.SYNC)
    queued > 0 -> SyncPill("$queued waiting to sync", PillAction.SYNC)
    else -> null
}
