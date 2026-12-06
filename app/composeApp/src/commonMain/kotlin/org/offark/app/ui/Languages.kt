package org.offark.app.ui

import org.jetbrains.compose.resources.StringResource
import org.offark.app.generated.resources.Res
import org.offark.app.generated.resources.lang_en
import org.offark.app.generated.resources.lang_es
import org.offark.app.generated.resources.lang_fr
import org.offark.app.generated.resources.lang_pt

/** Name of a content/UI language, written in that language ("Español", "Français"…); English otherwise. */
fun langNameRes(code: String): StringResource = when (code) {
    "es" -> Res.string.lang_es
    "fr" -> Res.string.lang_fr
    "pt" -> Res.string.lang_pt
    else -> Res.string.lang_en
}
