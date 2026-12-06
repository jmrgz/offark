package org.offark.app.games

import org.offark.app.games.ahorcado.Ahorcado
import org.offark.app.games.buscaminas.Buscaminas
import org.offark.app.games.cajas.Cajas
import org.offark.app.games.codigo.Codigo
import org.offark.app.games.flota.Flota
import org.offark.app.games.parejas.Parejas
import org.offark.app.games.puzle15.Puzle15
import org.offark.app.games.solitario.Solitario
import org.offark.app.games.sudoku.Sudoku
import org.offark.app.games.brisca.Brisca
import org.offark.app.games.cinquillo.Cinquillo
import org.offark.app.games.escoba.Escoba
import org.offark.app.games.sieteymedia.SieteYMedia
import org.offark.app.games.corazones.Corazones
import org.offark.app.games.ocholoco.OchoLoco
import org.offark.app.games.pesca.Pesca
import org.offark.app.games.picas.Picas
import org.offark.app.games.veintiuno.Veintiuno
import org.offark.app.games.cartablanca.CartaBlanca
import org.offark.app.games.ajedrez.Chess
import org.offark.app.games.cuatroenlinea.FourInRow
import org.offark.app.games.damas.Draughts
import org.offark.app.games.quiz.Quiz
import org.offark.app.games.tictactoe.TicTacToe
import org.offark.app.games.domino.Domino
import org.offark.app.games.cincodados.CincoDados
import org.offark.app.games.oca.Oca
import org.offark.app.games.parchis.Parchis
import org.jetbrains.compose.resources.StringResource
import org.offark.app.generated.resources.Res
import org.offark.app.generated.resources.games_section_board
import org.offark.app.generated.resources.games_section_cards
import org.offark.app.generated.resources.games_section_dice
import org.offark.app.generated.resources.games_section_paper
import org.offark.app.generated.resources.games_section_quiz
import org.offark.app.generated.resources.games_section_solo

/**
 * Every game in the Games tool (docs/JUEGOS.md). To add one: a file with its Rules, a machine player
 * and a board (see tictactoe/TicTacToe.kt), its strings in composeResources/values-xx/game_<id>.xml and
 * one line here. GamesTest checks every game with random play.
 */
object Games {
    val all: List<GameDef<*, *>> by lazy {
        listOf(
            Quiz.def,
            TicTacToe.def,
            Parejas.def,
            Sudoku.def,
            Buscaminas.def,
            Solitario.def,
            Puzle15.def,
            Brisca.def,
            Escoba.def,
            Cinquillo.def,
            SieteYMedia.def,
            // French deck
            Corazones.def,
            Picas.def,
            OchoLoco.def,
            Pesca.def,
            Veintiuno.def,
            CartaBlanca.def,
            Chess.def,
            Draughts.def,
            FourInRow.def,
            Flota.def,
            Cajas.def,
            Codigo.def,
            Ahorcado.def,
            Domino.def,
            CincoDados.def,
            Oca.def,
            Parchis.def,
        )
    }

    fun byId(id: String): GameDef<*, *>? = all.firstOrNull { it.id == id }

    /** The sections of the hub, in order. Every game is in exactly one (GamesTest checks it). */
    enum class Section(val title: StringResource) {
        QUIZ(Res.string.games_section_quiz),
        CARDS(Res.string.games_section_cards),
        BOARD(Res.string.games_section_board),
        DICE(Res.string.games_section_dice),
        PAPER(Res.string.games_section_paper),
        SOLO(Res.string.games_section_solo),
    }

    private val sectionOf: Map<String, Section> = mapOf(
        "quiz" to Section.QUIZ,
        "parejas" to Section.CARDS,
        "brisca" to Section.CARDS,
        "escoba" to Section.CARDS,
        "cinquillo" to Section.CARDS,
        "siete-y-media" to Section.CARDS,
        "corazones" to Section.CARDS,
        "picas" to Section.CARDS,
        "ocho-loco" to Section.CARDS,
        "pesca" to Section.CARDS,
        "veintiuno" to Section.CARDS,
        "ajedrez" to Section.BOARD,
        "damas" to Section.BOARD,
        "cuatro-en-linea" to Section.BOARD,
        "oca" to Section.BOARD,
        "parchis" to Section.BOARD,
        "domino" to Section.DICE,
        "cinco-dados" to Section.DICE,
        "tres-en-raya" to Section.PAPER,
        "ahorcado" to Section.PAPER,
        "puntos-y-cajas" to Section.PAPER,
        "codigo-secreto" to Section.PAPER,
        "hundir-la-flota" to Section.PAPER,
    )

    /** A game's section: one-player games go to [Section.SOLO]; a game not listed falls under board games. */
    fun section(g: GameDef<*, *>): Section = if (g.solo) Section.SOLO else sectionOf[g.id] ?: Section.BOARD

    /** The hub: each section with its games, in the order of [all]; empty sections left out. */
    fun bySection(): List<Pair<Section, List<GameDef<*, *>>>> =
        Section.entries.map { s -> s to all.filter { section(it) == s } }.filter { it.second.isNotEmpty() }
}
