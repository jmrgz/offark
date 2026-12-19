package org.offark.app.zim

/**
 * A library with a front page per language ("es/index.html", "en/index.html"… like the plants guides, tools/plantas)
 * opens at the reader's language instead of the generic library home, whose A–Z index mixes the four languages
 * (owner, 19 dec 2026). Falls back to English; null when the library has no such pages.
 */
object ZimLanguageHome {
    fun pick(lang: String, exists: (String) -> Boolean): String? =
        listOf(lang, "en").distinct().map { "$it/index.html" }.firstOrNull(exists)

    fun of(book: ZimBook, lang: String): String? =
        pick(lang) { path -> runCatching { book.file.find(book.file.articleNamespace, path) != null }.getOrDefault(false) }
}
