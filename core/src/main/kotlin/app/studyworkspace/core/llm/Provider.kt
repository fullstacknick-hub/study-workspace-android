package app.studyworkspace.core.llm

import kotlinx.serialization.Serializable

/**
 * One model provider the student added. The base URL is always editable, never fixed in
 * code. The key lives in the device's protected storage; this object only carries it in
 * memory and never prints it.
 */
data class ProviderConfig(
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    /** Path appended to [baseUrl] for chat requests. OpenCode Go: confirm in its console. */
    val chatPath: String = "/v1/chat/completions",
    val modelsPath: String = "/v1/models",
) {
    init {
        require(baseUrl.startsWith("https://") || baseUrl.startsWith("http://localhost") || baseUrl.startsWith("http://127.0.0.1")) {
            "base URL must use https"
        }
    }

    override fun toString(): String =
        "ProviderConfig(name=$name, baseUrl=$baseUrl, apiKey=${redact(apiKey)}, chatPath=$chatPath)"

    companion object {
        fun redact(key: String): String = if (key.length <= 4) "****" else "****" + key.takeLast(4)
    }
}

@Serializable
data class ModelCapabilities(
    val imageInput: Boolean = false,
    val structuredOutput: Boolean = false,
    val contextTokens: Int = 8_000,
)

/** A model as the router sees it: which provider, which id, what it can do. */
data class ModelChoice(
    val provider: ProviderConfig,
    val modelId: String,
    val capabilities: ModelCapabilities = ModelCapabilities(),
)

/** Every narrow job the app gives a model. The thin slice implements the first three. */
enum class TaskType(val needsImages: Boolean = false) {
    TRANSLATE,
    HINT,
    GRADE_TEACH_BACK,
    EXPLAIN,
    EXTRACT_TERMS,
    COMPARE,
    CHECK_CLAIM,
    WRITE_FORMULA,
    PROPOSE_CHART,
    READ_FIGURE(needsImages = true),
    STEP_CHECK(needsImages = true),
}

/**
 * Picks a model per task. The student sets a fast model and, optionally, a strong one;
 * with only one set it handles everything. A task whose capability is missing returns null,
 * and the feature is hidden.
 */
class TaskRouter(
    private val fast: ModelChoice,
    private val strong: ModelChoice? = null,
    private val strongTasks: Set<TaskType> = setOf(TaskType.GRADE_TEACH_BACK, TaskType.CHECK_CLAIM, TaskType.COMPARE),
) {
    fun modelFor(task: TaskType): ModelChoice? {
        val preferred = if (task in strongTasks && strong != null) strong else fast
        val candidates = listOfNotNull(preferred, fast, strong).distinct()
        return candidates.firstOrNull { !task.needsImages || it.capabilities.imageInput }
    }
}
