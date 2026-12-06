package org.offark.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.painterResource
import androidx.compose.material3.Icon
import org.offark.app.generated.resources.ic_calculator
import org.offark.app.generated.resources.Res
import org.offark.app.generated.resources.calculator_error
import org.offark.app.generated.resources.calculator_soon
import org.offark.app.generated.resources.calculator_title
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round

@Serializable
data class CalcInput(
    val key: String,
    val label: String = key,
    val default: Double = 0.0,
    val min: Double? = null,
    val max: Double? = null,
    val step: Double = 1.0,
    val hint: String? = null,
)

@Serializable
data class CalcOutput(val key: String = "result", val label: String = "", val round: String? = null, val unit: String = "", val decimals: Int? = null)

@Serializable
data class CalcSpec(
    val id: String = "",
    val inputs: List<CalcInput> = emptyList(),
    val constants: Map<String, Double> = emptyMap(),
    val formula: String = "",
    val output: CalcOutput = CalcOutput(),
)

private val calcJson = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

/**
 * Arithmetic-only evaluator: numbers, variables, + - * / %, parentheses, unary minus,
 * and min/max/ceil/floor/round(x). No code execution.
 */
class FormulaEvaluator(private val src: String, private val vars: Map<String, Double>) {
    private var pos = 0

    fun evaluate(): Double {
        val v = expr()
        skipWs()
        require(pos == src.length) { "Unexpected '${src.substring(pos)}'" }
        return v
    }

    private fun skipWs() { while (pos < src.length && src[pos].isWhitespace()) pos++ }
    private fun peek(): Char? { skipWs(); return src.getOrNull(pos) }

    private fun expr(): Double {
        var v = term()
        while (true) when (peek()) {
            '+' -> { pos++; v += term() }
            '-' -> { pos++; v -= term() }
            else -> return v
        }
    }

    private fun term(): Double {
        var v = unary()
        while (true) when (peek()) {
            '*' -> { pos++; v *= unary() }
            '/' -> { pos++; v /= unary() }
            '%' -> { pos++; v %= unary() }
            else -> return v
        }
    }

    private fun unary(): Double = when (peek()) {
        '-' -> { pos++; -unary() }
        '+' -> { pos++; unary() }
        else -> primary()
    }

    private fun primary(): Double {
        val c = peek() ?: error("Unexpected end")
        if (c == '(') {
            pos++
            val v = expr()
            require(peek() == ')') { "Missing )" }
            pos++
            return v
        }
        if (c.isDigit() || c == '.') {
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
            return src.substring(start, pos).toDouble()
        }
        if (c.isLetter() || c == '_') {
            val start = pos
            while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
            val name = src.substring(start, pos)
            if (peek() == '(') {
                pos++
                val args = mutableListOf(expr())
                while (peek() == ',') { pos++; args += expr() }
                require(peek() == ')') { "Missing )" }
                pos++
                return when (name) {
                    "min" -> args.min()
                    "max" -> args.max()
                    "ceil" -> ceil(args[0])
                    "floor" -> floor(args[0])
                    "round" -> round(args[0])
                    else -> error("Unknown function $name")
                }
            }
            return vars[name] ?: error("Unknown variable $name")
        }
        error("Unexpected '$c'")
    }
}

fun formatNumber(v: Double, decimals: Int = 2): String {
    if (v.isNaN() || v.isInfinite()) return "—"
    if (v == floor(v) && kotlin.math.abs(v) < 1e15) return v.toLong().toString()
    var factor = 1.0
    repeat(decimals) { factor *= 10 }
    val r = round(v * factor) / factor
    return r.toString().trimEnd('0').trimEnd('.')
}

@Composable
fun CalculatorCard(json: String, modifier: Modifier = Modifier) {
    val spec = remember(json) { runCatching { calcJson.decodeFromString<CalcSpec>(json) }.getOrNull() }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_calculator), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.calculator_title), style = MaterialTheme.typography.titleMedium)
            }
            if (spec == null || spec.inputs.isEmpty() || spec.formula.isBlank()) {
                Text(stringResource(Res.string.calculator_soon))
                return@Column
            }
            val values = remember(json) { mutableStateMapOf<String, String>().apply { spec.inputs.forEach { put(it.key, formatNumber(it.default)) } } }
            spec.inputs.forEach { input ->
                CalcInputRow(input, values[input.key] ?: "") { values[input.key] = it }
            }
            val result = runCatching {
                val vars = HashMap<String, Double>(spec.constants)
                spec.inputs.forEach { inp ->
                    val v = values[inp.key]?.replace(',', '.')?.toDoubleOrNull() ?: error("empty")
                    vars[inp.key] = v.coerceIn(inp.min ?: -Double.MAX_VALUE, inp.max ?: Double.MAX_VALUE)
                }
                val raw = FormulaEvaluator(spec.formula, vars).evaluate()
                when (spec.output.round) {
                    "up" -> ceil(raw)
                    "down" -> floor(raw)
                    "nearest", "round" -> round(raw)
                    else -> raw
                }
            }.getOrNull()
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(spec.output.label, style = MaterialTheme.typography.labelLarge)
                    Text(
                        if (result == null) stringResource(Res.string.calculator_error)
                        else formatNumber(result, spec.output.decimals ?: 2) + if (spec.output.unit.isNotEmpty()) " ${spec.output.unit}" else "",
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CalcInputRow(input: CalcInput, value: String, onChange: (String) -> Unit) {
    fun bump(delta: Double) {
        val cur = value.replace(',', '.').toDoubleOrNull() ?: input.default
        val next = (cur + delta).coerceIn(input.min ?: -Double.MAX_VALUE, input.max ?: Double.MAX_VALUE)
        onChange(formatNumber(next))
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = value,
                onValueChange = { onChange(it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' || ch == '-' }) },
                label = { Text(input.label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(onClick = { bump(-input.step) }, modifier = Modifier.size(52.dp)) {
                Text("−", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(6.dp))
            FilledIconButton(onClick = { bump(input.step) }, modifier = Modifier.size(52.dp)) {
                Text("+", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        input.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 4.dp, top = 2.dp)) }
    }
}
