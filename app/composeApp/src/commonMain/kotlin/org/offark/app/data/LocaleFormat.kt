package org.offark.app.data

/** Languages that write 2,5 (decimal comma) and 17/11/2026 (day first). */
private val COMMA_DAY_FIRST = setOf("es", "fr", "pt")

/** True for languages that write a decimal comma ("2,5 L"): es, fr, pt. */
fun usesDecimalComma(lang: String): Boolean = lang in COMMA_DAY_FIRST

/** "2.5" -> "2,5" in languages with a decimal comma. */
fun localDecimal(s: String, lang: String): String = if (usesDecimalComma(lang)) s.replace('.', ',') else s

/** True for languages that write dates day first ("17/11/2026"). */
fun dayFirstDates(lang: String): Boolean = lang in COMMA_DAY_FIRST

/** Thousands separator: "12.500" (es, pt), "12 500" (fr, narrow no-break space), "12,500" (en and others). */
fun thousandsSeparator(lang: String): String = when (lang) { "es", "pt" -> "."; "fr" -> " "; else -> "," }
