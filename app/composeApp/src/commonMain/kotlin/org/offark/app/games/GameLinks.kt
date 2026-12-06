package org.offark.app.games

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Opens an app link from a game board ("guide:agua-potabilizar", "tool:…"), like the other tools'
 * `onLink`. Provided by the tools screen; null where nothing can be opened (then boards hide the link).
 */
val LocalGameLink = staticCompositionLocalOf<((String) -> Unit)?> { null }
