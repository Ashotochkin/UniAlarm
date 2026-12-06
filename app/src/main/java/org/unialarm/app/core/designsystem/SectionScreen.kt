package org.unialarm.app.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.unialarm.app.data.settings.AppearancePalette

internal val LocalAppearancePalette = staticCompositionLocalOf { AppearancePalette.CLASSIC }

@Composable
internal fun SectionScreen(title: String, description: String, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.semantics { heading() },
            )
            val colors = MaterialTheme.colorScheme
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = colors.primary, contentColor = colors.onPrimary),
            ) {
                Text(description, Modifier.padding(18.dp), style = MaterialTheme.typography.titleLarge)
            }
            action()
        }
    }
}

@Composable
internal fun ContentCard(
    emphasized: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (emphasized) colors.primaryContainer else colors.surfaceContainerLow,
            contentColor = if (emphasized) colors.onPrimaryContainer else colors.onSurface,
        ),
    ) {
        Box {
            if (emphasized && LocalAppearancePalette.current in listOf(AppearancePalette.WINTER, AppearancePalette.NEW_YEAR)) {
                SeasonalAccent(Modifier.matchParentSize())
            }
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
private fun SeasonalAccent(modifier: Modifier) {
    val palette = LocalAppearancePalette.current
    val accent = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.13f)
    Canvas(modifier) {
        val center = Offset(size.width - 34.dp.toPx(), 29.dp.toPx())
        val radius = 16.dp.toPx()
        val stroke = 1.5.dp.toPx()
        if (palette == AppearancePalette.WINTER) {
            val arms = listOf(Offset(radius, 0f), Offset(radius / 2f, radius * 0.86f), Offset(radius / 2f, -radius * 0.86f))
            arms.forEach { arm -> drawLine(accent, center - arm, center + arm, stroke) }
            drawCircle(accent, 3.dp.toPx(), center + Offset(-28.dp.toPx(), 14.dp.toPx()))
        } else {
            drawCircle(accent, radius, center)
            drawLine(accent, center - Offset(0f, radius), Offset(center.x, 0f), stroke)
            drawCircle(accent, 7.dp.toPx(), center + Offset(-28.dp.toPx(), -10.dp.toPx()))
        }
    }
}
