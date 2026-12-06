package org.offark.app.games.french

import kotlin.random.Random
import kotlinx.serialization.Serializable

/**
 * One card of the international French deck (52 cards, no jokers). [s] is the suit ([SPADES], [HEARTS],
 * [DIAMONDS], [CLUBS]) and [r] the rank 1–13 (1 = ace, 11 jack, 12 queen, 13 king). Rank 0 is a face-down
 * card: views send it in place of the cards a seat may not see, so hidden cards never leave the phone that
 * holds the game (same idea as the Spanish deck in cards/Cards.kt).
 */
@Serializable
data class FCard(val s: Int, val r: Int) {
    val hidden: Boolean get() = r == 0
    val red: Boolean get() = s == HEARTS || s == DIAMONDS
    /** Strength in trick games, ace high: 2..14. */
    val high: Int get() = if (r == 1) 14 else r

    companion object {
        val BACK = FCard(0, 0)
    }
}

const val SPADES = 0
const val HEARTS = 1
const val DIAMONDS = 2
const val CLUBS = 3

object FrenchDeck {
    val SUITS = listOf(SPADES, HEARTS, DIAMONDS, CLUBS)
    val RANKS = (1..13).toList()

    /** The 52 cards, in order. */
    fun full(): List<FCard> = SUITS.flatMap { s -> RANKS.map { FCard(s, it) } }

    /** A shuffled deck, deterministic for the given [rnd] (the rules must be). */
    fun shuffled(rnd: Random): List<FCard> = full().shuffled(rnd)

    /** Deal [cards] each to [n] seats, one at a time round the table; returns the hands and what is left. */
    fun deal(deck: List<FCard>, n: Int, cards: Int): Pair<List<List<FCard>>, List<FCard>> {
        val hands = (0 until n).map { p -> (0 until cards).map { k -> deck[k * n + p] } }
        return hands to deck.drop(n * cards)
    }

    /** Hand order for the screen: by suit (♠ ♥ ♣ ♦, colours alternating), then by rank, ace high if [aceHigh]. */
    fun sorted(cards: List<FCard>, aceHigh: Boolean = true): List<FCard> {
        val suitOrder = listOf(SPADES, HEARTS, CLUBS, DIAMONDS)
        return cards.sortedWith(compareBy({ suitOrder.indexOf(it.s) }, { if (aceHigh) it.high else it.r }))
    }
}

/** The same number of face-down cards: what a seat sees of a hand or a pile it may not look at. */
fun List<FCard>.maskedF(): List<FCard> = List(size) { FCard.BACK }

/** Trick games (hearts, spades): who takes a trick. */
object Tricks {
    /** Index in [trick] of the winning card: the highest [trump] if any was played, else the highest of the suit led. */
    fun winningIndex(trick: List<FCard>, trump: Int? = null): Int {
        var best = 0
        for (i in 1 until trick.size) {
            val a = trick[i]
            val b = trick[best]
            val beats = when {
                a.s == b.s -> a.high > b.high
                trump != null && a.s == trump -> true
                else -> false
            }
            if (beats) best = i
        }
        return best
    }

    /** Cards of [hand] that may follow [trick]: the suit led if the hand has it, else anything. */
    fun following(hand: List<FCard>, trick: List<FCard>): List<FCard> {
        val led = trick.firstOrNull()?.s ?: return hand
        return hand.filter { it.s == led }.ifEmpty { hand }
    }
}
