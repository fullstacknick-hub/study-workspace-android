package app.studyworkspace.core.teachback

import app.studyworkspace.core.help.HelpLadder
import app.studyworkspace.core.llm.GradeOutput
import app.studyworkspace.core.llm.passes
import app.studyworkspace.core.mastery.MasteryEvent
import app.studyworkspace.core.mastery.MasteryMachine
import app.studyworkspace.core.mastery.Transition
import app.studyworkspace.core.model.Anchor
import app.studyworkspace.core.model.Card
import app.studyworkspace.core.model.CardType
import app.studyworkspace.core.model.MasteryState
import app.studyworkspace.core.model.Origin
import app.studyworkspace.core.model.SessionRecord
import app.studyworkspace.core.model.SessionResult
import app.studyworkspace.core.schedule.RetestScheduler
import java.time.Instant

/** A card after a step of the loop, with the transition the UI must show and the log entry. */
data class Step(val card: Card, val transition: Transition, val record: SessionRecord? = null)

/**
 * The learning core of the thin slice, in one place: mark confusing, climb the help ladder,
 * teach back, then a delayed re-test with help off. Pure logic; the app persists the results.
 */
class StudyLoop(
    private val scheduler: RetestScheduler = RetestScheduler(),
    private val clock: () -> Instant = Instant::now,
) {
    /** "I don't get this" on a selected passage creates a question card in the confused state. */
    fun markConfusing(id: String, question: String, anchor: Anchor, note: String? = null): Step {
        val t = MasteryMachine.apply(MasteryState.NEW, MasteryEvent.MarkedConfused)
        val card = Card(
            id = id, type = CardType.QUESTION, text = question, anchors = listOf(anchor),
            mastery = t.to, origin = Origin.STUDENT, note = note,
        )
        return Step(card, t)
    }

    /** The student opened [ladder]'s current level on [card]. */
    fun usedHelp(card: Card, ladder: HelpLadder): Step {
        val t = MasteryMachine.apply(card.mastery, MasteryEvent.UsedHelp(ladder.current))
        return Step(card.copy(mastery = t.to), t)
    }

    /** A graded teach-back. The pass rule is code: every key point and no contradictions. */
    fun teachBack(card: Card, grade: GradeOutput, ladder: HelpLadder, cardNumber: Int): Step {
        val now = clock()
        val passed = grade.passes()
        val t = MasteryMachine.apply(
            card.mastery,
            if (passed) MasteryEvent.TeachBackPassed else MasteryEvent.TeachBackNotYet,
        )
        var updated = card.copy(mastery = t.to)
        if (passed && t.to == MasteryState.EXPLAINED && card.scheduleJson == null) {
            val retest = scheduler.afterTeachBackPassed(cardNumber, now)
            updated = updated.copy(scheduleJson = retest.scheduleJson, retestDueEpochMs = retest.due.toEpochMilli())
        }
        val record = SessionRecord(
            cardId = card.id,
            helpLevelsUsed = ladder.levelsUsed,
            result = if (passed) SessionResult.PASSED else SessionResult.NOT_YET,
            atEpochMs = now.toEpochMilli(),
            stateBefore = card.mastery,
            stateAfter = t.to,
            reason = t.reason,
        )
        return Step(updated, t, record)
    }

    /** A delayed re-test, taken with help off. */
    fun retest(card: Card, passed: Boolean): Step {
        val now = clock()
        val t = MasteryMachine.apply(card.mastery, if (passed) MasteryEvent.RetestPassed else MasteryEvent.RetestFailed)
        val schedule = card.scheduleJson
        val updated = if (schedule != null) {
            val next = scheduler.afterRetest(schedule, passed, now)
            card.copy(mastery = t.to, scheduleJson = next.scheduleJson, retestDueEpochMs = next.due.toEpochMilli())
        } else {
            card.copy(mastery = t.to)
        }
        val record = SessionRecord(
            cardId = card.id, helpLevelsUsed = emptyList(),
            result = if (passed) SessionResult.PASSED else SessionResult.NOT_YET,
            atEpochMs = now.toEpochMilli(), stateBefore = card.mastery, stateAfter = t.to, reason = t.reason,
        )
        return Step(updated, t, record)
    }

    /** The student disputes a result and sets the state. The override is logged. */
    fun override(card: Card, to: MasteryState, why: String): Step {
        val t = MasteryMachine.apply(card.mastery, MasteryEvent.StudentOverride(to, why))
        val record = SessionRecord(
            cardId = card.id, helpLevelsUsed = emptyList(), result = SessionResult.DISPUTED_OVERRIDDEN,
            atEpochMs = clock().toEpochMilli(), stateBefore = card.mastery, stateAfter = to, reason = t.reason,
        )
        return Step(card.copy(mastery = to), t, record)
    }

    /**
     * The Study screen's list, in order: re-tests due now, cards still confused, then the
     * rest that are being practised. "Continue reading" is added by the app from the reader.
     */
    fun studyQueue(cards: List<Card>): StudyQueue {
        val now = clock().toEpochMilli()
        val due = cards.filter { it.retestDueEpochMs != null && it.retestDueEpochMs <= now &&
            (it.mastery == MasteryState.EXPLAINED || it.mastery == MasteryState.RETAINED) }
            .sortedBy { it.retestDueEpochMs }
        val confused = cards.filter { it.mastery == MasteryState.CONFUSED }
        val practicing = cards.filter { it.mastery == MasteryState.PRACTICING }
        val comingUp = cards.filter { it.retestDueEpochMs != null && it.retestDueEpochMs > now }
            .sortedBy { it.retestDueEpochMs }
        return StudyQueue(due, confused, practicing, comingUp)
    }
}

data class StudyQueue(
    val retestsDue: List<Card>,
    val stillConfused: List<Card>,
    val practicing: List<Card>,
    val comingUp: List<Card>,
)
