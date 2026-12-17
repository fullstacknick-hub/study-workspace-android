package app.studyworkspace.core.model

import kotlinx.serialization.Serializable

/*
 * The shared data model from the functional spec. Every function of the app reads and
 * writes these same objects; that is what makes it one product rather than four tools.
 * Version 1 of the thin slice uses Source, Anchor, Passage, Card, GlossaryEntry and
 * SessionRecord. Course and Project are declared so later stages extend, not reshape.
 */

@Serializable
data class Course(
    val id: String,
    val name: String,
    val term: String? = null,
    val languageOfInstruction: String,
)

@Serializable
data class Source(
    val id: String,
    val title: String,
    val courseId: String,
    val language: String,
    val type: SourceType,
    val versionGroup: String? = null,
    val importedAtEpochMs: Long,
)

@Serializable
enum class SourceType { PDF, IMAGE, TEXT, MARKDOWN, NOTE }

/** A location inside a source: a page, plus a character range on that page's text. */
@Serializable
data class Anchor(
    val sourceId: String,
    val page: Int,
    val start: Int,
    val end: Int,
) {
    init {
        require(page >= 1) { "page is 1-based" }
        require(start in 0..end) { "anchor range must satisfy 0 <= start <= end" }
    }

    /** The short label used on source chips, e.g. "p.12 ¶2" is built by the UI from this. */
    fun label(paragraph: Int? = null): String =
        if (paragraph == null) "p.$page" else "p.$page ¶$paragraph"
}

@Serializable
data class Passage(
    val id: String,
    val sourceId: String,
    val anchor: Anchor,
    val text: String,
    val language: String,
)

@Serializable
enum class CardType { TERM, CONCEPT, QUESTION, CLAIM }

/** Where a card's text came from. Student text carries no marker in the UI. */
@Serializable
enum class Origin { STUDENT, AI, AI_EDITED }

@Serializable
enum class MasteryState { NEW, CONFUSED, PRACTICING, EXPLAINED, RETAINED }

@Serializable
data class Card(
    val id: String,
    val type: CardType,
    val text: String,
    val anchors: List<Anchor>,
    val mastery: MasteryState = MasteryState.NEW,
    val origin: Origin = Origin.STUDENT,
    val note: String? = null,
    /** Re-test schedule state, as the FSRS library's own JSON. Null until first teach-back pass. */
    val scheduleJson: String? = null,
    val retestDueEpochMs: Long? = null,
)

@Serializable
data class GlossaryEntry(
    val sourceTerm: String,
    val translation: String,
    val definition: String? = null,
    val field: String? = null,
    val anchors: List<Anchor> = emptyList(),
    val locked: Boolean = false,
)

@Serializable
enum class HelpLevel(val number: Int, val label: String) {
    HINT(1, "Hint"),
    POINTER(2, "Pointer"),
    ONE_STEP(3, "One step"),
    FULL(4, "Full explanation");

    fun next(): HelpLevel? = entries.firstOrNull { it.number == number + 1 }
}

@Serializable
enum class SessionResult { PASSED, NOT_YET, DISPUTED_OVERRIDDEN, ABANDONED }

/** The log of one feedback session; exportable so trials with real students can be measured. */
@Serializable
data class SessionRecord(
    val cardId: String,
    val helpLevelsUsed: List<HelpLevel>,
    val result: SessionResult,
    val atEpochMs: Long,
    val stateBefore: MasteryState,
    val stateAfter: MasteryState,
    val reason: String,
)
