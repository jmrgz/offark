package org.offark.app.tools.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.offark.app.data.AppSettings
import org.offark.app.tools.algo.Coords

/*
 * Small shared pieces of the tools pack (F30-F34): localised numbers, number fields, choice chips.
 */

/** [v] with [decimals] decimals, decimal comma in Spanish. */
fun num(v: Double, decimals: Int = 0): String {
    if (v.isNaN() || v.isInfinite()) return "—"
    val s = Coords.fixed(v, decimals)
    return org.offark.app.data.localDecimal(s, AppSettings.effectiveLanguage)
}

/** Percent-encodes [s] (UTF-8) for a `tool:` link parameter. */
fun urlEncode(s: String): String = buildString {
    for (b in s.encodeToByteArray()) {
        val c = b.toInt() and 0xFF
        if (c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code || c == '-'.code || c == '_'.code || c == '.'.code) append(c.toChar())
        else append('%').append(c.toString(16).uppercase().padStart(2, '0'))
    }
}

/** Number typed by the user (comma or dot), or null. */
fun parseNum(text: String): Double? = Coords.parseNumber(text)

/** Text field that only accepts a (signed) decimal number. */
@Composable
fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, signed: Boolean = false, supporting: String? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' || it == ',' || (signed && it == '-') }.take(10)) },
        singleLine = true,
        label = { Text(label) },
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Row of single-choice chips (wraps on narrow screens / large fonts). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, label) ->
            FilterChip(
                selected = v == selected, onClick = { onSelect(v) },
                label = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

/** Big result line (value) with an optional smaller caption on the same baseline. */
@Composable
fun BigValue(value: String, caption: String? = null) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(value, fontSize = 44.sp, fontWeight = FontWeight.Bold, lineHeight = 48.sp)
        if (caption != null) Text(caption, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)
