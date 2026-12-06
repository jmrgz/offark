package org.offark.app.games

/** [seat] is the one this phone shows: boards call it "you" and use the second-person messages. */
fun Board<*, *>.isYou(seat: Int): Boolean = seat >= 0 && seat == me

/**
 * [you] (the "games_you" string) for [isYou], else the seat's name. Boards use it instead of the seat's
 * name: the player's own seat is named after the phone ("OffArk"), which reads wrong on their own screen.
 */
fun Board<*, *>.seatName(seat: Int, you: String): String = if (isYou(seat)) you else seats.getOrNull(seat)?.name ?: "?"
