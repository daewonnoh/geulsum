package com.myreader.app.parser

import com.myreader.app.model.TextRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfHybridOcrFilterTest {

    @Test
    fun actualCorruptionCheckAllowsDecorativePuaSeparator() {
        // 홀수 쪽 머리글 "소설 쓰는 로봇\ueedf노대원 129" 처럼 장식용 PUA 1자는 정상 줄로 유지
        assertFalse(PdfParser.isLineActuallyCorrupted(severeBadCount = 0, puaCount = 1, nonSpaceLen = 14))
        // TTD484DCD5tCID 깨진 대제목 줄 (희귀/제어문자 다수)은 손상 판정
        assertTrue(PdfParser.isLineActuallyCorrupted(severeBadCount = 9, puaCount = 0, nonSpaceLen = 13))
        assertTrue(PdfParser.isLineActuallyCorrupted(severeBadCount = 2, puaCount = 0, nonSpaceLen = 3))
    }

    @Test
    fun garbageFilterCatchesRealNewspaperOcrNoiseAndKeepsValidText() {
        assertTrue(PdfOcrParser.isLikelyOcrGarbage("E교피. 엔당 슬R#들도 #H)의 3화 꾸#의 1t의과 1' 로켓쇼 11'"))
        assertTrue(PdfOcrParser.isLikelyOcrGarbage("#다 이였의 #m은"))
        assertTrue(PdfOcrParser.isLikelyOcrGarbage("r로 보른(파<스"))

        assertFalse(PdfOcrParser.isLikelyOcrGarbage("<그림 1> 「小說製作機械」 신문 기사"))
        assertFalse(PdfOcrParser.isLikelyOcrGarbage("<그림 2> 플롯 로봇"))
        assertFalse(PdfOcrParser.isLikelyOcrGarbage("1. '소설제작기계'와 생성 문학"))
        assertFalse(PdfOcrParser.isLikelyOcrGarbage("이 논문은 ChatGPT와 GPT-3를 중심으로 언어 모델 인공지능(AI)을 탐색한다."))
    }

    @Test
    fun mergeExcludesUnmatchedOcrInsideImageRects() {
        val boxLines = listOf(
            PdfLineInfo(
                pageIndex = 2,
                text = "<그림 1> 「小說製作機械」 신문 기사",
                left = 0.25f,
                top = 0.54f,
                right = 0.75f,
                bottom = 0.56f,
                fontSize = 9.7f,
                hasRiskyFont = false
            )
        )
        val imageRects = listOf(
            TextRect(pageIndex = 2, left = 0.21f, top = 0.28f, right = 0.81f, bottom = 0.534f)
        )
        val ocrLines = listOf(
            // 이미지 내부의 쓰레기 OCR 줄
            PdfLineInfo(
                pageIndex = 2,
                text = "pARobo",
                left = 0.30f,
                top = 0.40f,
                right = 0.50f,
                bottom = 0.43f,
                fontSize = 10f
            ),
            // 이미지 바깥의 정상 누락 제목
            PdfLineInfo(
                pageIndex = 2,
                text = "1. '소설제작기계'와 생성 문학",
                left = 0.20f,
                top = 0.19f,
                right = 0.75f,
                bottom = 0.22f,
                fontSize = 11f
            )
        )
        val merged = PdfOcrParser.mergeBoxAndOcrLines(boxLines, ocrLines, imageRects)
        assertEquals(2, merged.size)
        assertTrue(merged.any { it.text.contains("小說製作機械") })
        assertTrue(merged.any { it.text.contains("소설제작기계") })
        assertFalse(merged.any { it.text.contains("pARobo") })
    }

    @Test
    fun mergePreservesOppositeColumnOcrLineInTwoColumnLayout() {
        val boxLines = listOf(
            PdfLineInfo(
                pageIndex = 0,
                text = "왼쪽 열의 정상 본문 줄입니다.",
                left = 0.08f,
                top = 0.20f,
                right = 0.47f,
                bottom = 0.22f,
                fontSize = 10f,
                hasRiskyFont = false
            )
        )
        val ocrLines = listOf(
            PdfLineInfo(
                pageIndex = 0,
                text = "왼쪽 열의 정상 본문 줄입니다.",
                left = 0.08f,
                top = 0.20f,
                right = 0.47f,
                bottom = 0.22f,
                fontSize = 10f
            ),
            PdfLineInfo(
                pageIndex = 0,
                text = "오른쪽 열의 누락된 본문 줄입니다.",
                left = 0.53f,
                top = 0.20f,
                right = 0.92f,
                bottom = 0.22f,
                fontSize = 10f
            )
        )

        val merged = PdfOcrParser.mergeBoxAndOcrLines(boxLines, ocrLines)
        assertEquals(2, merged.size)
        assertTrue(merged.any { it.text.contains("왼쪽 열의 정상 본문") })
        assertTrue(merged.any { it.text.contains("오른쪽 열의 누락된 본문") })
    }
}
