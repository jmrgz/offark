package org.offark.app.games

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.games.quiz.Quiz
import org.offark.app.games.quiz.Quiz.Move
import org.offark.app.games.quiz.QuizBank
import org.offark.app.games.quiz.QuizTexts

class QuizTest {
    private val r = Quiz.rules
    private val rnd = Random(7)

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.exists()) return f
            dir = dir.parentFile
        }
        error("$rel not found")
    }

    private fun texts(lang: String) =
        QuizTexts.parse(repoFile("app/composeApp/src/commonMain/composeResources/files/games/quiz/$lang.json").readText())

    @Test
    fun bankIsTheSameInEveryLanguage() {
        val ids = QuizBank.all.map { it.id }
        assertTrue(ids.size >= 90, "about 100 questions (${ids.size})")
        assertEquals(ids.size, ids.toSet().size, "ids are unique")
        for (q in QuizBank.all) {
            assertTrue(q.correct in 0 until Quiz.OPTIONS, q.id)
            assertTrue(q.category in Quiz.CATEGORY_EMOJI, "${q.id}: emoji for ${q.category}")
            assertTrue(q.guide.startsWith(q.category + "/"), "${q.id}: ${q.guide}")
        }
        for (lang in QuizTexts.LANGS) {
            val t = texts(lang)
            assertEquals(ids.toSet(), t.keys, "$lang: same ids as the bank")
            for ((id, x) in t) {
                assertTrue(x.q.isNotBlank() && x.why.isNotBlank(), "$lang $id: empty text")
                assertEquals(Quiz.OPTIONS, x.o.size, "$lang $id: 4 options")
                assertTrue(x.o.all { it.isNotBlank() }, "$lang $id: empty option")
                assertEquals(Quiz.OPTIONS, x.o.map { it.trim().lowercase() }.toSet().size, "$lang $id: repeated option")
            }
        }
    }

    @Test
    fun everyQuestionLinksToAGuideInEveryLanguage() {
        val content = repoFile("content")
        for (q in QuizBank.all) for (lang in QuizTexts.LANGS) {
            val f = File(content, "$lang/${q.guide}.md")
            assertTrue(f.isFile, "${q.id}: $lang/${q.guide}.md")
            // The board opens it as "guide:<id>".
            val id = f.readLines().firstOrNull { it.startsWith("id:") }?.removePrefix("id:")?.trim()
            assertEquals(q.guideId, id, "${q.id}: guide id in $lang")
        }
    }

    @Test
    fun startPicksTenDifferentQuestionsAndShufflesOptions() {
        val s = r.start(3, rnd)
        assertEquals(Quiz.ROUND, s.questions.size)
        assertEquals(Quiz.ROUND, s.questions.toSet().size)
        assertTrue(s.questions.all { it in QuizBank.byId })
        assertTrue(s.orders.all { it.sorted() == (0 until Quiz.OPTIONS).toList() })
        assertEquals(setOf(0, 1, 2), r.turn(s))
    }

    @Test
    fun everyoneAnswersAtOnceAndAnswersStayHidden() {
        var s = r.start(3, rnd)
        s = assertNotNull(r.apply(s, 1, Move(0, 2), rnd))
        assertEquals(setOf(0, 2), r.turn(s))
        assertNull(r.apply(s, 1, Move(0, 1), rnd), "one answer each")
        assertNull(r.apply(s, 0, Move(1, 1), rnd), "another question")
        assertNull(r.apply(s, 0, Move(0, 4), rnd), "no such option")
        assertNull(r.apply(s, 0, Move(0, Quiz.NEXT), rnd), "no moving on before the reveal")
        assertNull(r.apply(s, 5, Move(0, 1), rnd), "no such seat")
        assertEquals(2, r.view(s, 1).answers[1], "your own answer")
        assertEquals(Quiz.HIDDEN, r.view(s, 0).answers[1], "others' answers hidden")
        assertEquals(Quiz.HIDDEN, r.view(s, -1).answers[1], "spectators too")
        assertEquals(Quiz.NONE, r.view(s, 0).answers[0])
        // Through the network JSON as well.
        val json = SessionViews.viewJson(Quiz.def, s, 0)
        assertEquals(Quiz.HIDDEN, SessionViews.decodeView(Quiz.def, json)!!.answers[1])
        assertTrue(!s.reveal)
    }

    @Test
    fun revealScoresAndAnyoneMovesOn() {
        var s = r.start(3, rnd)
        val right = Quiz.rightPosition(s)
        val wrong = (right + 1) % Quiz.OPTIONS
        s = r.apply(s, 0, Move(0, right), rnd)!!
        s = r.apply(s, 1, Move(0, wrong), rnd)!!
        s = r.apply(s, 2, Move(0, right), rnd)!!
        assertTrue(s.reveal)
        assertEquals(listOf(1, 0, 1), s.scores)
        assertEquals(setOf(0, 1, 2), r.turn(s), "anyone may move on")
        assertEquals(listOf(right, wrong, right), r.view(s, 1).answers, "all answers shown at the reveal")
        assertNull(r.ai(s, 0, rnd), "the machine never moves on for the people")
        assertNull(r.apply(s, 0, Move(0, 1), rnd), "no answering during the reveal")
        val next = assertNotNull(r.apply(s, 2, Move(0, Quiz.NEXT), rnd))
        assertEquals(1, next.index)
        assertTrue(!next.reveal)
        assertEquals(listOf(Quiz.NONE, Quiz.NONE, Quiz.NONE), next.answers)
        assertNull(r.apply(next, 0, Move(0, Quiz.NEXT), rnd), "a second 'next' for the same question does nothing")
        assertEquals("1 ✓", r.score(next, 0))
    }

    private fun playAll(players: Int, pick: (Quiz.State, Int) -> Int): Quiz.State {
        var s = r.start(players, rnd)
        while (r.winners(s) == null) {
            if (s.reveal) s = r.apply(s, 0, Move(s.index, Quiz.NEXT), rnd)!!
            else for (seat in r.turn(s).sorted()) s = r.apply(s, seat, Move(s.index, pick(s, seat)), rnd)!!
        }
        assertTrue(r.turn(s).isEmpty())
        return s
    }

    @Test
    fun soloPassesWithSixAndScoresOutOfTen() {
        val all = playAll(1) { s, _ -> Quiz.rightPosition(s) }
        assertEquals(listOf(0), r.winners(all))
        assertEquals("10/10", r.score(all, 0))
        val none = playAll(1) { s, _ -> (Quiz.rightPosition(s) + 1) % 4 }
        assertEquals(emptyList(), r.winners(none))
        // Exactly 6 right passes, 5 does not.
        val six = playAll(1) { s, _ -> if (s.index < 6) Quiz.rightPosition(s) else (Quiz.rightPosition(s) + 1) % 4 }
        assertEquals(listOf(0), r.winners(six))
        val five = playAll(1) { s, _ -> if (s.index < 5) Quiz.rightPosition(s) else (Quiz.rightPosition(s) + 1) % 4 }
        assertEquals(emptyList(), r.winners(five))
    }

    @Test
    fun bestScoresWinAndTiesAreShared() {
        val right = { s: Quiz.State -> Quiz.rightPosition(s) }
        val wrong = { s: Quiz.State -> (Quiz.rightPosition(s) + 1) % 4 }
        assertEquals(listOf(1), r.winners(playAll(2) { s, seat -> if (seat == 1) right(s) else wrong(s) }))
        assertEquals(listOf(0, 2), r.winners(playAll(3) { s, seat -> if (seat != 1) right(s) else wrong(s) }))
        assertEquals(emptyList(), r.winners(playAll(2) { s, _ -> right(s) }), "everyone level: a draw")
    }

    @Test
    fun machineIsRightAboutTwoThirdsOfTheTime() {
        var right = 0
        val n = 2000
        val rr = Random(3)
        repeat(n) {
            val s = r.start(2, rr)
            if (r.ai(s, 1, rr)!!.pick == Quiz.rightPosition(s)) right++
        }
        assertTrue(right in (n * 0.58).toInt()..(n * 0.72).toInt(), "machine right $right/$n")
    }

    @Test
    fun quizIsTheFirstGame() {
        assertEquals("quiz", Games.all.first().id)
    }
}
