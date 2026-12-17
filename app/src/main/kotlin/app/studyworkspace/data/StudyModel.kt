package app.studyworkspace.data

import app.studyworkspace.core.llm.GradeOutput
import app.studyworkspace.core.llm.GradeTeachBackTask
import app.studyworkspace.core.llm.HelpOutput
import app.studyworkspace.core.llm.HelpTask
import app.studyworkspace.core.llm.KeyPoint
import app.studyworkspace.core.llm.ModelCapabilities
import app.studyworkspace.core.llm.ModelChoice
import app.studyworkspace.core.llm.ModelError
import app.studyworkspace.core.llm.OpenAiCompatibleClient
import app.studyworkspace.core.llm.ProviderConfig
import app.studyworkspace.core.llm.TaskResult
import app.studyworkspace.core.llm.TaskRunner
import app.studyworkspace.core.llm.TranslateOutput
import app.studyworkspace.core.llm.TranslateTask
import app.studyworkspace.core.model.GlossaryEntry
import app.studyworkspace.core.model.HelpLevel
import app.studyworkspace.core.model.Passage
import kotlinx.coroutines.delay

/** A model answer as the UI needs it: the output, or an honest reason there is none. */
sealed interface Answer<out T> {
    data class Ready<T>(val value: T, val modelName: String) : Answer<T>
    data class Unreliable(val raw: String) : Answer<Nothing>
    data class Failed(val message: String, val goToSettings: Boolean = false) : Answer<Nothing>
}

/** The three narrow model jobs the thin slice uses. */
interface StudyModel {
    val label: String
    suspend fun translate(passage: Passage, glossary: List<GlossaryEntry>): Answer<TranslateOutput>
    suspend fun help(question: String, level: HelpLevel, passages: List<Passage>): Answer<HelpOutput>
    suspend fun grade(question: String, explanation: String, passages: List<Passage>): Answer<GradeOutput>
}

/** A real provider through the core's task runner: fixed output, one retry, honest failure. */
class LiveModel(provider: ProviderConfig, modelId: String, jsonMode: Boolean) : StudyModel {
    private val runner = TaskRunner(OpenAiCompatibleClient(ModelChoice(provider, modelId, ModelCapabilities(structuredOutput = jsonMode))))
    override val label = modelId

    private suspend fun <O> call(block: suspend () -> TaskResult<O>): Answer<O> = try {
        when (val r = block()) {
            is TaskResult.Ok -> Answer.Ready(r.output, label)
            is TaskResult.Unreliable -> Answer.Unreliable(r.raw)
        }
    } catch (e: ModelError.InvalidKey) {
        Answer.Failed(e.message ?: "Invalid key", goToSettings = true)
    } catch (e: ModelError) {
        Answer.Failed(e.message ?: "The request failed")
    }

    override suspend fun translate(passage: Passage, glossary: List<GlossaryEntry>) =
        call { runner.run(TranslateTask(passage, "Simplified Chinese", glossary)) }

    override suspend fun help(question: String, level: HelpLevel, passages: List<Passage>) =
        call { runner.run(HelpTask(question, level, passages)) }

    override suspend fun grade(question: String, explanation: String, passages: List<Passage>) =
        call { runner.run(GradeTeachBackTask(question, explanation, passages)) }
}

/**
 * Canned answers so the loop can be walked with no provider set up. Every screen labels
 * these as demo output; the grader is a keyword check, not a model.
 */
class DemoModel : StudyModel {
    override val label = "demo (no model connected)"

    override suspend fun translate(passage: Passage, glossary: List<GlossaryEntry>): Answer<TranslateOutput> {
        delay(400)
        val i = SampleCourse.passages.indexOfFirst { it.id == passage.id }
        return if (i >= 0) Answer.Ready(TranslateOutput(SampleCourse.demoTranslations[i]), label)
        else Answer.Failed("Demo mode only translates the sample chapter. Add a provider in Settings.", goToSettings = true)
    }

    override suspend fun help(question: String, level: HelpLevel, passages: List<Passage>): Answer<HelpOutput> {
        delay(400)
        val ids = passages.map { it.id }
        val text = when (level) {
            HelpLevel.HINT -> "Ask what a driver can change within a week, and what they can change within three years."
            HelpLevel.POINTER -> "Two of your passages answer this: the petrol example on p.12 and the paragraph on substitutes after it."
            HelpLevel.ONE_STEP -> "Over time, buyers find and adopt substitutes: a smaller car, a home closer to work, a bus pass."
            HelpLevel.FULL -> "Demand becomes more elastic with time because buyers need time to find substitutes and change habits or " +
                "equipment. In the short run they are locked in, so quantity barely responds to price. In the long run it responds strongly."
        }
        return Answer.Ready(HelpOutput(text, if (level == HelpLevel.HINT) emptyList() else ids.take(2)), label)
    }

    override suspend fun grade(question: String, explanation: String, passages: List<Passage>): Answer<GradeOutput> {
        delay(600)
        val t = explanation.lowercase()
        val pid = passages.firstOrNull()?.id ?: "ch4:p12:2"
        val p1 = KeyPoint("Over time buyers find substitutes.", pid)
        val p2 = KeyPoint("In the short run buyers are locked into habits and equipment.", pid)
        val k1 = listOf("substitut", "alternative", "public transport", "smaller car", "bus", "switch").any { it in t }
        val k2 = listOf("time", "long run", "longer", "adjust", "habit", "years", "short run", "stuck", "locked").any { it in t }
        return Answer.Ready(
            GradeOutput(
                covered = listOfNotNull(p1.takeIf { k1 }, p2.takeIf { k2 }),
                missing = listOfNotNull(p1.takeIf { !k1 }, p2.takeIf { !k2 }),
                contradictions = emptyList(),
            ),
            label,
        )
    }
}
