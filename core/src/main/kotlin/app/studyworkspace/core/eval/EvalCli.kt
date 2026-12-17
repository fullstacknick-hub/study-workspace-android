package app.studyworkspace.core.eval

import app.studyworkspace.core.llm.ModelCapabilities
import app.studyworkspace.core.llm.ModelChoice
import app.studyworkspace.core.llm.OpenAiCompatibleClient
import app.studyworkspace.core.llm.ProviderConfig
import kotlinx.coroutines.runBlocking
import kotlin.system.exitProcess

/**
 * Runs the evaluation set against one model:
 *
 *   EVAL_API_KEY=... ./gradlew :core:run --args="--base-url https://opencode.ai/inference/go --model <id>"
 *
 * Optional: --chat-path /v1/chat/completions  --json-mode  --threshold 0.9
 * The key is read from the environment only, so it never lands in shell history or files.
 */
fun main(args: Array<String>) = runBlocking {
    val opts = parseArgs(args.toList())
    val key = System.getenv("EVAL_API_KEY")
    val baseUrl = opts["--base-url"]
    val model = opts["--model"]
    if (key.isNullOrBlank() || baseUrl == null || model == null) {
        System.err.println("Set EVAL_API_KEY and pass --base-url and --model.")
        exitProcess(2)
    }
    val provider = ProviderConfig("eval", baseUrl, key, chatPath = opts["--chat-path"] ?: "/v1/chat/completions")
    val choice = ModelChoice(provider, model, ModelCapabilities(structuredOutput = "--json-mode" in opts))
    val runner = EvalRunner(OpenAiCompatibleClient(choice), opts["--threshold"]?.toDouble() ?: 0.9)

    fun resource(name: String) = EvalRunner::class.java.getResource("/eval/$name")!!.readText()
    val reports = listOf(
        runner.translate(runner.translateCases(resource("translate.jsonl"))),
        runner.help(runner.helpCases(resource("help.jsonl"))),
        runner.grade(runner.gradeCases(resource("grade.jsonl"))),
    )
    println("Model: $model")
    for (r in reports) {
        println("%-10s %3d%% of %d cases  %s".format(r.task, (r.passRate * 100).toInt(), r.results.size, if (r.enabled) "ENABLED" else "below threshold"))
        r.results.filterNot { it.passed }.forEach { println("    fail ${it.id}: ${it.detail}") }
    }
}

private fun parseArgs(args: List<String>): Map<String, String> {
    val out = mutableMapOf<String, String>()
    var i = 0
    while (i < args.size) {
        val a = args[i]
        if (a.startsWith("--")) {
            val v = args.getOrNull(i + 1)
            if (v != null && !v.startsWith("--")) { out[a] = v; i += 2 } else { out[a] = "true"; i++ }
        } else i++
    }
    return out
}
