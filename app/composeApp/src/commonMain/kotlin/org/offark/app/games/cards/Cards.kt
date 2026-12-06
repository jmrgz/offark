package org.offark.app.games.cards

import kotlin.random.Random
import kotlinx.serialization.Serializable

/**
 * One card of the Spanish deck (baraja española, 40 cards). [s] is the suit ([OROS], [COPAS], [ESPADAS],
 * [BASTOS]) and [r] the rank: 1–7, 10 sota, 11 caballo, 12 rey. Rank 0 is a face-down card: views send it in
 * place of the cards a seat may not see, so hidden cards never leave the phone that holds the game.
 */
@Serializable
data class Card(val s: Int, val r: Int) {
    val hidden: Boolean get() = r == 0
    val figure: Boolean get() = r >= 10
    /** Position 0..9 in the suit (1–7, sota, caballo, rey), for games that build sequences. */
    val order: Int get() = Deck.RANKS.indexOf(r)

    companion object {
        val BACK = Card(0, 0)
    }
}

const val OROS = 0
const val COPAS = 1
const val ESPADAS = 2
const val BASTOS = 3

object Deck {
    val RANKS = listOf(1, 2, 3, 4, 5, 6, 7, 10, 11, 12)
    val SUITS = listOf(OROS, COPAS, ESPADAS, BASTOS)

    /** The 40 cards, in order. */
    fun full(): List<Card> = SUITS.flatMap { s -> RANKS.map { Card(s, it) } }

    /** A shuffled deck, deterministic for the given [rnd] (the rules must be). */
    fun shuffled(rnd: Random): List<Card> = full().shuffled(rnd)
}

/** The same number of face-down cards: what a seat sees of a hand or a pile it may not look at. */
fun List<Card>.masked(): List<Card> = List(size) { Card.BACK }
