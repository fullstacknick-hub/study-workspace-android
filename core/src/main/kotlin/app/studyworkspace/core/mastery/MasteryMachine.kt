package app.studyworkspace.core.mastery

import app.studyworkspace.core.model.HelpLevel
import app.studyworkspace.core.model.MasteryState
import app.studyworkspace.core.model.MasteryState.CONFUSED
import app.studyworkspace.core.model.MasteryState.EXPLAINED
import app.studyworkspace.core.model.MasteryState.NEW
import app.studyworkspace.core.model.MasteryState.PRACTICING
import app.studyworkspace.core.model.MasteryState.RETAINED

/** Things that can happen to a card. Each one maps to exactly one transition rule. */
sealed interface MasteryEvent {
    /** The student selected a passage and chose "I don't get this". */
    data object MarkedConfused : MasteryEvent

    /** The student opened a help level on the card. */
    data class UsedHelp(val level: HelpLevel) : MasteryEvent

    /** The student answered a practice question on the card. */
    data object AnsweredPractice : MasteryEvent

    data object TeachBackPassed : MasteryEvent
    data object TeachBackNotYet : MasteryEvent

    /** A delayed re-test, always taken with help switched off. */
    data object RetestPassed : MasteryEvent
    data object RetestFailed : MasteryEvent

    /** The student disputed a result and set the state themselves. Logged, never silent. */
    data class StudentOverride(val to: MasteryState, val why: String) : MasteryEvent
}

/** A transition always carries a reason the UI shows: the app never changes a state silently. */
data class Transition(
    val from: MasteryState,
    val to: MasteryState,
    val reason: String,
) {
    val changed: Boolean get() = from != to
}

/**
 * The mastery rules. The spec defined confused, explained, retained and the failed re-test;
 * the research review added the missing entry into practicing: a confused or new card becomes
 * practicing the first time the student uses help or answers a practice question on it.
 */
object MasteryMachine {

    fun apply(state: MasteryState, event: MasteryEvent): Transition = when (event) {
        MasteryEvent.MarkedConfused ->
            Transition(state, CONFUSED, "You marked this as confusing.")

        is MasteryEvent.UsedHelp ->
            if (state == NEW || state == CONFUSED) {
                Transition(state, PRACTICING, "You started working on it with a ${event.level.label.lowercase()}.")
            } else {
                Transition(state, state, "Help used; state unchanged.")
            }

        MasteryEvent.AnsweredPractice ->
            if (state == NEW || state == CONFUSED) {
                Transition(state, PRACTICING, "You answered a practice question on it.")
            } else {
                Transition(state, state, "Practice answered; state unchanged.")
            }

        MasteryEvent.TeachBackPassed -> when (state) {
            NEW, CONFUSED, PRACTICING ->
                Transition(state, EXPLAINED, "Your explanation covered every key point with no contradictions.")
            EXPLAINED, RETAINED ->
                Transition(state, state, "Teach-back passed again; a re-test without help decides retained.")
        }

        MasteryEvent.TeachBackNotYet -> when (state) {
            NEW, CONFUSED ->
                Transition(state, PRACTICING, "Your explanation missed a key point, so the card is being practised.")
            else ->
                Transition(state, state, "Teach-back not passed yet; state unchanged.")
        }

        MasteryEvent.RetestPassed -> when (state) {
            EXPLAINED, RETAINED ->
                Transition(state, RETAINED, "You passed a delayed re-test with help off.")
            else ->
                Transition(state, state, "A re-test only counts after a teach-back has passed.")
        }

        MasteryEvent.RetestFailed -> when (state) {
            EXPLAINED, RETAINED ->
                Transition(state, PRACTICING, "The delayed re-test was not passed, so the card returns to practising.")
            else ->
                Transition(state, state, "Re-test not passed; state unchanged.")
        }

        is MasteryEvent.StudentOverride ->
            Transition(state, event.to, "You changed this yourself: ${event.why}")
    }
}
