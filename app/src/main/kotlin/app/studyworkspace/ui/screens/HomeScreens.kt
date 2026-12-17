package app.studyworkspace.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.studyworkspace.core.model.Card
import app.studyworkspace.data.SampleCourse
import app.studyworkspace.data.UiState
import app.studyworkspace.ui.components.MasteryIcon
import app.studyworkspace.ui.components.label
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopLevelScaffold(
    title: String,
    onSettings: (() -> Unit)?,
    fab: @Composable () -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                actions = {
                    if (onSettings != null) {
                        IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, contentDescription = "Settings") }
                    }
                },
            )
        },
        floatingActionButton = fab,
    ) { padding -> content(Modifier.padding(padding)) }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun CardRow(card: Card, supporting: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(card.text) },
        supportingContent = { Text(supporting) },
        leadingContent = { MasteryIcon(card.mastery) },
        modifier = Modifier.clickable(onClick = onClick),
    )
    HorizontalDivider(Modifier.padding(start = 16.dp))
}

/** The start screen: re-tests due, cards still confused, then where reading stopped. */
@Composable
fun StudyScreen(state: UiState, onContinueReading: () -> Unit, onOpenCard: (String) -> Unit, onSettings: () -> Unit) {
    val q = state.queue
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM)
    TopLevelScaffold(
        title = "Study",
        onSettings = onSettings,
        fab = {
            ExtendedFloatingActionButton(onClick = {
                val next = q.retestsDue.firstOrNull() ?: q.stillConfused.firstOrNull() ?: q.practicing.firstOrNull()
                if (next != null) onOpenCard(next.id) else onContinueReading()
            }) { Text(if (q.retestsDue.isNotEmpty() || q.stillConfused.isNotEmpty() || q.practicing.isNotEmpty()) "Start next review" else "Continue reading") }
        },
    ) { mod ->
        LazyColumn(mod.fillMaxSize()) {
            if (q.retestsDue.isNotEmpty()) {
                item { SectionHeader("Re-tests due · ${q.retestsDue.size}") }
                items(q.retestsDue, key = { it.id }) { CardRow(it, "${it.mastery.label()} · help off") { onOpenCard(it.id) } }
            }
            if (q.stillConfused.isNotEmpty()) {
                item { SectionHeader("Still confusing · ${q.stillConfused.size}") }
                items(q.stillConfused, key = { it.id }) { CardRow(it, "Confused · p.${it.anchors.first().page}") { onOpenCard(it.id) } }
            }
            if (q.practicing.isNotEmpty()) {
                item { SectionHeader("Practicing · ${q.practicing.size}") }
                items(q.practicing, key = { it.id }) { CardRow(it, "Practicing · p.${it.anchors.first().page}") { onOpenCard(it.id) } }
            }
            item { SectionHeader("Continue reading") }
            item {
                OutlinedCard(
                    onClick = onContinueReading,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${SampleCourse.course.name} · ${SampleCourse.chapter.title}", style = MaterialTheme.typography.titleMedium)
                        Text("Page ${SampleCourse.PAGE} · English original, 中文 on demand", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LinearProgressIndicator(progress = { 12f / 31f }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            if (q.comingUp.isNotEmpty()) {
                item { SectionHeader("Coming up") }
                items(q.comingUp, key = { "up-" + it.id }) {
                    CardRow(it, "${it.mastery.label()} · re-test ${date.format(Date(it.retestDueEpochMs!!))}, help off") { onOpenCard(it.id) }
                }
            }
            if (state.demo) {
                item {
                    Text(
                        "Demo mode: no model is connected, so answers are canned. Add your provider in Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            item { Box(Modifier.padding(48.dp)) }
        }
    }
}

@Composable
fun LibraryScreen(state: UiState, onOpenChapter: () -> Unit, onSettings: () -> Unit) {
    TopLevelScaffold(
        title = "Library",
        onSettings = onSettings,
        fab = {
            ExtendedFloatingActionButton(
                onClick = {},
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("Capture") },
            )
        },
    ) { mod ->
        LazyColumn(mod.fillMaxSize()) {
            item { SectionHeader("${SampleCourse.course.name} · ${1 + SampleCourse.otherSources.size} sources") }
            item {
                val confused = state.saved.cards.count { it.mastery.name == "CONFUSED" }
                ListItem(
                    headlineContent = { Text(SampleCourse.chapter.title) },
                    supportingContent = { Text("Textbook · English · 31 pages" + if (confused > 0) " · $confused confused" else "") },
                    modifier = Modifier.clickable(onClick = onOpenChapter),
                )
                HorizontalDivider(Modifier.padding(start = 16.dp))
            }
            items(SampleCourse.otherSources) { (title, meta) ->
                ListItem(headlineContent = { Text(title) }, supportingContent = { Text(meta) })
                HorizontalDivider(Modifier.padding(start = 16.dp))
            }
            item {
                Text(
                    "Import from files, the share sheet and the camera arrives in the next stage. The sample chapter opens now.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

/** Empty screens show one sentence and, where there is one, one button for the first action. */
@Composable
fun ProjectsScreen() {
    TopLevelScaffold(title = "Projects", onSettings = null) { mod ->
        Box(mod.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "Group projects come after the study loop is proven.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
