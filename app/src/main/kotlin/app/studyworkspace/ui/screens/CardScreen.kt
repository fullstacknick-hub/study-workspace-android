package app.studyworkspace.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.studyworkspace.core.help.HelpLadder
import app.studyworkspace.core.llm.GradeOutput
import app.studyworkspace.core.llm.passes
import app.studyworkspace.core.model.HelpLevel
import app.studyworkspace.core.model.MasteryState
import app.studyworkspace.data.AppViewModel
import app.studyworkspace.data.Answer
import app.studyworkspace.data.CardSession
import app.studyworkspace.data.UiState
import app.studyworkspace.ui.components.AiContainer
import app.studyworkspace.ui.components.MasteryIcon
import app.studyworkspace.ui.components.MasteryLabel
import app.studyworkspace.ui.components.SourceChip
import app.studyworkspace.ui.components.label
import app.studyworkspace.ui.theme.LocalReading
import java.text.DateFormat
import java.util.Date

/**
 * A question card: the question, the student's own source first, then the help ladder
 * one level at a time, then teach-back and its result. In a re-test, help is off.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardScreen(state: UiState, vm: AppViewModel, onBack: () -> Unit, onDone: () -> Unit, onSettings: () -> Unit) {
    val card = state.currentCard
    val s = state.session
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (s?.isRetest == true) "Re-test, help off" else "Question card") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
        )
    }) { padding ->
        if (card == null || s == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { Text("This card is no longer open.") }
            return@Scaffold
        }
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MasteryLabel(card.mastery)
                Text(card.text, style = MaterialTheme.typography.headlineSmall)
                s.transition?.takeIf { it.changed }?.let {
                    Text("${it.from.label()} → ${it.to.label()}: ${it.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // The student's own material comes before any model text.
            vm.passage(SourceIdFor(card.anchors.first().start, vm))?.let { p ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Your source", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SourceChip(1, "p.${p.anchor.page}", onClick = {})
                            Text(p.text, style = TextStyle(fontFamily = LocalReading.current.latinFont, fontSize = 15.sp, lineHeight = 1.5.em))
                        }
                    }
                }
            }

            if (s.result == null && !s.grading) {
                if (!s.isRetest) HelpSection(s, vm)
                TeachBackSection(card.text, s, vm)
            }
            if (s.grading) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.width(24.dp).height(24.dp)); Text("Checking against your source…")
            }
            s.result?.let { ResultSection(it, card.mastery, card.retestDueEpochMs, vm, onDone, onSettings) }
        }
    }
}

/** Passages are looked up by their anchor start; the slice has one source page. */
@Suppress("FunctionName")
private fun SourceIdFor(start: Int, vm: AppViewModel): String? =
    app.studyworkspace.data.SampleCourse.passages.firstOrNull { it.anchor.start == start }?.id

@Composable
private fun HelpSection(s: CardSession, vm: AppViewModel) {
    val ladder = HelpLadder.restore(s.ladderLog)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Help · level ${ladder.current.number} of 4", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HelpLevel.entries.forEach {
                    Box(
                        Modifier.width(24.dp).height(6.dp).background(
                            if (it.number <= ladder.current.number) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(3.dp),
                        ),
                    )
                }
            }
        }
        when (val a = s.help[ladder.current]) {
            null -> Text("Getting a ${ladder.current.label.lowercase()}…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            is Answer.Ready -> AiContainer(a.modelName, ladder.current.label) {
                Text(a.value.text, style = MaterialTheme.typography.bodyLarge)
                if (a.value.passageIds.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        a.value.passageIds.forEachIndexed { i, id -> SourceChip(i + 1, id.substringAfter(":").replace(":", " ¶"), onClick = {}) }
                    }
                }
            }
            is Answer.Unreliable -> Text("Could not produce a reliable answer. Raw reply: ${a.raw.take(300)}")
            is Answer.Failed -> Text(a.message, color = MaterialTheme.colorScheme.error)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Used: ${ladder.levelsUsed.joinToString { it.label }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            ladder.nextLevel?.let { next -> TextButton(onClick = vm::moreHelp) { Text("More help: ${next.label}") } }
        }
    }
}

@Composable
private fun TeachBackSection(question: String, s: CardSession, vm: AppViewModel) {
    HorizontalDivider()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Teach it back", style = MaterialTheme.typography.titleMedium)
        Text(
            "Explain in your own words. Your answer is checked against your source passages, not against what the model knows.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = s.explanation,
            onValueChange = vm::setExplanation,
            label = { Text("Your explanation") },
            minLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = vm::submitTeachBack, enabled = s.explanation.isNotBlank(), modifier = Modifier.align(Alignment.End)) {
            Text("Check my explanation")
        }
    }
}

@Composable
private fun ResultSection(
    result: Answer<GradeOutput>,
    mastery: MasteryState,
    dueMs: Long?,
    vm: AppViewModel,
    onDone: () -> Unit,
    onSettings: () -> Unit,
) {
    var disputing by rememberSaveable { mutableStateOf(false) }
    when (result) {
        is Answer.Ready -> {
            val g = result.value
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (g.passes()) "Passed: every key point covered" else "Not yet: ${g.missing.size + g.contradictions.size} point(s) to fix",
                    style = MaterialTheme.typography.headlineSmall,
                )
                g.covered.forEach { PointRow("Covered", it.point, ok = true) }
                g.missing.forEach { PointRow("Missing", it.point, ok = false) }
                g.contradictions.forEach { PointRow("Contradicts", it.statement, ok = false) }
                if (g.contradictions.isEmpty()) PointRow("None", "No statement contradicts your source.", ok = true)
                g.followUpQuestions.forEach { Text("Follow-up: $it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        MasteryIcon(mastery, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            "Now ${mastery.label()}." + (dueMs?.let { " Re-test with help off on ${DateFormat.getDateInstance().format(Date(it))}; the interval adapts to your review history." } ?: ""),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { disputing = true }) { Text("Dispute result") }
                    Button(onClick = onDone) { Text("Back to Study") }
                }
            }
        }
        is Answer.Unreliable -> Text("Could not produce a reliable result. The model's raw reply: ${result.raw.take(400)}")
        is Answer.Failed -> Column {
            Text(result.message, color = MaterialTheme.colorScheme.error)
            if (result.goToSettings) TextButton(onClick = onSettings) { Text("Open Settings") }
        }
    }
    if (disputing) {
        AlertDialog(
            onDismissRequest = { disputing = false },
            title = { Text("Dispute this result") },
            text = { Text("Set the card yourself. Your override is logged with the session.") },
            confirmButton = {
                TextButton(onClick = { vm.dispute(MasteryState.EXPLAINED, "I believe my explanation was complete."); disputing = false }) { Text("Mark explained") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dispute(MasteryState.PRACTICING, "I want more practice."); disputing = false }) { Text("Keep practicing") }
            },
        )
    }
}

@Composable
private fun PointRow(tag: String, text: String, ok: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Surface(
            color = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
            shape = RoundedCornerShape(8.dp),
        ) { Text(tag, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) }
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
