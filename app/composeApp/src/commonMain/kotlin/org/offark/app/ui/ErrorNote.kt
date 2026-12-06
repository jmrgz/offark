package org.offark.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.ui.NoteCard

/** String resource of the plain sentence for [kind]. */
fun errorKindText(kind: ErrorKind): StringResource = when (kind) {
    ErrorKind.NO_SPACE -> Res.string.err_kind_no_space
    ErrorKind.TOO_BIG_FOR_DRIVE -> Res.string.err_kind_too_big
    ErrorKind.DRIVE_REMOVED -> Res.string.err_kind_drive_removed
    ErrorKind.CANT_WRITE -> Res.string.err_kind_cant_write
    ErrorKind.DAMAGED -> Res.string.err_kind_damaged
    ErrorKind.NO_CONNECTION -> Res.string.err_kind_no_connection
    ErrorKind.SERVER -> Res.string.err_kind_server
    ErrorKind.OTHER -> Res.string.err_kind_other
}

/** Plain sentence for a technical error text. */
@Composable
fun plainError(detail: String?): String = stringResource(errorKindText(UserErrors.kind(detail)))

/**
 * Warning card for an error: [lead] (what failed, optional), the plain sentence for [detail]'s kind (or
 * [plain] when the caller already knows it), [after] (what to do, optional), and the technical [detail]
 * only behind "Más información".
 */
@Composable
fun ErrorNote(detail: String?, lead: String? = null, after: String? = null, plain: String? = null) {
    // "Something went wrong" adds nothing after a lead that already says what failed.
    val sentence = plain ?: if (lead != null && UserErrors.kind(detail) == ErrorKind.OTHER) null else plainError(detail)
    val text = listOfNotNull(lead, sentence, after).filter { it.isNotBlank() }.joinToString(" ")
    NoteCard(text, warning = true) { MoreInfo(detail) }
}

/** "Más información": a small expander with the technical text; nothing when there is none. */
@Composable
fun MoreInfo(detail: String?) {
    val d = UserErrors.detail(detail)
    if (d.isEmpty()) return
    var open by remember(d) { mutableStateOf(false) }
    Column {
        TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(if (open) Res.string.err_less_info else Res.string.err_more_info))
        }
        if (open) SelectionContainer {
            Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
