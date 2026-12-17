package app.studyworkspace.core.search

import app.studyworkspace.core.model.Anchor
import app.studyworkspace.core.model.Passage
import kotlin.math.ln

/**
 * Splits one page of extracted text into passages, one per paragraph, each with its
 * anchor. Very long paragraphs are cut at sentence ends so a passage stays small enough
 * to send several to a small model.
 */
object Chunker {
    private val paragraphBreak = Regex("\\n\\s*\\n")
    private val sentenceEnd = Regex("(?<=[.!?。！？])\\s*")

    fun pageToPassages(
        sourceId: String,
        page: Int,
        pageText: String,
        language: String,
        maxChars: Int = 900,
    ): List<Passage> {
        val out = mutableListOf<Passage>()
        var cursor = 0
        for (raw in pageText.split(paragraphBreak)) {
            val start = pageText.indexOf(raw, cursor).coerceAtLeast(cursor)
            cursor = start + raw.length
            val text = raw.trim()
            if (text.isEmpty()) continue
            val trimmedStart = start + raw.indexOf(text)
            for ((offset, piece) in splitLong(text, maxChars)) {
                val s = trimmedStart + offset
                out += Passage(
                    id = "$sourceId:p$page:${out.size + 1}",
                    sourceId = sourceId,
                    anchor = Anchor(sourceId, page, s, s + piece.length),
                    text = piece,
                    language = language,
                )
            }
        }
        return out
    }

    private fun splitLong(text: String, maxChars: Int): List<Pair<Int, String>> {
        if (text.length <= maxChars) return listOf(0 to text)
        val parts = mutableListOf<Pair<Int, String>>()
        var start = 0
        var lastCut = 0
        for (m in sentenceEnd.findAll(text)) {
            val end = m.range.first
            if (end - start > maxChars && lastCut > start) {
                parts += start to text.substring(start, lastCut).trim()
                start = lastCut
            }
            lastCut = m.range.last + 1
        }
        if (start < text.length) parts += start to text.substring(start).trim()
        return parts.filter { it.second.isNotEmpty() }
    }
}

/**
 * Keyword search over passages with BM25 ranking. Latin text is split into lowercase words;
 * Chinese, Japanese and Korean text into overlapping character pairs, which needs no
 * dictionary. Meaning-based search is an open decision and will sit beside this, not replace it.
 */
class KeywordIndex(passages: List<Passage>, private val k1: Double = 1.2, private val b: Double = 0.75) {
    private val docs = passages
    private val termFreqs: List<Map<String, Int>> = passages.map { tokenize(it.text).groupingBy { t -> t }.eachCount() }
    private val lengths = termFreqs.map { it.values.sum().toDouble() }
    private val avgLength = if (lengths.isEmpty()) 0.0 else lengths.average()
    private val docFreq: Map<String, Int> = buildMap {
        for (tf in termFreqs) for (t in tf.keys) put(t, (get(t) ?: 0) + 1)
    }

    data class Hit(val passage: Passage, val score: Double)

    fun search(query: String, limit: Int = 6): List<Hit> {
        val terms = tokenize(query).distinct()
        if (terms.isEmpty()) return emptyList()
        val n = docs.size.toDouble()
        return docs.indices.mapNotNull { i ->
            var score = 0.0
            for (t in terms) {
                val f = termFreqs[i][t] ?: continue
                val df = docFreq[t] ?: continue
                val idf = ln(1 + (n - df + 0.5) / (df + 0.5))
                score += idf * (f * (k1 + 1)) / (f + k1 * (1 - b + b * lengths[i] / avgLength))
            }
            if (score > 0) Hit(docs[i], score) else null
        }.sortedByDescending { it.score }.take(limit)
    }

    companion object {
        private val word = Regex("[\\p{L}\\p{N}]+")

        private fun isCjk(c: Char): Boolean {
            val block = Character.UnicodeBlock.of(c)
            return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
                block == Character.UnicodeBlock.HIRAGANA ||
                block == Character.UnicodeBlock.KATAKANA ||
                block == Character.UnicodeBlock.HANGUL_SYLLABLES
        }

        fun tokenize(text: String): List<String> {
            val out = mutableListOf<String>()
            for (m in word.findAll(text.lowercase())) {
                val w = m.value
                if (w.any(::isCjk)) {
                    // Runs of CJK characters become overlapping pairs; a lone character stays whole.
                    val run = StringBuilder()
                    fun flushRun() {
                        if (run.length == 1) out += run.toString()
                        for (i in 0 until run.length - 1) out += run.substring(i, i + 2)
                        run.clear()
                    }
                    val latin = StringBuilder()
                    for (c in w) {
                        if (isCjk(c)) {
                            if (latin.isNotEmpty()) { out += latin.toString(); latin.clear() }
                            run.append(c)
                        } else {
                            flushRun()
                            latin.append(c)
                        }
                    }
                    flushRun()
                    if (latin.isNotEmpty()) out += latin.toString()
                } else if (w.length > 1 || w.first().isDigit()) {
                    out += w
                }
            }
            return out
        }
    }
}
