package com.myreader.app.parser

import com.myreader.app.model.SmartFilterConfig
import com.myreader.app.model.SpeechLanguage
import com.myreader.app.model.TableMathMode

object HeadingDetector {
    private val referencePatterns = listOf(
        Regex("^\\s*(참고\\s*문헌|참\\s*고\\s*문\\s*헌|references|bibliography|works\\s+cited)\\s*$", RegexOption.IGNORE_CASE),
        Regex("^\\s*[ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩIVX0-9]+\\.?\\s*(참고\\s*문헌|references|bibliography)\\s*$", RegexOption.IGNORE_CASE)
    )

    private val level1Patterns = listOf(
        Regex("^\\s*[ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩ]+\\.\\s+.{2,60}$"),
        Regex("^\\s*[IVX]+\\.\\s+.{2,60}$"),
        Regex("^\\s*제\\s*\\d+\\s*[장절]\\s+.{2,60}$"),
        Regex("^\\s*\\d+\\.\\s+[가-힣A-Za-z].{1,55}$"),
        Regex("^\\s*(초록|국문\\s*초록|영문\\s*초록|요약|abstract|introduction|methods?|methodology|results?|discussion|conclusion|acknowledgements?|references|참고\\s*문헌)\\s*$", RegexOption.IGNORE_CASE)
    )

    private val level2Patterns = listOf(
        Regex("^\\s*\\d+\\.\\d+\\.?\\s+.{2,60}$"),
        Regex("^\\s*[가나다라마바사아자차카타파하]\\.\\s+.{2,60}$")
    )

    fun isReferenceHeading(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length > 40) return false
        return referencePatterns.any { it.matches(trimmed) }
    }

    fun detectHeadingLevel(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.length < 2 || trimmed.length > 75) return 0
        if (Regex("[.?!。？！]$").containsMatchIn(trimmed)) return 0
        if (Regex("^다\\.\\s+").containsMatchIn(trimmed)) return 0
        if (level2Patterns.any { it.matches(trimmed) }) return 2
        if (level1Patterns.any { it.matches(trimmed) }) return 1
        return 0
    }
}

/**
 * 한국어·영어 학술 논문 전용 스마트 텍스트 전처리기 및 언어 판별기.
 * - 한자 병기 자동 생략: 자유주의(自由主義) -> 자유주의
 * - 내주 인용 선택 생략: (홍길동, 2023: 45), [12, 13], (Smith et al., 2021)
 * - 학술 약어·기호 자연 발음 변환: p. 12 -> 12쪽, et al. -> 등, URL 축약
 * - 사용자 커스텀 발음 사전 적용
 */
object SmartTextProcessor {

    // 순수 한자(+구분자)만 들어있는 괄호: (自由主義), （韓國·日本）
    private val pureHanjaParenRegex = Regex("[\\(（]\\s*[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF\\s·,，、;；\\-]+\\s*[\\)）]")

    // 순수 영어(+공백/숫자/기본 구두점)만 들어있는 괄호: (Dual Coding Theory), (AI), (NLP, 2024)
    private val pureEnglishParenRegex = Regex("\\s*[\\(（]\\s*[A-Za-z][A-Za-z0-9\\s,，·\\-.:;/\\'’&+]{0,90}\\s*[\\)）]")

    // 대괄호 숫자 인용: [1], [1, 2], [1-3, 5]
    private val bracketCitationRegex = Regex("\\s*\\[\\s*\\d+(?:\\s*[-–~,]\\s*\\d+)*\\s*\\]")

    // 저자-연도 괄호 인용: (홍길동, 2023), (김철수·이영희, 2022: 15-20), (Smith et al., 2021; Lee, 2020)
    private val authorYearCitationRegex = Regex(
        "\\s*\\([^()]{2,90}?(?:19|20)\\d{2}[a-z]?(?:\\s*[:,]\\s*(?:pp?\\.\\s*)?\\d+(?:\\s*[-–~]\\s*\\d+)?)?(?:\\s*;\\s*[^()]{2,80}?(?:19|20)\\d{2}[a-z]?)*\\)"
    )

    private val urlRegex = Regex("https?://\\S+|www\\.\\S+", RegexOption.IGNORE_CASE)
    private val pageRangeRegex = Regex("\\bpp\\.\\s*(\\d+)\\s*[-–~]\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val singlePageRegex = Regex("\\bp\\.\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val etAlRegex = Regex("\\bet\\s+al\\.", RegexOption.IGNORE_CASE)
    private val cfRegex = Regex("\\bcf\\.", RegexOption.IGNORE_CASE)
    private val ibidRegex = Regex("\\bibid\\.", RegexOption.IGNORE_CASE)
    private val opCitRegex = Regex("\\bop\\.\\s*cit\\.", RegexOption.IGNORE_CASE)
    private val egRegex = Regex("\\be\\.g\\.,?", RegexOption.IGNORE_CASE)
    private val ieRegex = Regex("\\bi\\.e\\.,?", RegexOption.IGNORE_CASE)
    private val captionRegex = Regex("^\\s*(?:Table|Tab\\.|Fig\\.|Figure|표|그림|도표)\\s*[\\dⅠⅡⅢⅣⅤIVX]+(?:[\\-.:)]|\\s)", RegexOption.IGNORE_CASE)
    private val mathUnicodeSymbols = setOf(
        '∑', '∫', '√', '≈', '≠', '≤', '≥', '∈', '∉', '∀', '∃', '∂',
        'λ', 'θ', 'σ', 'α', 'β', 'γ', 'μ', 'Δ', '∞', '×', '÷', '±', '∏', '∇'
    )

    fun isTableOrFigureCaption(text: String): Boolean {
        return captionRegex.containsMatchIn(text.trim())
    }

    fun isLikelyTableDataOrMath(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 4) return false
        var nonSpace = 0
        var numericOrOp = 0
        var mathSymCount = 0
        for (ch in trimmed) {
            if (ch.isWhitespace()) continue
            nonSpace++
            if (ch in mathUnicodeSymbols) mathSymCount++
            if (ch.isDigit() || ch in ".%±|=<>^_/*+()[]-–—,") numericOrOp++
        }
        if (nonSpace == 0) return false
        if (mathSymCount >= 3) return true
        val ratio = numericOrOp.toFloat() / nonSpace.toFloat()
        val hasSentenceEnding = trimmed.endsWith("다.") || trimmed.endsWith("요.") ||
            (trimmed.length > 45 && trimmed.endsWith(".") && ratio < 0.35f)
        return ratio >= 0.45f && !hasSentenceEnding
    }

    fun shouldSkipForTableMath(
        text: String,
        isTableContent: Boolean,
        mode: TableMathMode
    ): Boolean {
        if (mode == TableMathMode.READ_ALL) return false
        val isCaption = isTableOrFigureCaption(text)
        if (mode == TableMathMode.CAPTION_ONLY && isCaption) return false
        if (mode == TableMathMode.SKIP_ALL && isCaption) return true
        return isTableContent || isLikelyTableDataOrMath(text)
    }

    fun detectLanguage(text: String): SpeechLanguage {
        var hangulCount = 0
        var latinCount = 0
        for (ch in text) {
            when {
                ch in '\uAC00'..'\uD7A3' || ch in '\u3130'..'\u318F' -> hangulCount++
                ch in 'A'..'Z' || ch in 'a'..'z' -> latinCount++
            }
        }
        val total = hangulCount + latinCount
        if (total == 0) return SpeechLanguage.KOREAN
        if (hangulCount == 0 && latinCount >= 2) return SpeechLanguage.ENGLISH
        val latinRatio = latinCount.toFloat() / total.toFloat()
        return if (latinRatio >= 0.72f) SpeechLanguage.ENGLISH else SpeechLanguage.KOREAN
    }

    private val unicodeRomanMap = mapOf(
        'Ⅰ' to "1", 'Ⅱ' to "2", 'Ⅲ' to "3", 'Ⅳ' to "4", 'Ⅴ' to "5", 'Ⅵ' to "6",
        'Ⅶ' to "7", 'Ⅷ' to "8", 'Ⅸ' to "9", 'Ⅹ' to "10", 'Ⅺ' to "11", 'Ⅻ' to "12",
        'ⅰ' to "1", 'ⅱ' to "2", 'ⅲ' to "3", 'ⅳ' to "4", 'ⅴ' to "5", 'ⅵ' to "6",
        'ⅶ' to "7", 'ⅷ' to "8", 'ⅸ' to "9", 'ⅹ' to "10", 'ⅺ' to "11", 'ⅻ' to "12"
    )
    private val asciiRomanMap = mapOf(
        "I" to "1", "II" to "2", "III" to "3", "IV" to "4", "V" to "5",
        "VI" to "6", "VII" to "7", "VIII" to "8", "IX" to "9", "X" to "10",
        "XI" to "11", "XII" to "12", "XIII" to "13", "XIV" to "14", "XV" to "15",
        "XVI" to "16", "XVII" to "17", "XVIII" to "18", "XIX" to "19", "XX" to "20"
    )
    private val unicodeRomanRegex = Regex("[ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩⅪⅫⅰⅱⅲⅳⅴⅵⅶⅷⅸⅹⅺⅻ]")
    private val leadingRomanRegex = Regex("^(\\s*)(XX|XIX|XVIII|XVII|XVI|XV|XIV|XIII|XII|XI|X|IX|VIII|VII|VI|V|IV|III|II|I|xx|xix|xviii|xvii|xvi|xv|xiv|xiii|xii|xi|x|ix|viii|vii|vi|v|iv|iii|ii|i)([.)]\\s+)(?![A-Z][a-z])")
    private val parenLowerRomanRegex = Regex("\\((xx|xix|xviii|xvii|xvi|xv|xiv|xiii|xii|xi|x|ix|viii|vii|vi|v|iv|iii|ii|i|XX|XIX|XVIII|XVII|XVI|XV|XIV|XIII|XII|XI|X|IX|VIII|VII|VI|V|IV|III|II|I)\\)")
    private val koPrefixRomanRegex = Regex("(제|유형|표|그림|도표|항목|단계|부|권|편|장|절|세션)(\\s*)(XX|XIX|XVIII|XVII|XVI|XV|XIV|XIII|XII|XI|X|IX|VIII|VII|VI|V|IV|III|II|I|xx|xix|xviii|xvii|xvi|xv|xiv|xiii|xii|xi|x|ix|viii|vii|vi|v|iv|iii|ii|i)(?=\\s|$|[.,:;)\\]}장절세부편권항])")
    private val enPrefixRomanRegex = Regex("\\b(Chapter|Section|Part|Vol\\.?|Table|Fig\\.?|Figure|Book|Act|Phase|Type)\\s+(XX|XIX|XVIII|XVII|XVI|XV|XIV|XIII|XII|XI|X|IX|VIII|VII|VI|V|IV|III|II|I)\\b", RegexOption.IGNORE_CASE)

    fun normalizeRomanNumerals(text: String): String {
        var out = unicodeRomanRegex.replace(text) { m -> unicodeRomanMap[m.value[0]] ?: m.value }
        out = leadingRomanRegex.replace(out) { m ->
            val num = asciiRomanMap[m.groupValues[2].uppercase()] ?: return@replace m.value
            "${m.groupValues[1]}$num${m.groupValues[3]}"
        }
        out = parenLowerRomanRegex.replace(out) { m ->
            val num = asciiRomanMap[m.groupValues[1].uppercase()] ?: return@replace m.value
            "($num)"
        }
        out = koPrefixRomanRegex.replace(out) { m ->
            val num = asciiRomanMap[m.groupValues[3].uppercase()] ?: return@replace m.value
            "${m.groupValues[1]}${m.groupValues[2]}$num"
        }
        out = enPrefixRomanRegex.replace(out) { m ->
            val num = asciiRomanMap[m.groupValues[2].uppercase()] ?: return@replace m.value
            "${m.groupValues[1]} $num"
        }
        return out
    }

    fun processForSpeech(
        text: String,
        config: SmartFilterConfig,
        language: SpeechLanguage = detectLanguage(text)
    ): String {
        var result = normalizeRomanNumerals(text)

        if (config.stripHanjaInParentheses) {
            result = pureHanjaParenRegex.replace(result, "")
            if (language == SpeechLanguage.KOREAN) {
                result = pureEnglishParenRegex.replace(result, "")
            }
        }

        if (config.skipInlineCitations) {
            result = bracketCitationRegex.replace(result, "")
            result = authorYearCitationRegex.replace(result, "")
        }

        if (config.normalizeAcademicAbbr) {
            val isKo = language == SpeechLanguage.KOREAN
            result = urlRegex.replace(result, if (isKo) "웹 링크" else "web link")
            result = pageRangeRegex.replace(result) { m ->
                if (isKo) "${m.groupValues[1]}에서 ${m.groupValues[2]}쪽"
                else "pages ${m.groupValues[1]} to ${m.groupValues[2]}"
            }
            result = singlePageRegex.replace(result) { m ->
                if (isKo) "${m.groupValues[1]}쪽" else "page ${m.groupValues[1]}"
            }
            result = etAlRegex.replace(result, if (isKo) "등" else "et al")
            result = cfRegex.replace(result, if (isKo) "참고" else "compare")
            result = ibidRegex.replace(result, if (isKo) "같은 책" else "ibid")
            result = opCitRegex.replace(result, if (isKo) "앞의 책" else "op cit")
            result = egRegex.replace(result, if (isKo) "예를 들어" else "for example")
            result = ieRegex.replace(result, if (isKo) "즉" else "that is")
        }

        for (rule in config.pronunciationRules) {
            if (!rule.enabled || rule.pattern.isBlank()) continue
            result = if (rule.isRegex) {
                runCatching { Regex(rule.pattern).replace(result, rule.replacement) }
                    .getOrDefault(result)
            } else {
                result.replace(rule.pattern, rule.replacement)
            }
        }

        return result
            .replace(Regex("\\s+([.,!?;:])"), "$1")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }
}
