package app.studyworkspace.data

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.studyworkspace.core.help.HelpLadder
import app.studyworkspace.core.llm.GradeOutput
import app.studyworkspace.core.llm.HelpOutput
import app.studyworkspace.core.llm.ModelCapabilities
import app.studyworkspace.core.llm.ModelChoice
import app.studyworkspace.core.llm.ModelError
import app.studyworkspace.core.llm.OpenAiCompatibleClient
import app.studyworkspace.core.llm.ProviderConfig
import app.studyworkspace.core.llm.TranslateOutput
import app.studyworkspace.core.llm.passes
import app.studyworkspace.core.mastery.Transition
import app.studyworkspace.core.model.Card
import app.studyworkspace.core.model.HelpLevel
import app.studyworkspace.core.model.MasteryState
import app.studyworkspace.core.model.Passage
import app.studyworkspace.core.search.KeywordIndex
import app.studyworkspace.core.teachback.StudyLoop
import app.studyworkspace.core.teachback.StudyQueue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/** The open card's session: help climbed so far, the teach-back and its result. */
data class CardSession(
    val cardId: String,
    val isRetest: Boolean,
    val ladderLog: List<HelpLevel> = listOf(HelpLevel.HINT),
    val help: Map<HelpLevel, Answer<HelpOutput>> = emptyMap(),
    val explanation: String = "",
    val grading: Boolean = false,
    val result: Answer<GradeOutput>? = null,
    val transition: Transition? = null,
)

data class UiState(
    val saved: SavedState = SavedState(),
    val modelLabel: String = "",
    val demo: Boolean = true,
    val selectedPassageId: String? = null,
    val translations: Map<String, Answer<TranslateOutput>> = emptyMap(),
    val session: CardSession? = null,
    val connectionTest: String? = null,
) {
    val queue: StudyQueue get() = StudyLoop().studyQueue(saved.cards)
    val currentCard: Card? get() = session?.let { s -> saved.cards.firstOrNull { it.id == s.cardId } }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LocalStore(app)
    private val keys = SecureKeyStore(app)
    private val loop = StudyLoop()
    private val index = KeywordIndex(SampleCourse.passages)
    private var model: StudyModel = DemoModel()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        val saved = store.load()
        model = buildModel(saved.provider)
        _state.value = UiState(saved = saved, modelLabel = model.label, demo = model is DemoModel)
    }

    private fun buildModel(p: SavedProvider?): StudyModel {
        val key = keys.get()
        return if (p != null && !key.isNullOrBlank()) {
            runCatching { LiveModel(ProviderConfig(p.name, p.baseUrl, key, p.chatPath), p.modelId, p.jsonMode) }
                .getOrElse { DemoModel() }
        } else DemoModel()
    }

    private fun persist(transform: (SavedState) -> SavedState) {
        _state.update { it.copy(saved = transform(it.saved)) }
        store.save(_state.value.saved)
    }

    private fun replaceCard(card: Card) = persist { s -> s.copy(cards = s.cards.map { if (it.id == card.id) card else it }) }

    fun passage(id: String?): Passage? = SampleCourse.passages.firstOrNull { it.id == id }

    /** Up to six passages for a question: the card's own anchor first, then keyword matches. */
    private fun passagesFor(card: Card): List<Passage> {
        val own = SampleCourse.passages.filter { p -> card.anchors.any { it.sourceId == p.sourceId && it.start == p.anchor.start } }
        val more = index.search(card.text, limit = 6).map { it.passage }
        return (own + more).distinctBy { it.id }.take(6)
    }

    // ---------------------------------------------------------------- Reader

    fun select(passageId: String?) = _state.update { it.copy(selectedPassageId = passageId) }

    fun translate(passageId: String) {
        val p = passage(passageId) ?: return
        if (_state.value.translations[passageId] is Answer.Ready) return
        viewModelScope.launch {
            val a = model.translate(p, _state.value.saved.glossary)
            _state.update { it.copy(translations = it.translations + (passageId to a)) }
        }
    }

    /** "I don't get this": creates a question card in the confused state and opens it. */
    fun markConfusing(passageId: String, question: String, note: String?) {
        val p = passage(passageId) ?: return
        val step = loop.markConfusing(UUID.randomUUID().toString(), question.ifBlank { "What does this passage mean?" }, p.anchor, note)
        persist { it.copy(cards = it.cards + step.card) }
        openCard(step.card.id)
    }

    // ---------------------------------------------------------------- Card, help ladder, teach-back

    fun openCard(cardId: String) {
        val card = _state.value.saved.cards.firstOrNull { it.id == cardId } ?: return
        val now = System.currentTimeMillis()
        val retest = card.retestDueEpochMs != null && card.retestDueEpochMs!! <= now &&
            (card.mastery == MasteryState.EXPLAINED || card.mastery == MasteryState.RETAINED)
        _state.update { it.copy(session = CardSession(cardId, isRetest = retest)) }
        if (!retest) loadHelp(HelpLevel.HINT)
    }

    private fun loadHelp(level: HelpLevel) {
        val card = _state.value.currentCard ?: return
        val step = loop.usedHelp(card, HelpLadder.restore(_state.value.session!!.ladderLog))
        if (step.transition.changed) {
            replaceCard(step.card)
            _state.update { it.copy(session = it.session?.copy(transition = step.transition)) }
        }
        viewModelScope.launch {
            val a = model.help(card.text, level, passagesFor(card))
            _state.update { it.copy(session = it.session?.copy(help = it.session.help + (level to a))) }
        }
    }

    fun moreHelp() {
        val s = _state.value.session ?: return
        val ladder = HelpLadder.restore(s.ladderLog)
        if (!ladder.canClimb) return
        val level = ladder.climb()
        _state.update { it.copy(session = s.copy(ladderLog = ladder.levelsUsed)) }
        loadHelp(level)
    }

    fun setExplanation(text: String) = _state.update { it.copy(session = it.session?.copy(explanation = text)) }

    fun submitTeachBack() {
        val s = _state.value.session ?: return
        val card = _state.value.currentCard ?: return
        if (s.explanation.isBlank()) return
        _state.update { it.copy(session = s.copy(grading = true, result = null)) }
        viewModelScope.launch {
            val a = model.grade(card.text, s.explanation, passagesFor(card))
            var transition: Transition? = null
            if (a is Answer.Ready) {
                val step = if (s.isRetest) loop.retest(card, a.value.passes())
                else loop.teachBack(card, a.value, HelpLadder.restore(s.ladderLog), _state.value.saved.nextCardNumber)
                transition = step.transition
                persist { saved ->
                    saved.copy(
                        cards = saved.cards.map { if (it.id == card.id) step.card else it },
                        sessions = saved.sessions + listOfNotNull(step.record),
                        nextCardNumber = saved.nextCardNumber + 1,
                    )
                }
            }
            _state.update { it.copy(session = it.session?.copy(grading = false, result = a, transition = transition ?: it.session.transition)) }
        }
    }

    /** The student disputes the result. Their state wins and the override is logged. */
    fun dispute(to: MasteryState, why: String) {
        val card = _state.value.currentCard ?: return
        val step = loop.override(card, to, why)
        persist { it.copy(cards = it.cards.map { c -> if (c.id == card.id) step.card else c }, sessions = it.sessions + listOfNotNull(step.record)) }
        _state.update { it.copy(session = it.session?.copy(transition = step.transition)) }
    }

    fun closeCard() = _state.update { it.copy(session = null) }

    // ---------------------------------------------------------------- Settings

    fun saveProvider(name: String, baseUrl: String, chatPath: String, modelId: String, jsonMode: Boolean, apiKey: String) {
        if (apiKey.isNotBlank()) keys.put(apiKey.trim())
        val p = SavedProvider(name.trim(), baseUrl.trim(), chatPath.trim().ifBlank { "/v1/chat/completions" }, modelId.trim(), jsonMode)
        persist { it.copy(provider = p) }
        model = buildModel(p)
        _state.update { it.copy(modelLabel = model.label, demo = model is DemoModel) }
    }

    fun removeProvider() {
        keys.clear()
        persist { it.copy(provider = null) }
        model = DemoModel()
        _state.update { it.copy(modelLabel = model.label, demo = true, connectionTest = null) }
    }

    /** "Test connection": checks the key and lists the provider's models. */
    fun testConnection(baseUrl: String, apiKey: String) {
        val key = apiKey.ifBlank { keys.get().orEmpty() }
        _state.update { it.copy(connectionTest = "Testing…") }
        viewModelScope.launch {
            val msg = try {
                val client = OpenAiCompatibleClient(ModelChoice(ProviderConfig("test", baseUrl.trim(), key), "", ModelCapabilities()))
                val models = client.listModels()
                "Connected. ${models.size} models: ${models.take(8).joinToString()}"
            } catch (e: ModelError) {
                e.message ?: "Failed"
            } catch (e: IllegalArgumentException) {
                e.message ?: "Invalid base URL"
            }
            _state.update { it.copy(connectionTest = msg) }
        }
    }

    fun exportSessions(): String = store.exportSessions(_state.value.saved)
}
