package com.myreader.app.parser

import com.myreader.app.model.FootnoteMode
import com.myreader.app.model.PronunciationRule
import com.myreader.app.model.SmartFilterConfig
import com.myreader.app.model.SpeechLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartFilterAndQueueTest {

    @Test
    fun stripsHanjaAndInlineCitationsAndNormalizesAbbreviations() {
        val config = SmartFilterConfig(
            stripHanjaInParentheses = true,
            skipInlineCitations = true,
            normalizeAcademicAbbr = true,
            pronunciationRules = listOf(
                PronunciationRule(id = 1, pattern = "Foucault", replacement = "푸코")
            )
        )

        val raw = "자유주의(自由主義)와 이중 부호화 이론(Dual Coding Theory) 및 Foucault의 담론 이론(중요한 설명)은 널리 논의된다 (김민수, 2024: 12-15) [1, 2]. 자세한 내용은 p. 42 및 https://example.org 참고."
        val processed = SmartTextProcessor.processForSpeech(raw, config, SpeechLanguage.KOREAN)

        assertFalse("한자 병기 제거", processed.contains("自由主義"))
        assertFalse("영어 병기 제거", processed.contains("Dual Coding Theory"))
        assertTrue("의미 있는 한글 괄호는 유지", processed.contains("(중요한 설명)"))
        assertFalse("저자-연도 인용 제거", processed.contains("김민수, 2024"))
        assertFalse("대괄호 숫자 인용 제거", processed.contains("[1, 2]"))
        assertTrue("사용자 발음 사전 적용", processed.contains("푸코"))
        assertTrue("쪽수 변환", processed.contains("42쪽"))
        assertTrue("URL 축약", processed.contains("웹 링크"))
    }

    @Test
    fun detectsKoreanAndEnglishSentencesAccurately() {
        assertEquals(
            SpeechLanguage.ENGLISH,
            SmartTextProcessor.detectLanguage("This study examines synchronized audio reading for academic PDFs.")
        )
        assertEquals(
            SpeechLanguage.KOREAN,
            SmartTextProcessor.detectLanguage("이중 부호화 이론(Dual Coding Theory)은 학습 효과를 높인다.")
        )
    }

    @Test
    fun buildsDistinctQueuesForAllThreeFootnoteModes() {
        val sample = SamplePaperProvider.createSamplePaper()
        val filter = SmartFilterConfig()

        val inlineQueue = SpeechQueueBuilder.buildQueue(sample, FootnoteMode.INLINE_READ, filter, announceFootnoteCue = true)
        val tapQueue = SpeechQueueBuilder.buildQueue(sample, FootnoteMode.TAP_ONLY, filter, announceFootnoteCue = true)
        val skipQueue = SpeechQueueBuilder.buildQueue(sample, FootnoteMode.SKIP, filter, announceFootnoteCue = true)

        val inlineFootnotes = inlineQueue.filter { it.isFootnote }
        assertEquals("기본 모드에서는 3개 각주가 본문 사이에 삽입됨", 3, inlineFootnotes.size)
        assertTrue(inlineFootnotes[0].spokenText.startsWith("각주 1번."))
        assertTrue(inlineFootnotes[0].spokenText.endsWith("각주 끝."))

        assertEquals("터치 모드에서는 자동 큐에 각주가 삽입되지 않음", 0, tapQueue.count { it.isFootnote })
        assertTrue("터치 모드에서는 문장에 각주 칩 참조 유지", tapQueue.any { "1" in it.footnoteRefs })

        assertEquals("건너뛰기 모드에서는 각주 큐와 칩 모두 제거", 0, skipQueue.count { it.isFootnote })
        assertTrue(skipQueue.all { it.footnoteRefs.isEmpty() })
    }
}
