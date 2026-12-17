package app.studyworkspace.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.studyworkspace.core.llm.ConfidenceFlags
import app.studyworkspace.core.model.Passage
import app.studyworkspace.data.AppViewModel
import app.studyworkspace.data.Answer
import app.studyworkspace.data.SampleCourse
import app.studyworkspace.data.UiState
import app.studyworkspace.ui.components.AiContainer
import app.studyworkspace.ui.components.CautionLabel
import app.studyworkspace.ui.theme.LocalReading

private enum class Sheet { None, Translate, Confused }

/**
 * The reader. Phones: one column, selection actions above the text, results in a bottom
 * sheet. Tablets (840dp and wider): original and translation side by side at about
 * two-thirds of the window, with results in a supporting pane. AI output never covers the text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(state: UiState, vm: AppViewModel, onBack: () -> Unit, onCardCreated: () -> Unit) {
    var sheet by rememberSaveable { mutableStateOf(Sheet.None) }
    val selected = state.selectedPassageId
    val reading = LocalReading.current

    Scaffold(topBar = {
        TopAppBar(
            title = {
                Column {
                    Text(SampleCourse.chapter.title)
                    Text("${SampleCourse.course.name} · p.${SampleCourse.PAGE}", style = MaterialTheme.typography.bodySmall)
                }
            },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
        )
    }) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            val wide = maxWidth >= 840.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.weight(2f).fillMaxHeight().background(reading.preset.background)
                            .verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                            Heading(SampleCourse.HEADING, Modifier.weight(1f))
                            Heading(SampleCourse.HEADING_ZH, Modifier.weight(1f))
                        }
                        SampleCourse.passages.forEach { p ->
                            // Aligned paragraphs start on the same line; the shorter is followed by space.
                            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                                ParagraphText(p.text, p.id == selected, Modifier.weight(1f)) { vm.select(p.id); vm.translate(p.id) }
                                val t = state.translations[p.id]
                                ParagraphText(
                                    (t as? Answer.Ready)?.value?.translation ?: "",
                                    p.id == selected, Modifier.weight(1f), cjk = true,
                                ) { vm.select(p.id); vm.translate(p.id) }
                            }
                        }
                        LaunchTranslations(vm)
                    }
                    VerticalDivider()
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val p = vm.passage(selected)
                        if (p == null) {
                            Text("Select a paragraph to see actions, glossary terms and related material.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            SelectionActions(onTranslate = { vm.translate(p.id) }, onConfused = { sheet = Sheet.Confused })
                            PassageNotes(p, state)
                        }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().background(reading.preset.background).verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Heading(SampleCourse.HEADING)
                    SampleCourse.passages.forEach { p ->
                        if (p.id == selected) {
                            SelectionActions(onTranslate = { vm.translate(p.id); sheet = Sheet.Translate }, onConfused = { sheet = Sheet.Confused })
                        }
                        ParagraphText(p.text, p.id == selected) { vm.select(if (selected == p.id) null else p.id) }
                    }
                    if (selected == null) {
                        Text("Tap a paragraph to select it.", style = MaterialTheme.typography.bodySmall, color = reading.preset.text.copy(alpha = 0.7f))
                    }
                }
            }
        }
    }

    val p = vm.passage(selected)
    if (sheet != Sheet.None && p != null) {
        ModalBottomSheet(onDismissRequest = { sheet = Sheet.None }) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (sheet) {
                    Sheet.Translate -> {
                        PassageNotes(p, state)
                        TextButton(onClick = { sheet = Sheet.None }) { Text("Done") }
                    }
                    Sheet.Confused -> ConfusedForm(
                        onCancel = { sheet = Sheet.None },
                        onCreate = { question, note ->
                            sheet = Sheet.None
                            vm.markConfusing(p.id, question, note)
                            onCardCreated()
                        },
                    )
                    Sheet.None -> Unit
                }
            }
        }
    }
}

@Composable
private fun LaunchTranslations(vm: AppViewModel) {
    // On a tablet the translation column is filled for the page on screen, not the whole file.
    LaunchedEffect(Unit) { SampleCourse.passages.forEach { vm.translate(it.id) } }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    val r = LocalReading.current
    Text(text, modifier, style = TextStyle(fontFamily = r.latinFont, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = r.preset.text))
}

@Composable
private fun ParagraphText(text: String, selected: Boolean, modifier: Modifier = Modifier, cjk: Boolean = false, onClick: () -> Unit) {
    val r = LocalReading.current
    Text(
        text,
        modifier = modifier
            .clickable(onClick = onClick)
            .background(if (selected) r.preset.selection else r.preset.background, RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp)
            // Latin text is held to about 55-75 characters per line.
            .widthIn(max = 680.dp),
        style = TextStyle(
            fontFamily = if (cjk) r.cjkFont else r.latinFont,
            fontSize = r.sizeSp.sp,
            lineHeight = (if (cjk) r.cjkLineHeight else r.latinLineHeight).em,
            color = r.preset.text,
        ),
    )
}

@Composable
private fun SelectionActions(onTranslate: () -> Unit, onConfused: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 3.dp, shadowElevation = 2.dp) {
        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onTranslate) { Text("Translate") }
            FilledTonalButton(onClick = onConfused) { Text("I don't get this") }
        }
    }
}

@Composable
private fun PassageNotes(p: Passage, state: UiState) {
    when (val t = state.translations[p.id]) {
        null -> Text("Translating…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        is Answer.Ready -> AiContainer(t.modelName, "Translation") {
            Text(t.value.translation, style = MaterialTheme.typography.bodyLarge)
        }
        is Answer.Unreliable -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Could not produce a reliable translation. The model's raw reply:")
            Text(t.raw, style = MaterialTheme.typography.bodySmall)
        }
        is Answer.Failed -> Text(t.message, color = MaterialTheme.colorScheme.error)
    }
    val glossary = state.saved.glossary.filter { p.text.contains(it.sourceTerm, ignoreCase = true) }
    if (glossary.isNotEmpty()) {
        Text("Glossary in this paragraph", style = MaterialTheme.typography.titleSmall)
        glossary.forEach { Text("${it.sourceTerm} → ${it.translation}" + if (it.locked) " · locked" else "") }
    }
    if (ConfidenceFlags.lowerConfidence(p, state.saved.glossary, emptyList())) CautionLabel("Lower confidence")
    HorizontalDivider()
}

@Composable
private fun ConfusedForm(onCancel: () -> Unit, onCreate: (String, String?) -> Unit) {
    var question by rememberSaveable { mutableStateOf("") }
    Text("Mark as confusing", style = MaterialTheme.typography.headlineSmall)
    Text(
        "This creates a question card in the Confused state, linked to this paragraph.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = question,
        onValueChange = { question = it },
        label = { Text("What is unclear? (optional)") },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)) {
        OutlinedButton(onClick = onCancel) { Text("Cancel") }
        Button(onClick = { onCreate(question, null) }) { Text("Create card and get help") }
    }
}
