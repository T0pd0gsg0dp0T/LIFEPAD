package com.lifepad.app.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * Hint / example text shown inside an empty input.
 *
 * Renders at ~30% of the typed-text colour so an empty box reads visibly
 * dimmer than a filled box. Drop-in replacement for [Text] inside an
 * OutlinedTextField `placeholder = { ... }` slot.
 */
@Composable
fun PlaceholderText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f)
    )
}
