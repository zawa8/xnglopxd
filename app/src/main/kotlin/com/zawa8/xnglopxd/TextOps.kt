package com.zawa8.xnglopxd

import java.util.regex.PatternSyntaxException

/**
 * Pure text helpers for the notepad (no Android / Compose dependency, so they
 * can be compiled and tested with a bare kotlinc). All offsets are plain
 * UTF-16 indices into a string whose line separator is "\n" -- EditorState
 * normalises CRLF on load and restores it on save.
 */
object TextOps {

    /** Result of a line/selection edit: new text plus the new selection. */
    data class Edit(val text: String, val selStart: Int, val selEnd: Int)

    data class LineCol(val line: Int, val col: Int) // both 1-based

    // ---------------------------------------------------------------- lines

    fun lineCount(text: String): Int = text.count { it == '\n' } + 1

    fun lineCol(text: String, offset: Int): LineCol {
        val o = offset.coerceIn(0, text.length)
        var line = 1
        var lastNl = -1
        for (i in 0 until o) {
            if (text[i] == '\n') {
                line++
                lastNl = i
            }
        }
        return LineCol(line, o - lastNl)
    }

    fun lineStart(text: String, offset: Int): Int {
        val o = offset.coerceIn(0, text.length)
        return if (o == 0) 0 else text.lastIndexOf('\n', o - 1) + 1
    }

    fun lineEnd(text: String, offset: Int): Int {
        val o = offset.coerceIn(0, text.length)
        val i = text.indexOf('\n', o)
        return if (i < 0) text.length else i
    }

    /** Start offset of the 1-based [line]; clamps to the first / last line. */
    fun offsetOfLine(text: String, line: Int): Int {
        if (line <= 1) return 0
        var current = 1
        for (i in text.indices) {
            if (text[i] == '\n') {
                current++
                if (current == line) return i + 1
            }
        }
        return lineStart(text, text.length) // past the end -> last line
    }

    fun currentLine(text: String, offset: Int): String =
        text.substring(lineStart(text, offset), lineEnd(text, offset))

    // The block of whole lines touched by the selection [s, e). A selection
    // that ends exactly at the start of a line doesn't include that line.
    private fun block(text: String, s: Int, e: Int): Pair<Int, Int> {
        val bs = lineStart(text, s)
        val effEnd = if (e > s && e > 0 && text[e - 1] == '\n') e - 1 else e
        return bs to lineEnd(text, effEnd)
    }

    fun duplicateLine(text: String, s: Int, e: Int): Edit {
        val (bs, be) = block(text, s, e)
        val blk = text.substring(bs, be)
        val shift = blk.length + 1
        return Edit(text.substring(0, be) + "\n" + blk + text.substring(be), s + shift, e + shift)
    }

    fun deleteLine(text: String, s: Int, e: Int): Edit {
        val (bs, be) = block(text, s, e)
        val result: String
        val pos: Int
        if (be < text.length) { // eat the trailing newline
            result = text.substring(0, bs) + text.substring(be + 1)
            pos = bs
        } else if (bs > 0) { // last line: eat the preceding newline instead
            result = text.substring(0, bs - 1)
            pos = lineStart(result, result.length)
        } else {
            result = ""
            pos = 0
        }
        return Edit(result, pos, pos)
    }

    fun moveLineUp(text: String, s: Int, e: Int): Edit? {
        val (bs, be) = block(text, s, e)
        if (bs == 0) return null
        val ps = lineStart(text, bs - 1)
        val prev = text.substring(ps, bs - 1)
        val blk = text.substring(bs, be)
        val shift = prev.length + 1
        return Edit(text.substring(0, ps) + blk + "\n" + prev + text.substring(be), s - shift, e - shift)
    }

    fun moveLineDown(text: String, s: Int, e: Int): Edit? {
        val (bs, be) = block(text, s, e)
        if (be >= text.length) return null
        val ne = lineEnd(text, be + 1)
        val next = text.substring(be + 1, ne)
        val blk = text.substring(bs, be)
        val shift = next.length + 1
        return Edit(text.substring(0, bs) + next + "\n" + blk + text.substring(ne), s + shift, e + shift)
    }

    fun trimTrailingSpaces(text: String): String =
        text.split("\n").joinToString("\n") { it.trimEnd(' ', '\t') }

    // ----------------------------------------------------------------- find

    private fun regexFor(query: String, matchCase: Boolean, regex: Boolean): Regex? {
        if (query.isEmpty()) return null
        return try {
            val opts = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
            Regex(if (regex) query else Regex.escape(query), opts)
        } catch (e: PatternSyntaxException) {
            null
        }
    }

    fun isValidRegex(query: String): Boolean = regexFor(query, true, true) != null || query.isEmpty()

    /** All non-empty matches in order, as inclusive ranges. */
    fun findAll(
        text: String,
        query: String,
        matchCase: Boolean,
        regex: Boolean,
        limit: Int = 100_000
    ): List<IntRange> {
        val re = regexFor(query, matchCase, regex) ?: return emptyList()
        val out = ArrayList<IntRange>()
        for (m in re.findAll(text)) {
            if (m.value.isEmpty()) continue
            out.add(m.range)
            if (out.size >= limit) break
        }
        return out
    }

    /** First match starting at or after [from], wrapping to the first one. */
    fun nextMatch(matches: List<IntRange>, from: Int): IntRange? =
        matches.firstOrNull { it.first >= from } ?: matches.firstOrNull()

    /** Last match starting before [before], wrapping to the last one. */
    fun prevMatch(matches: List<IntRange>, before: Int): IntRange? =
        matches.lastOrNull { it.first < before } ?: matches.lastOrNull()

    /** The replacement text for the match at [range] (expands $1 etc. in regex mode). */
    fun expandReplacement(
        text: String,
        range: IntRange,
        query: String,
        replacement: String,
        matchCase: Boolean,
        regex: Boolean
    ): String {
        if (!regex) return replacement
        val re = regexFor(query, matchCase, true) ?: return replacement
        val m = re.find(text, range.first)
        return if (m != null && m.range == range) expandGroups(m, replacement) else replacement
    }

    fun replaceAll(
        text: String,
        query: String,
        replacement: String,
        matchCase: Boolean,
        regex: Boolean
    ): Pair<String, Int> {
        val re = regexFor(query, matchCase, regex) ?: return text to 0
        var count = 0
        val result = try {
            re.replace(text) { m ->
                if (m.value.isEmpty()) {
                    m.value
                } else {
                    count++
                    if (regex) expandGroups(m, replacement) else replacement
                }
            }
        } catch (e: Exception) {
            return text to 0
        }
        return result to count
    }

    // $0..$9 and \$ \\ handling for regex replacements.
    private fun expandGroups(m: MatchResult, template: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < template.length) {
            val c = template[i]
            if (c == '\\' && i + 1 < template.length) {
                sb.append(template[i + 1])
                i += 2
            } else if (c == '$' && i + 1 < template.length && template[i + 1].isDigit()) {
                val g = template[i + 1] - '0'
                if (g < m.groupValues.size) sb.append(m.groupValues[g])
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}
