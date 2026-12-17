package app.studyworkspace.core.llm

import java.security.MessageDigest

/**
 * Results are cached by passage, task, model and glossary version, so a repeat view costs
 * nothing. The app backs this with its database; [InMemoryResultCache] is for tests and the CLI.
 */
interface ResultCache {
    fun get(key: String): String?
    fun put(key: String, value: String)

    companion object {
        fun key(task: TaskType, modelId: String, glossaryVersion: Int, vararg inputs: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            for (part in listOf(task.name, modelId, glossaryVersion.toString()) + inputs) {
                digest.update(part.toByteArray(Charsets.UTF_8))
                digest.update(0)
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

class InMemoryResultCache : ResultCache {
    private val map = HashMap<String, String>()
    override fun get(key: String): String? = map[key]
    override fun put(key: String, value: String) { map[key] = value }
}
