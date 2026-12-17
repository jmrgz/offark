package org.offark.app.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource

/*
 * Strings read from code (not from a composable). Compose's getString takes the resource cache's lock and
 * may resume on the caller's thread; stringResource() on Android blocks the main thread (runBlocking) on that
 * same cache. A getString run on the main thread could then wait for the main thread while the main thread
 * waits for it: the app froze (the sentinel guard, on an alarm). Here it always runs off the main thread.
 * Import these instead of org.jetbrains.compose.resources.getString.
 */

suspend fun getString(res: StringResource): String =
    withContext(Dispatchers.Default) { org.jetbrains.compose.resources.getString(res) }

suspend fun getString(res: StringResource, vararg args: Any): String =
    withContext(Dispatchers.Default) { org.jetbrains.compose.resources.getString(res, *args) }
