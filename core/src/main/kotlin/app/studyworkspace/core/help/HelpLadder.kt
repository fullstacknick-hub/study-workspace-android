package app.studyworkspace.core.help

import app.studyworkspace.core.model.HelpLevel

/**
 * One card's walk up the help ladder. It always starts at a hint and climbs one level per
 * request, so the full explanation is never one tap away. Every level opened is logged.
 *
 * Why: in Bastani et al. (PNAS 2025) open AI access raised practice scores but lowered exam
 * scores by 17%; a tutor that gave hints instead of answers removed that drop.
 */
class HelpLadder private constructor(private val used: MutableList<HelpLevel>) {

    constructor() : this(mutableListOf(HelpLevel.HINT))

    val current: HelpLevel get() = used.last()

    val levelsUsed: List<HelpLevel> get() = used.toList()

    val canClimb: Boolean get() = current.next() != null

    /** The level "More help" would open, or null at the top. */
    val nextLevel: HelpLevel? get() = current.next()

    /** Opens the next level. Returns the level now shown. Does nothing at the top. */
    fun climb(): HelpLevel {
        current.next()?.let { used += it }
        return current
    }

    companion object {
        /** Restores a ladder from a saved log, e.g. after the app was closed mid-card. */
        fun restore(levelsUsed: List<HelpLevel>): HelpLadder {
            require(levelsUsed.isNotEmpty() && levelsUsed.first() == HelpLevel.HINT) {
                "a help log starts with a hint"
            }
            require(levelsUsed.zipWithNext().all { (a, b) -> b.number == a.number + 1 }) {
                "a help log climbs one level at a time"
            }
            return HelpLadder(levelsUsed.toMutableList())
        }
    }
}
