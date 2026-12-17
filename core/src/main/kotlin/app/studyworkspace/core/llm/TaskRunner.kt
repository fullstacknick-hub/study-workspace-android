package app.studyworkspace.core.llm

import kotlinx.serialization.SerializationException

/** The outcome of one model task, after the app's own checks. */
sealed interface TaskResult<out O> {
    data class Ok<O>(val output: O, val attempts: Int) : TaskResult<O>

    /** Two attempts failed the check. The UI says it could not produce a reliable result and offers [raw]. */
    data class Unreliable(val raw: String, val problems: List<String>) : TaskResult<Nothing>
}

/**
 * Runs a task with the spec's rules: a fixed output structure checked by the app, one
 * retry that includes the error, then an honest failure instead of a guess.
 */
class TaskRunner(private val model: ChatModel) {

    suspend fun <O> run(task: ModelTask<O>): TaskResult<O> {
        var user = task.user
        var lastRaw = ""
        var lastProblems = emptyList<String>()
        for (attempt in 1..2) {
            lastRaw = model.complete(task.system, user)
            val parsed = parse(task, lastRaw)
            lastProblems = parsed.second
            val output = parsed.first
            if (output != null && lastProblems.isEmpty()) return TaskResult.Ok(output, attempt)
            user = task.user +
                "\n\nYour previous reply could not be used: ${lastProblems.joinToString("; ")}. " +
                "Reply again with one JSON object in the required shape."
        }
        return TaskResult.Unreliable(lastRaw, lastProblems)
    }

    private fun <O> parse(task: ModelTask<O>, raw: String): Pair<O?, List<String>> {
        val jsonText = extractJsonObject(raw) ?: return null to listOf("reply contained no JSON object")
        val output = try {
            taskJson.decodeFromString(task.serializer, jsonText)
        } catch (e: SerializationException) {
            return null to listOf("JSON did not match the required shape: ${e.message?.take(120)}")
        } catch (e: IllegalArgumentException) {
            return null to listOf("JSON did not match the required shape: ${e.message?.take(120)}")
        }
        return output to task.validate(output)
    }

    companion object {
        /** Small models often wrap JSON in prose or code fences; take the outermost object. */
        fun extractJsonObject(raw: String): String? {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            return if (start >= 0 && end > start) raw.substring(start, end + 1) else null
        }
    }
}
