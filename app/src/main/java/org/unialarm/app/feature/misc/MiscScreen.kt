package org.unialarm.app.feature.misc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.unialarm.app.R
import org.unialarm.app.core.designsystem.ContentCard

private val periodTimes = listOf(
    1 to "08:30–10:05", 2 to "10:15–11:50", 3 to "12:00–13:35", null to "13:35–14:15",
    4 to "14:15–15:50", 5 to "16:00–17:35", 6 to "17:45–19:20", 7 to "19:30–21:05",
)

@Composable
internal fun MiscScreen() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val state = stringResource(if (expanded) R.string.schedule_expanded else R.string.schedule_collapsed)
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(stringResource(R.string.nav_misc), style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.semantics { heading() })
        }
        item {
            Card(
                onClick = { expanded = !expanded },
                modifier = Modifier.fillMaxWidth().semantics { stateDescription = state },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
            ) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.bell_schedule), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    Text(if (expanded) "⌃" else "⌄", style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { hideFromAccessibility() })
                }
            }
        }
        if (expanded) item {
            ContentCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((period, hours) in periodTimes) {
                        val colors = MaterialTheme.colorScheme
                        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(if (period != null) stringResource(R.string.bell_period, period) else stringResource(R.string.bell_break),
                                Modifier.weight(1f), color = if (period == null) colors.onSurfaceVariant else colors.onSurface)
                            Text(hours, Modifier.weight(1f), textAlign = TextAlign.End,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                color = if (period == null) colors.onSurfaceVariant else colors.onSurface)
                        }
                    }
                }
            }
        }
    }
}
