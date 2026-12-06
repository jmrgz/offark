package org.offark.app.games

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.games.ahorcado.Ahorcado
import org.offark.app.games.ahorcado.Palabras
import org.offark.app.games.cajas.Cajas
import org.offark.app.games.codigo.Codigo
import org.offark.app.games.flota.Flota

/** Hundir la flota, Puntos y cajas, Código secreto and Ahorcado (GamesTest also plays each one to the end). */
class PaperGamesTest {
    // ---------------------------------------------------------------- flota
    @Test
    fun flotaRandomFleetsFollowTheRules() {
        repeat(200) { seed -> assertTrue(Flota.valid(Flota.randomFleet(Random(seed))), "seed $seed") }
        val ok = listOf(
            Flota.Ship(0, 4), Flota.Ship(5, 3), Flota.Ship(20, 3), Flota.Ship(24, 2), Flota.Ship(27, 2),
            Flota.Ship(40, 2), Flota.Ship(43, 1), Flota.Ship(45, 1), Flota.Ship(47, 1), Flota.Ship(49, 1),
        )
        assertTrue(Flota.valid(ok))
        assertFalse(Flota.valid(ok.drop(1)), "a ship missing")
        assertFalse(Flota.valid(ok - Flota.Ship(49, 1) + Flota.Ship(58, 1)), "touching at a corner")
        assertFalse(Flota.valid(ok - Flota.Ship(49, 1) + Flota.Ship(8, 1)), "touching a side")
        assertFalse(Flota.valid(ok - Flota.Ship(0, 4) + Flota.Ship(98, 4)), "off the sea")
    }

    private fun readyBoth(): Flota.State {
        val r = Flota.rules
        val rnd = Random(5)
        var s = r.start(2, rnd)
        assertEquals(setOf(0, 1), r.turn(s), "both place at once")
        assertNull(r.apply(s, 0, Flota.Move(cell = 0), rnd), "no shots while placing")
        val before = s.fleets[0]
        s = r.apply(s, 0, Flota.Move(shuffle = true), rnd)!!
        assertTrue(Flota.valid(s.fleets[0]))
        assertTrue(before != s.fleets[0], "shuffled")
        s = r.apply(s, 0, Flota.Move(ready = true), rnd)!!
        assertEquals(setOf(1), r.turn(s))
        s = r.apply(s, 1, Flota.Move(ready = true), rnd)!!
        assertEquals(setOf(0), r.turn(s))
        return s
    }

    @Test
    fun flotaViewsHideTheOtherFleet() {
        val r = Flota.rules
        val s = readyBoth()
        assertEquals(s.fleets[0], r.view(s, 0).fleets[0], "my own fleet is shown")
        assertTrue(r.view(s, 0).fleets[1].isEmpty(), "the other one is hidden")
        assertTrue(r.view(s, 1).fleets[0].isEmpty())
        assertTrue(r.view(s, -1).fleets.all { it.isEmpty() }, "spectators see no ship")
        // Also in the JSON that travels to the other phone.
        val json = SessionViews.viewJson(Flota.def, s, 1)
        val back = SessionViews.decodeView(Flota.def, json)!!
        assertTrue(back.fleets[0].isEmpty())
    }

    @Test
    fun flotaHitsSinkAndPassTheTurn() {
        val r = Flota.rules
        val rnd = Random(9)
        var s = readyBoth()
        val target = s.fleets[1].first { it.len == 3 }
        val water = (0 until 100).first { c -> s.fleets[1].none { c in it.cells() } }
        // A hit shoots again; the ship sinks with its last cell and then shows in the view.
        for ((k, c) in target.cells().withIndex()) {
            s = r.apply(s, 0, Flota.Move(cell = c), rnd)!!
            assertEquals(setOf(0), r.turn(s), "a hit shoots again")
            if (k < 2) assertEquals(Flota.HIT, s.shots[0][c])
        }
        assertTrue(target.cells().all { s.shots[0][it] == Flota.SUNK })
        assertTrue(target in r.view(s, 0).fleets[1], "a sunk ship is shown")
        assertEquals(1, r.view(s, 0).fleets[1].size)
        // Water around it is marked and cannot be shot.
        val near = target.cells().flatMap { c ->
            listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).map { (dr, dc) -> c / 10 + dr to c % 10 + dc }
                .filter { (rr, cc) -> rr in 0..9 && cc in 0..9 }.map { (rr, cc) -> rr * 10 + cc }
        }.filter { it !in target.cells() }
        assertTrue(near.isNotEmpty() && near.all { s.shots[0][it] == Flota.NEAR })
        assertNull(r.apply(s, 0, Flota.Move(cell = near[0]), rnd))
        assertNull(r.apply(s, 0, Flota.Move(cell = target.cell), rnd), "already shot")
        // A miss passes the turn.
        if (s.shots[0][water] == '.') {
            s = r.apply(s, 0, Flota.Move(cell = water), rnd)!!
            assertEquals(Flota.MISS, s.shots[0][water])
            assertEquals(setOf(1), r.turn(s))
        }
        // Sinking everything wins.
        var w = readyBoth()
        for (sh in w.fleets[1]) for (c in sh.cells()) w = r.apply(w, 0, Flota.Move(cell = c), rnd)!!
        assertEquals(listOf(0), r.winners(w))
        assertEquals(w.fleets[1], r.view(w, 0).fleets[1], "all shown at the end")
    }

    @Test
    fun flotaMachineFinishesAShipItHit() {
        // One hit at the middle of an empty sea: the machine shoots next to it.
        val shots = ".".repeat(100).toCharArray().also { it[55] = Flota.HIT }.concatToString()
        repeat(20) { assertTrue(Flota.aim(shots, Random(it)) in listOf(45, 65, 54, 56)) }
        // Two in a row: it follows the line.
        val two = shots.toCharArray().also { it[56] = Flota.HIT }.concatToString()
        repeat(20) { assertTrue(Flota.aim(two, Random(it)) in listOf(54, 57)) }
        // Hunting with only ships of 2 or more left: one colour of the chessboard only.
        val sunkOnes = ".".repeat(100).toCharArray().also { for (c in listOf(0, 9, 90, 99)) it[c] = Flota.SUNK }.concatToString()
        assertEquals(listOf(4, 3, 3, 2, 2, 2), Flota.remaining(sunkOnes))
        repeat(20) { val c = Flota.aim(sunkOnes, Random(it))!!; assertEquals(0, (c / 10 + c % 10) % 2) }
        // Average game length against a random fleet stays well under 100 shots.
        val r = Flota.rules
        var total = 0
        repeat(10) { seed ->
            val rnd = Random(seed)
            var s = r.apply(r.apply(r.start(2, rnd), 0, Flota.Move(ready = true), rnd)!!, 1, Flota.Move(ready = true), rnd)!!
            var n = 0
            while (r.winners(s) == null) {
                s = if (0 in r.turn(s)) { n++; r.apply(s, 0, r.ai(s, 0, rnd)!!, rnd)!! }
                else s.copy(next = 0) // the other player always misses
            }
            total += n
        }
        assertTrue(total / 10 < 75, "machine shots per game: ${total / 10}")
    }

    // ---------------------------------------------------------------- puntos y cajas
    @Test
    fun cajasBoxGivesAnotherTurnAndScores() {
        val r = Cajas.rules
        val rnd = Random(1)
        var s = r.start(3, rnd)
        val sides = Cajas.sides(0)
        // Three sides by players 0, 1, 2: the turn passes each time.
        s = r.apply(s, 0, Cajas.Move(sides[0]), rnd)!!; assertEquals(setOf(1), r.turn(s))
        assertNull(r.apply(s, 1, Cajas.Move(sides[0]), rnd), "line already drawn")
        s = r.apply(s, 1, Cajas.Move(sides[1]), rnd)!!
        s = r.apply(s, 2, Cajas.Move(sides[2]), rnd)!!
        assertEquals(setOf(0), r.turn(s))
        // The machine takes the box when it can.
        assertEquals(Cajas.Move(sides[3]), r.ai(s, 0, rnd))
        s = r.apply(s, 0, Cajas.Move(sides[3]), rnd)!!
        assertEquals('0', s.boxes[0])
        assertEquals(setOf(0), r.turn(s), "a box plays again")
        assertEquals("1", r.score(s, 0))
        // One line closing two boxes at once.
        var t = r.start(2, rnd)
        val shared = Cajas.vLine(0, 1)
        val others = (Cajas.sides(0) + Cajas.sides(1)).toSet() - shared
        for (l in others) t = r.apply(t, t.next, Cajas.Move(l), rnd)!!
        val who = t.next
        t = r.apply(t, who, Cajas.Move(shared), rnd)!!
        assertEquals(2, Cajas.boxCount(t, who))
    }

    @Test
    fun cajasMachineAvoidsTheThirdSide() {
        val r = Cajas.rules
        val s = r.apply(r.start(2, Random(1)), 0, Cajas.Move(Cajas.sides(12)[0]), Random(1))!!
        val s2 = r.apply(s, 1, Cajas.Move(Cajas.sides(12)[1]), Random(1))!!
        repeat(30) {
            val m = r.ai(s2, 0, Random(it))!!
            assertTrue(m.line !in Cajas.sides(12), "gives box 12 away")
        }
    }

    @Test
    fun cajasMostBoxesWins() {
        val r = Cajas.rules
        val full = Cajas.State(lines = "1".repeat(Cajas.LINES), boxes = "0".repeat(13) + "1".repeat(12), players = 2)
        assertEquals(listOf(0), r.winners(full))
        val tie = Cajas.State(lines = "1".repeat(Cajas.LINES), boxes = "0".repeat(8) + "1".repeat(8) + "2".repeat(9), players = 4)
        assertEquals(listOf(2), r.winners(tie))
    }

    // ---------------------------------------------------------------- código secreto
    @Test
    fun codigoFeedback() {
        assertEquals(2 to 2, Codigo.feedback("0011", "0101"), "AABB vs ABAB")
        assertEquals(4 to 0, Codigo.feedback("1234", "1234"))
        assertEquals(0 to 4, Codigo.feedback("1234", "4321"))
        assertEquals(0 to 0, Codigo.feedback("0000", "1111"))
        assertEquals(1 to 0, Codigo.feedback("0000", "0111"), "one A in place, no extra whites")
        assertEquals(0 to 1, Codigo.feedback("0111", "2220"))
        assertEquals(1 to 1, Codigo.feedback("0123", "0011"))
    }

    @Test
    fun codigoSoloAndHiddenCode() {
        val r = Codigo.rules
        val rnd = Random(3)
        var s = r.start(1, rnd)
        assertTrue(Codigo.isCode(s.codes[0]))
        assertEquals(Codigo.HIDDEN, r.view(s, 0).codes[0], "the code is hidden while playing")
        assertNull(r.apply(s, 0, Codigo.Move("0067"), rnd), "6 colours only")
        s = r.apply(s, 0, Codigo.Move(s.codes[0]), rnd)!!
        assertEquals(listOf(0), r.winners(s))
        assertEquals(s.codes[0], r.view(s, 0).codes[0], "shown at the end")
        // Ten misses lose.
        var t = Codigo.State(1, codes = listOf("5555"), tries = listOf(emptyList()))
        repeat(Codigo.TRIES) {
            assertNull(r.winners(t))
            t = r.apply(t, 0, Codigo.Move("0000"), rnd)!!
        }
        assertEquals(emptyList(), r.winners(t))
    }

    @Test
    fun codigoTwoPlayersFewerTriesWins() {
        val r = Codigo.rules
        val rnd = Random(5)
        var s = r.start(2, rnd)
        assertEquals(setOf(0, 1), r.turn(s), "both make a code")
        s = r.apply(s, 0, Codigo.Move("0011"), rnd)!! // for seat 1
        assertEquals(setOf(1), r.turn(s))
        s = r.apply(s, 1, Codigo.Move("2345"), rnd)!! // for seat 0
        assertEquals("0011", r.view(s, 0).codes[1], "I see the code I made")
        assertEquals(Codigo.HIDDEN, r.view(s, 0).codes[0], "not the one I must break")
        assertEquals(Codigo.HIDDEN, r.view(s, 1).codes[1])
        assertTrue(r.view(s, -1).codes.all { it == Codigo.HIDDEN })
        assertEquals(setOf(0), r.turn(s))
        s = r.apply(s, 0, Codigo.Move("0000"), rnd)!!
        assertEquals(setOf(1), r.turn(s), "turns alternate")
        s = r.apply(s, 1, Codigo.Move("0011"), rnd)!! // seat 1 breaks it in 1, seat 0 already missed once
        assertEquals(listOf(1), r.winners(s))
        assertTrue(r.turn(s).isEmpty())
        // Same number of tries: a draw.
        var d = r.start(2, rnd)
        d = r.apply(r.apply(d, 0, Codigo.Move("0011"), rnd)!!, 1, Codigo.Move("2345"), rnd)!!
        d = r.apply(d, 0, Codigo.Move("2345"), rnd)!!
        assertNull(r.winners(d), "seat 1 still has its try")
        d = r.apply(d, 1, Codigo.Move("0011"), rnd)!!
        assertEquals(emptyList(), r.winners(d))
    }

    @Test
    fun codigoMachineBreaksTheCode() {
        val r = Codigo.rules
        var solved = 0
        repeat(20) { seed ->
            val rnd = Random(seed)
            var s = r.start(1, rnd)
            while (r.winners(s) == null) s = r.apply(s, 0, r.ai(s, 0, rnd)!!, rnd)!!
            if (r.winners(s) == listOf(0)) solved++
        }
        assertTrue(solved >= 19, "consistent guesses break almost every code in 10 tries ($solved/20)")
    }

    // ---------------------------------------------------------------- ahorcado
    @Test
    fun ahorcadoNormalisesLetters() {
        assertEquals('A', Ahorcado.norm('á'))
        assertEquals('A', Ahorcado.norm('Ã'))
        assertEquals('E', Ahorcado.norm('è'))
        assertEquals('U', Ahorcado.norm('Ü'))
        assertEquals('I', Ahorcado.norm('Î'))
        assertEquals('Ñ', Ahorcado.norm('ñ'), "ñ is its own letter")
        assertEquals('Ç', Ahorcado.norm('ç'), "ç is its own letter")
        assertTrue('Ñ' in Ahorcado.alphabet("es") && 'Ç' !in Ahorcado.alphabet("es"))
        assertTrue('Ç' in Ahorcado.alphabet("fr") && 'Ç' in Ahorcado.alphabet("pt") && 'Ñ' !in Ahorcado.alphabet("pt"))
        assertEquals(26, Ahorcado.alphabet("en").size)
    }

    @Test
    fun ahorcadoWordListsIn4Languages() {
        for (lang in Palabras.LANGS) {
            val cats = Palabras.of(lang)
            assertEquals(Palabras.CATEGORIES, cats.size, lang)
            val all = cats.flatten()
            assertTrue(all.size >= 100, "$lang: ${all.size} words")
            assertTrue(cats.all { it.isNotEmpty() }, lang)
            assertEquals(all.size, all.toSet().size, "$lang: repeated ${all.groupBy { it }.filter { it.value.size > 1 }.keys}")
            val abc = Ahorcado.alphabet(lang)
            for (w in all) {
                assertTrue(w.length in 2..12, "$lang: $w")
                assertTrue(w.all { Ahorcado.norm(it) in abc }, "$lang: $w has a letter not on the keyboard")
            }
        }
    }

    private fun withWord(word: String, players: Int, lang: String = "es") =
        Ahorcado.State(players = players, lang = lang, word = word, scores = List(players) { 0 })

    @Test
    fun ahorcadoWinAndLose() {
        val r = Ahorcado.rules
        val rnd = Random(1)
        // The first move sets the language and draws a word from that list.
        val started = r.apply(r.start(1, rnd), 0, Ahorcado.Move(lang = "fr"), rnd)!!
        assertEquals("fr", started.lang)
        assertTrue(started.word in Palabras.FR.flatten())
        assertTrue(r.view(started, 0).word.all { it == Ahorcado.MASK }, "the word is hidden")
        // "Á" in the word matches the key A.
        var s = withWord("ÁGUILA", 1)
        for (l in "AGUIL") s = r.apply(s, 0, Ahorcado.Move(letter = "$l"), rnd)!!
        assertEquals(listOf(0), r.winners(s))
        assertEquals(0, s.wrong)
        // Ñ is not N.
        var n = withWord("CASTAÑA", 1)
        n = r.apply(n, 0, Ahorcado.Move(letter = "N"), rnd)!!
        assertEquals(1, n.wrong)
        assertEquals("_______", r.view(n, 0).word)
        assertNull(r.apply(n, 0, Ahorcado.Move(letter = "N"), rnd), "already tried")
        assertNull(r.apply(n, 0, Ahorcado.Move(letter = "Ç"), rnd), "not on the Spanish keyboard")
        // Seven wrong letters lose.
        var l = withWord("SOL", 1)
        for (c in "ABCDEFG") l = r.apply(l, 0, Ahorcado.Move(letter = "$c"), rnd)!!
        assertEquals(7, l.wrong)
        assertEquals(emptyList(), r.winners(l))
        assertEquals("SOL", r.view(l, 0).word, "shown at the end")
    }

    @Test
    fun ahorcadoTurnsScoresAndBonus() {
        val r = Ahorcado.rules
        val rnd = Random(2)
        var s = withWord("LOBO", 2)
        s = r.apply(s, 0, Ahorcado.Move(letter = "O"), rnd)!!
        assertEquals(listOf(2, 0), s.scores, "one point per letter shown")
        assertEquals(setOf(0), r.turn(s), "a right letter keeps the turn")
        s = r.apply(s, 0, Ahorcado.Move(letter = "Z"), rnd)!!
        assertEquals(setOf(1), r.turn(s), "a wrong one passes it")
        s = r.apply(s, 1, Ahorcado.Move(letter = "L"), rnd)!!
        s = r.apply(s, 1, Ahorcado.Move(letter = "B"), rnd)!!
        assertEquals(listOf(2, 2 + Ahorcado.BONUS), s.scores, "completing the word earns the bonus")
        assertEquals(listOf(1), r.winners(s))
    }

    @Test
    fun ahorcadoMachineOnlyUsesWhatItSees() {
        val r = Ahorcado.rules
        // Its move is the same whatever the hidden letters are (same pattern, same guesses).
        val a = withWord("LOBO", 2).copy(guessed = "O", next = 1)
        val b = withWord("TOMO", 2).copy(guessed = "O", next = 1)
        repeat(10) { assertEquals(r.ai(a, 1, Random(it)), r.ai(b, 1, Random(it))) }
    }
}
