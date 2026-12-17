package app.studyworkspace.core.llm

import app.studyworkspace.core.model.GlossaryEntry
import app.studyworkspace.core.model.HelpLevel
import app.studyworkspace.core.model.Passage
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One narrow model job: a fixed prompt, a fixed JSON output, and a check the app runs on
 * that output. Each task sends at most [MAX_PASSAGES] retrieved passages.
 */
interface ModelTask<O> {
    val type: TaskType
    val system: String
    val user: String
    val serializer: KSerializer<O>

    /** Returns a list of problems; empty means the output is usable. */
    fun validate(output: O): List<String>

    companion object {
        const val MAX_PASSAGES = 6
    }
}

private fun passagesBlock(passages: List<Passage>): String =
    passages.take(ModelTask.MAX_PASSAGES).joinToString("\n\n") { "[${it.id}]\n${it.text}" }

private const val JSON_ONLY = "Reply with one JSON object only, no prose before or after it."

// ---------------------------------------------------------------- Translate

@Serializable
data class TranslateOutput(val translation: String)

class TranslateTask(
    private val passage: Passage,
    private val targetLanguage: String,
    private val glossary: List<GlossaryEntry>,
) : ModelTask<TranslateOutput> {
    override val type = TaskType.TRANSLATE
    private val locked = glossary.filter { it.locked && passage.text.contains(it.sourceTerm, ignoreCase = true) }

    override val system = buildString {
        append("You translate one paragraph of a university textbook into $targetLanguage. ")
        append("Translate faithfully; do not explain, summarise or add anything. ")
        if (locked.isNotEmpty()) {
            append("Use exactly these term translations: ")
            append(locked.joinToString("; ") { "${it.sourceTerm} = ${it.translation}" })
            append(". ")
        }
        append("""$JSON_ONLY Shape: {"translation": "..."}""")
    }
    override val user = passage.text
    override val serializer = TranslateOutput.serializer()

    override fun validate(output: TranslateOutput): List<String> = buildList {
        if (output.translation.isBlank()) add("translation is empty")
        // A locked glossary term always wins over the model's own choice.
        for (entry in locked) {
            if (!output.translation.contains(entry.translation)) {
                add("locked term '${entry.sourceTerm}' must be translated as '${entry.translation}'")
            }
        }
    }
}

/** Paragraphs with formulas or unknown terms are flagged "Lower confidence" in the reader. */
object ConfidenceFlags {
    private val formula = Regex("""[=∑∫√±≤≥]|\b[a-zA-Z]\s*[_^]\s*\w|\d+\s*[×*/]\s*\d+""")

    fun lowerConfidence(passage: Passage, glossary: List<GlossaryEntry>, keyTerms: List<String>): Boolean {
        if (formula.containsMatchIn(passage.text)) return true
        val known = glossary.map { it.sourceTerm.lowercase() }.toSet()
        return keyTerms.any { it.lowercase() !in known && passage.text.contains(it, ignoreCase = true) }
    }
}

// ---------------------------------------------------------------- Help ladder

@Serializable
data class HelpOutput(
    val text: String,
    /** Ids of the passages the help relies on; shown as numbered source chips. */
    val passageIds: List<String> = emptyList(),
)

class HelpTask(
    private val question: String,
    private val level: HelpLevel,
    private val passages: List<Passage>,
) : ModelTask<HelpOutput> {
    override val type = TaskType.HINT
    private val ids = passages.take(ModelTask.MAX_PASSAGES).map { it.id }.toSet()

    override val system = buildString {
        append("A student is stuck on a question about their own course material. ")
        append(
            when (level) {
                HelpLevel.HINT -> "Give ONE sentence that points them in a direction. Do not give the answer or any part of it."
                HelpLevel.POINTER -> "Do not answer. In one or two sentences, say which of the passages below address the question and why."
                HelpLevel.ONE_STEP -> "Give only the next single step of the reasoning, in at most two sentences. Do not give the conclusion."
                HelpLevel.FULL -> "Give a complete answer in at most five sentences, using only the passages below."
            }
        )
        append(" Use only the passages given. List the ids of the passages you relied on. ")
        append("""$JSON_ONLY Shape: {"text": "...", "passageIds": ["..."]}""")
    }
    override val user = "Question: $question\n\nPassages:\n${passagesBlock(passages)}"
    override val serializer = HelpOutput.serializer()

    override fun validate(output: HelpOutput): List<String> = buildList {
        if (output.text.isBlank()) add("text is empty")
        val sentences = sentenceCount(output.text)
        val max = when (level) {
            HelpLevel.HINT -> 1
            HelpLevel.POINTER, HelpLevel.ONE_STEP -> 2
            HelpLevel.FULL -> 5
        }
        if (sentences > max) add("${level.label} must be at most $max sentence(s), got $sentences")
        val unknown = output.passageIds.filter { it !in ids }
        if (unknown.isNotEmpty()) add("unknown passage ids: $unknown")
        if (level != HelpLevel.HINT && output.passageIds.isEmpty()) add("cite at least one passage id")
    }
}

internal fun sentenceCount(text: String): Int =
    text.trim().split(Regex("""(?<=[.!?。！？])\s*""")).count { it.any(Char::isLetterOrDigit) }

// ---------------------------------------------------------------- Teach-back

@Serializable
data class KeyPoint(val point: String, val passageId: String)

@Serializable
data class Contradiction(val statement: String, val passageId: String)

@Serializable
data class GradeOutput(
    val covered: List<KeyPoint>,
    val missing: List<KeyPoint>,
    val contradictions: List<Contradiction>,
    val followUpQuestions: List<String> = emptyList(),
)

class GradeTeachBackTask(
    private val question: String,
    private val explanation: String,
    private val passages: List<Passage>,
) : ModelTask<GradeOutput> {
    override val type = TaskType.GRADE_TEACH_BACK
    private val ids = passages.take(ModelTask.MAX_PASSAGES).map { it.id }.toSet()

    override val system = buildString {
        append("You check a student's explanation against their course passages. ")
        append("First list the key points the passages make that answer the question (two to four). ")
        append("Then sort each key point into covered or missing by the student's explanation. ")
        append("List any statement in the explanation that contradicts a passage. ")
        append("Judge only against the passages, not your own knowledge. Ask at most three follow-up questions. ")
        append(
            """$JSON_ONLY Shape: {"covered":[{"point":"...","passageId":"..."}],"missing":[...],""" +
                """"contradictions":[{"statement":"...","passageId":"..."}],"followUpQuestions":["..."]}""",
        )
    }
    override val user = "Question: $question\n\nPassages:\n${passagesBlock(passages)}\n\nStudent's explanation:\n$explanation"
    override val serializer = GradeOutput.serializer()

    override fun validate(output: GradeOutput): List<String> = buildList {
        val points = output.covered + output.missing
        if (points.isEmpty()) add("no key points listed")
        if (points.size > 4) add("at most four key points")
        if (output.followUpQuestions.size > 3) add("at most three follow-up questions")
        val cited = points.map { it.passageId } + output.contradictions.map { it.passageId }
        val unknown = cited.filter { it !in ids }
        if (unknown.isNotEmpty()) add("unknown passage ids: $unknown")
    }
}

/** The pass rule is decided by code, not by the model: all key points and no contradictions. */
fun GradeOutput.passes(): Boolean = missing.isEmpty() && contradictions.isEmpty() && covered.isNotEmpty()

internal val taskJson = Json { ignoreUnknownKeys = true; isLenient = true }
