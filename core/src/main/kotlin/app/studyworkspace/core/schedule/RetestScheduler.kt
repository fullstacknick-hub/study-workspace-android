package app.studyworkspace.core.schedule

import io.github.openspacedrepetition.Card as FsrsCard
import io.github.openspacedrepetition.Rating
import io.github.openspacedrepetition.Scheduler
import java.time.Duration
import java.time.Instant

/** When a card's next help-off re-test is due, plus the scheduler state to save on the card. */
data class Retest(val due: Instant, val scheduleJson: String)

/**
 * Schedules delayed re-tests with FSRS (open-spaced-repetition/java-fsrs, MIT).
 *
 * The spec's rule "two or more days after a teach-back passes" is kept as a floor:
 * FSRS picks the interval from the card's history, and the result is never earlier than
 * [minimumGap]. The student can change the floor in settings.
 */
class RetestScheduler(
    private val minimumGap: Duration = Duration.ofDays(2),
    desiredRetention: Double = 0.9,
) {
    private val scheduler: Scheduler = Scheduler.builder()
        .desiredRetention(desiredRetention)
        .enableFuzzing(false)
        .build()

    /** A teach-back just passed: start the card's schedule and return its first re-test. */
    fun afterTeachBackPassed(cardNumber: Int, now: Instant): Retest {
        val fresh = FsrsCard.builder().cardId(cardNumber).due(now).build()
        // A pass on the first attempt is a "good" first review; a second "good" moves it
        // out of FSRS's short learning steps and into day-scale review.
        val first = scheduler.reviewCard(fresh, Rating.GOOD, now).card()
        val second = scheduler.reviewCard(first, Rating.GOOD, now).card()
        return Retest(atLeastMinimum(second.due, now), second.toJson())
    }

    /** A re-test with help off was taken: schedule the next one from the result. */
    fun afterRetest(scheduleJson: String, passed: Boolean, now: Instant): Retest {
        val card = FsrsCard.fromJson(scheduleJson)
        val next = scheduler.reviewCard(card, if (passed) Rating.GOOD else Rating.AGAIN, now).card()
        val due = if (passed) atLeastMinimum(next.due, now) else next.due
        return Retest(due, next.toJson())
    }

    private fun atLeastMinimum(due: Instant, now: Instant): Instant {
        val floor = now.plus(minimumGap)
        return if (due.isBefore(floor)) floor else due
    }
}
