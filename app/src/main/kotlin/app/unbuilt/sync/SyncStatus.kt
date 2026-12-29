package app.unbuilt.sync

import app.unbuilt.ui.workspace.SyncBadge

sealed interface SyncStatus {
    /** No Supabase URL/key configured: the app is local-only. */
    data object NotConfigured : SyncStatus
    data object SignedOut : SyncStatus
    data class Idle(val lastSyncMs: Long?) : SyncStatus
    data object Running : SyncStatus
    data class Failed(val message: String) : SyncStatus
}

fun SyncStatus.badge(pending: Int): SyncBadge = when (this) {
    SyncStatus.NotConfigured -> SyncBadge.LOCAL_ONLY
    SyncStatus.SignedOut -> SyncBadge.SIGNED_OUT
    SyncStatus.Running -> SyncBadge.SYNCING
    is SyncStatus.Failed -> SyncBadge.ERROR
    is SyncStatus.Idle -> if (pending > 0) SyncBadge.PENDING else SyncBadge.SYNCED
}
