package com.lifepad.app.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/**
 * One-shot snackbar shown when a wizard/editor restored an unsaved draft.
 *
 * Action label "Discard" wipes the draft and resets the editor to fresh state.
 * Dismiss (timeout or swipe) just acknowledges — the draft stays.
 *
 * Wizards already host a [SnackbarHostState] for errors; this reuses that host
 * with an "Indefinite" duration so the user has time to notice and decide.
 */
@Composable
fun DraftRestoredSnackbarEffect(
    wasDraftRestored: Boolean,
    snackbarHostState: SnackbarHostState,
    onDiscard: () -> Unit,
    onAcknowledge: () -> Unit,
    message: String = "Restored your unsaved draft"
) {
    LaunchedEffect(wasDraftRestored) {
        if (!wasDraftRestored) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = message,
            actionLabel = "Discard",
            withDismissAction = true,
            duration = SnackbarDuration.Long
        )
        when (result) {
            SnackbarResult.ActionPerformed -> onDiscard()
            SnackbarResult.Dismissed -> onAcknowledge()
        }
    }
}
