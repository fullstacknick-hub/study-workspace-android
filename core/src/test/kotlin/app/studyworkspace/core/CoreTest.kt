package app.studyworkspace.core

import app.studyworkspace.core.help.HelpLadder
import app.studyworkspace.core.llm.ChatModel
import app.studyworkspace.core.llm.ConfidenceFlags
import app.studyworkspace.core.llm.Contradiction
import app.studyworkspace.core.llm.GradeOutput
import app.studyworkspace.core.llm.GradeTeachBackTask
import app.studyworkspace.core.llm.HelpTask
import app.studyworkspace.core.llm.KeyPoint
import app.studyworkspace.core.llm.ModelCapabilities
import app.studyworkspace.core.llm.ModelChoice
import app.studyworkspace.core.llm.ProviderConfig
import app.studyworkspace.core.llm.TaskResult
import app.studyworkspace.core.llm.TaskRouter
import app.studyworkspace.core.llm.TaskRunner
import app.studyworkspace.core.llm.TaskType
import app.studyworkspace.core.llm.TranslateTask
import app.studyworkspace.core.llm.passes
import app.studyworkspace.core.mastery.MasteryEvent
import app.studyworkspace.core.mastery.MasteryMachine
import app.studyworkspace.core.model.Anchor
import app.studyworkspace.core.model.GlossaryEntry
import app.studyworkspace.core.model.HelpLevel
import app.studyworkspace.core.model.MasteryState
import app.studyworkspace.core.model.Passage
import app.studyworkspace.core.schedule.RetestScheduler
import app.studyworkspace.core.search.Chunker
import app.studyworkspace.core.search.KeywordIndex
import app.studyworkspace.core.teachback.StudyLoop
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

private val petrol = Passage(
    "ch4:p12:2", "ch4", Anchor("ch4", 12, 0, 230),
    "Demand tends to be more elastic over longer time horizons. When the price of petrol rises, drivers can do " +
        "little in the first week, but within a few years many have bought smaller cars, moved closer to work or " +
        "switched to public transport.",
    "en",
)

class MasteryTest {
    @Test fun `confused card becomes practicing on first help`() {
        val t = MasteryMachine.apply(MasteryState.CONFUSED, MasteryEvent.UsedHelp(HelpLevel.HINT))
        assertEquals(MasteryState.PRACTICING, t.to)
        assertTrue(t.reason.isNotBlank())
    }

    @Test fun `retained needs a passed teach-back first`() {
        assertEquals(MasteryState.PRACTICING, MasteryMachine.apply(MasteryState.PRACTICING, MasteryEvent.RetestPassed).to)
        assertEquals(MasteryState.RETAINED, MasteryMachine.apply(MasteryState.EXPLAINED, MasteryEvent.RetestPassed).to)
    }

    @Test fun `failed re-test returns to practicing`() {
        assertEquals(MasteryState.PRACTICING, MasteryMachine.apply(MasteryState.RETAINED, MasteryEvent.RetestFailed).to)
    }

    @Test fun `every transition carries a reason`() {
        val events = listOf(
            MasteryEvent.MarkedConfused, MasteryEvent.UsedHelp(HelpLevel.FULL), MasteryEvent.AnsweredPractice,
            MasteryEvent.TeachBackPassed, MasteryEvent.TeachBackNotYet, MasteryEvent.RetestPassed,
            MasteryEvent.RetestFailed, MasteryEvent.StudentOverride(MasteryState.RETAINED, "I already know this"),
        )
        for (s in MasteryState.entries) for (e in events) assertTrue(MasteryMachine.apply(s, e).reason.isNotBlank())
    }
}

class HelpLadderTest {
    @Test fun `starts at a hint and climbs one level at a time`() {
        val ladder = HelpLadder()
        assertEquals(HelpLevel.HINT, ladder.current)
        assertEquals(HelpLevel.POINTER, ladder.climb())
        ladder.climb(); ladder.climb()
        assertEquals(HelpLevel.FULL, ladder.current)
        assertFalse(ladder.canClimb)
        assertEquals(HelpLevel.FULL, ladder.climb())
        assertEquals(4, ladder.levelsUsed.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a saved log cannot skip levels`() {
        HelpLadder.restore(listOf(HelpLevel.HINT, HelpLevel.FULL))
    }
}

class SchedulerTest {
    private val now = Instant.parse("2026-12-17T09:00:00Z")

    @Test fun `first re-test is at least two days out`() {
        val r = RetestScheduler().afterTeachBackPassed(1, now)
        assertTrue(Duration.between(now, r.due) >= Duration.ofDays(2))
    }

    @Test fun `passing a re-test pushes the next one further out`() {
        val s = RetestScheduler()
        val first = s.afterTeachBackPassed(1, now)
        val second = s.afterRetest(first.scheduleJson, passed = true, now = first.due)
        assertTrue(Duration.between(first.due, second.due) > Duration.between(now, first.due))
    }

    @Test fun `failing a re-test brings it back sooner than passing`() {
        val s = RetestScheduler()
        val first = s.afterTeachBackPassed(1, now)
        val pass = s.afterRetest(first.scheduleJson, passed = true, now = first.due)
        val fail = s.afterRetest(first.scheduleJson, passed = false, now = first.due)
        assertTrue(fail.due.isBefore(pass.due))
    }
}

class StudyLoopTest {
    private var now = Instant.parse("2026-12-17T09:00:00Z")
    private val loop = StudyLoop(clock = { now })

    private val pass = GradeOutput(
        covered = listOf(KeyPoint("buyers find substitutes over time", petrol.id), KeyPoint("short run locked in", petrol.id)),
        missing = emptyList(), contradictions = emptyList(),
    )

    @Test fun `the whole learning loop`() {
        var card = loop.markConfusing("c1", "Why is demand more elastic in the long run?", petrol.anchor).card
        assertEquals(MasteryState.CONFUSED, card.mastery)

        val ladder = HelpLadder()
        card = loop.usedHelp(card, ladder).card
        assertEquals(MasteryState.PRACTICING, card.mastery)

        val step = loop.teachBack(card, pass, ladder, cardNumber = 1)
        card = step.card
        assertEquals(MasteryState.EXPLAINED, card.mastery)
        assertNotNull(card.retestDueEpochMs)
        assertEquals(listOf(HelpLevel.HINT), step.record!!.helpLevelsUsed)
        assertEquals(1, loop.studyQueue(listOf(card)).comingUp.size)

        now = Instant.ofEpochMilli(card.retestDueEpochMs!!)
        assertEquals(1, loop.studyQueue(listOf(card)).retestsDue.size)
        card = loop.retest(card, passed = true).card
        assertEquals(MasteryState.RETAINED, card.mastery)
    }

    @Test fun `a contradiction fails the teach-back even with all points covered`() {
        val withContradiction = pass.copy(contradictions = listOf(Contradiction("less elastic in the long run", petrol.id)))
        assertFalse(withContradiction.passes())
        val card = loop.markConfusing("c2", "q", petrol.anchor).card
        val step = loop.teachBack(card, withContradiction, HelpLadder(), 2)
        assertEquals(MasteryState.PRACTICING, step.card.mastery)
        assertNull(step.card.retestDueEpochMs)
    }
}

class TaskRunnerTest {
    private class Scripted(vararg replies: String) : ChatModel {
        val queue = ArrayDeque(replies.toList())
        val prompts = mutableListOf<String>()
        override suspend fun complete(system: String, user: String): String { prompts += user; return queue.removeFirst() }
    }

    @Test fun `retries once with the error, then succeeds`() = runTest {
        val model = Scripted(
            """Sure! {"text": "Think about it. Then think about substitutes. Then time.", "passageIds": []}""",
            """```json
            {"text": "Ask what a driver can change in a week versus in three years.", "passageIds": []}
            ```""",
        )
        val r = TaskRunner(model).run(HelpTask("Why?", HelpLevel.HINT, listOf(petrol)))
        assertTrue(r is TaskResult.Ok && r.attempts == 2)
        assertTrue(model.prompts[1].contains("at most 1 sentence"))
    }

    @Test fun `two bad replies give an honest failure with the raw text`() = runTest {
        val r = TaskRunner(Scripted("not json", "still not json")).run(HelpTask("Why?", HelpLevel.HINT, listOf(petrol)))
        assertTrue(r is TaskResult.Unreliable && r.raw == "still not json")
    }

    @Test fun `locked glossary term wins over the model's choice`() = runTest {
        val glossary = listOf(GlossaryEntry("elastic", "弹性", locked = true))
        val model = Scripted("""{"translation":"需求在较长时间内往往更有伸缩性。"}""", """{"translation":"需求在较长时间内往往更具弹性。"}""")
        val r = TaskRunner(model).run(TranslateTask(petrol, "Simplified Chinese", glossary))
        assertTrue(r is TaskResult.Ok && r.attempts == 2)
    }

    @Test fun `grader may only cite passages it was given`() {
        val task = GradeTeachBackTask("q", "e", listOf(petrol))
        val problems = task.validate(GradeOutput(listOf(KeyPoint("x", "made-up-id")), emptyList(), emptyList()))
        assertTrue(problems.any { "unknown passage ids" in it })
    }
}

class SearchTest {
    @Test fun `chunker keeps anchors pointing at the page text`() {
        val page = "First paragraph here.\n\nSecond paragraph about petrol prices.\n\n"
        val ps = Chunker.pageToPassages("s", 3, page, "en")
        assertEquals(2, ps.size)
        for (p in ps) assertEquals(p.text, page.substring(p.anchor.start, p.anchor.end))
    }

    @Test fun `finds English and Chinese passages`() {
        val zh = Passage("z", "s", Anchor("s", 1, 0, 10), "汽油价格上涨时，司机在第一周几乎无能为力。", "zh")
        val other = Passage("o", "s", Anchor("s", 1, 0, 10), "Insulin has few substitutes.", "en")
        val index = KeywordIndex(listOf(petrol, zh, other))
        assertEquals(petrol.id, index.search("petrol price long run").first().passage.id)
        assertEquals("z", index.search("汽油价格").first().passage.id)
    }
}

class ProviderTest {
    @Test fun `api key never appears in toString`() {
        val p = ProviderConfig("OpenCode Go", "https://opencode.ai/inference/go", "sk-secret-123456")
        assertFalse(p.toString().contains("secret"))
        assertTrue(p.toString().contains("3456"))
    }

    @Test fun `image tasks are hidden without an image-capable model`() {
        val p = ProviderConfig("x", "https://example.com", "k")
        val router = TaskRouter(fast = ModelChoice(p, "small"))
        assertNull(router.modelFor(TaskType.READ_FIGURE))
        assertNotNull(router.modelFor(TaskType.TRANSLATE))
        val withVision = TaskRouter(ModelChoice(p, "small"), ModelChoice(p, "big", ModelCapabilities(imageInput = true)))
        assertEquals("big", withVision.modelFor(TaskType.STEP_CHECK)!!.modelId)
    }

    @Test fun `formulas lower confidence`() {
        val f = petrol.copy(text = "Elasticity e = (dQ/Q) / (dP/P)")
        assertTrue(ConfidenceFlags.lowerConfidence(f, emptyList(), emptyList()))
        assertFalse(ConfidenceFlags.lowerConfidence(petrol, emptyList(), emptyList()))
    }
}
