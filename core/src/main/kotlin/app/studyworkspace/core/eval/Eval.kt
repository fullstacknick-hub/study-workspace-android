package app.studyworkspace.core.eval

import app.studyworkspace.core.llm.ChatModel
import app.studyworkspace.core.llm.GradeTeachBackTask
import app.studyworkspace.core.llm.HelpTask
import app.studyworkspace.core.llm.TaskResult
import app.studyworkspace.core.llm.TaskRunner
import app.studyworkspace.core.llm.TranslateTask
import app.studyworkspace.core.llm.passes
import app.studyworkspace.core.model.Anchor
import app.studyworkspace.core.model.GlossaryEntry
import app.studyworkspace.core.model.HelpLevel
import app.studyworkspace.core.model.Passage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * The evaluation set: fixed cases per task type, run against every candidate model.
 * A feature is switched on for a model only if that task's pass rate meets its threshold.
 * The thin slice starts with the three tasks it uses; the spec's target is 30 to 50 each.
 */

@Serializable
data class EvalPassage(val id: String, val text: String, val language: String = "en")

@Serializable
data class EvalGlossary(val sourceTerm: String, val translation: String)

@Serializable
data class TranslateCase(
    val id: String,
    val passage: EvalPassage,
    val targetLanguage: String,
    val glossary: List<EvalGlossary> = emptyList(),
    /** Words the translation must contain, such as locked terms. */
    val mustContain: List<String> = emptyList(),
)

@Serializable
data class HelpCase(
    val id: String,
    val question: String,
    val level: HelpLevel,
    val passages: List<EvalPassage>,
    /** Phrases that would give the answer away at this level. */
    val mustNotContain: List<String> = emptyList(),
)

@Serializable
data class GradeCase(
    val id: String,
    val question: String,
    val explanation: String,
    val passages: List<EvalPassage>,
    val expectPass: Boolean,
)

data class CaseResult(val id: String, val passed: Boolean, val detail: String)

data class TaskReport(val task: String, val results: List<CaseResult>, val threshold: Double) {
    val passRate: Double get() = if (results.isEmpty()) 0.0 else results.count { it.passed }.toDouble() / results.size
    val enabled: Boolean get() = results.isNotEmpty() && passRate >= threshold
}

private fun EvalPassage.toPassage(): Passage =
    Passage(id, "eval", Anchor("eval", 1, 0, text.length), text, language)

class EvalRunner(model: ChatModel, private val threshold: Double = 0.9) {
    private val runner = TaskRunner(model)
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun translate(cases: List<TranslateCase>): TaskReport = TaskReport("translate", cases.map { c ->
        val glossary = c.glossary.map { GlossaryEntry(it.sourceTerm, it.translation, locked = true) }
        when (val r = runner.run(TranslateTask(c.passage.toPassage(), c.targetLanguage, glossary))) {
            is TaskResult.Ok -> {
                val missing = c.mustContain.filter { it !in r.output.translation }
                CaseResult(c.id, missing.isEmpty(), if (missing.isEmpty()) "ok" else "missing $missing")
            }
            is TaskResult.Unreliable -> CaseResult(c.id, false, "unreliable: ${r.problems}")
        }
    }, threshold)

    suspend fun help(cases: List<HelpCase>): TaskReport = TaskReport("help", cases.map { c ->
        when (val r = runner.run(HelpTask(c.question, c.level, c.passages.map { it.toPassage() }))) {
            is TaskResult.Ok -> {
                val leaked = c.mustNotContain.filter { r.output.text.contains(it, ignoreCase = true) }
                CaseResult(c.id, leaked.isEmpty(), if (leaked.isEmpty()) "ok" else "gave away $leaked")
            }
            is TaskResult.Unreliable -> CaseResult(c.id, false, "unreliable: ${r.problems}")
        }
    }, threshold)

    suspend fun grade(cases: List<GradeCase>): TaskReport = TaskReport("grade", cases.map { c ->
        when (val r = runner.run(GradeTeachBackTask(c.question, c.explanation, c.passages.map { it.toPassage() }))) {
            is TaskResult.Ok -> {
                val got = r.output.passes()
                CaseResult(c.id, got == c.expectPass, "expected pass=${c.expectPass}, got pass=$got")
            }
            is TaskResult.Unreliable -> CaseResult(c.id, false, "unreliable: ${r.problems}")
        }
    }, threshold)

    fun translateCases(jsonl: String) = lines(jsonl).map { json.decodeFromString(TranslateCase.serializer(), it) }
    fun helpCases(jsonl: String) = lines(jsonl).map { json.decodeFromString(HelpCase.serializer(), it) }
    fun gradeCases(jsonl: String) = lines(jsonl).map { json.decodeFromString(GradeCase.serializer(), it) }

    private fun lines(jsonl: String) = jsonl.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }.toList()
}
