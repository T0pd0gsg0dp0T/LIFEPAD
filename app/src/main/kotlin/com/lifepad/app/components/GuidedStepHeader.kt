package com.lifepad.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.lifepad.app.ui.theme.DeepPurpleBright
import com.lifepad.app.ui.theme.MatrixGreenSoft

/**
 * Coaching/instruction block used at the top of every wizard step.
 *
 * Title: deep purple, display font, semi-bold.
 * Body:  matrix green, body font.
 * Container: subtle purple-tinted card so the block reads as a discrete unit
 * separate from the user's own input fields below it.
 */
@Composable
fun GuidedStepHeader(
    title: String,
    coaching: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = lerp(MaterialTheme.colorScheme.surfaceVariant, Color.Black, 0.45f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = DeepPurpleBright
            )
            Text(
                text = coaching,
                style = MaterialTheme.typography.bodyMedium,
                color = MatrixGreenSoft
            )
        }
    }
}
