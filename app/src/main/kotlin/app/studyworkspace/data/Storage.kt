package app.studyworkspace.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.studyworkspace.core.model.Card
import app.studyworkspace.core.model.GlossaryEntry
import app.studyworkspace.core.model.SessionRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Everything the slice keeps on the device. Local-first: nothing here leaves the phone. */
@Serializable
data class SavedState(
    val cards: List<Card> = emptyList(),
    val glossary: List<GlossaryEntry> = SampleCourse.glossary,
    val sessions: List<SessionRecord> = emptyList(),
    val nextCardNumber: Int = 1,
    val provider: SavedProvider? = null,
)

/** Provider settings without the key, which is stored encrypted on its own. */
@Serializable
data class SavedProvider(
    val name: String,
    val baseUrl: String,
    val chatPath: String,
    val modelId: String,
    val jsonMode: Boolean = false,
)

class LocalStore(context: Context) {
    private val file = File(context.filesDir, "study-state.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): SavedState = runCatching { json.decodeFromString(SavedState.serializer(), file.readText()) }
        .getOrDefault(SavedState())

    fun save(state: SavedState) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(SavedState.serializer(), state))
        tmp.renameTo(file)
    }

    /** Session records as one JSON file, for measuring trials with real students. */
    fun exportSessions(state: SavedState): String =
        json.encodeToString(kotlinx.serialization.builtins.ListSerializer(SessionRecord.serializer()), state.sessions)
}

/**
 * The student's API key, encrypted with an AES key held in the Android Keystore. The key
 * never appears in logs, exports or project bundles.
 */
class SecureKeyStore(context: Context) {
    private val prefs = context.getSharedPreferences("secure-keys", Context.MODE_PRIVATE)
    private val alias = "study-workspace-api-key"

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    fun put(apiKey: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val sealed = cipher.iv + cipher.doFinal(apiKey.toByteArray(Charsets.UTF_8))
        prefs.edit().putString("key", Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    fun get(): String? {
        val stored = prefs.getString("key", null) ?: return null
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes, 0, 12))
            String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
        }.getOrNull()
    }

    fun clear() = prefs.edit().remove("key").apply()
}
