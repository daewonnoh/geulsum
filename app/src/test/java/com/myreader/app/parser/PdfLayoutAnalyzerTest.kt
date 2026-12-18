package com.myreader.app.parser

import com.myreader.app.model.FootnoteRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfLayoutAnalyzerTest {

    @Test
    fun reordersTwoColumnLayoutStripsHeaderAndExtractsFootnotes() {
        val pageLines = listOf(
            // 상단 머리글 (제거 대상)
            PdfLineInfo(0, "한국학술지 제12권 3호", 0.1f, 0.02f, 0.45f, 0.04f, 8.5f),
            // 전체 폭 제목
            PdfLineInfo(0, "2단 학술 논문 테스트 제목", 0.12f, 0.10f, 0.88f, 0.14f, 15.0f),
            // 왼쪽 열 (3줄)
            PdfLineInfo(0, "왼쪽 첫 번째 문장입니다.", 0.08f, 0.20f, 0.48f, 0.22f, 10.0f),
            PdfLineInfo(0, "왼쪽 두 번째 문장에는 각주가 있습니다.", 0.08f, 0.23f, 0.48f, 0.25f, 10.0f, listOf(FootnoteRef("1", 18))),
            PdfLineInfo(0, "왼쪽 세 번째 문장입니다.", 0.08f, 0.26f, 0.48f, 0.28f, 10.0f),
            // 오른쪽 열 (3줄)
            PdfLineInfo(0, "오른쪽 첫 번째 문장입니다.", 0.52f, 0.20f, 0.92f, 0.22f, 10.0f),
            PdfLineInfo(0, "오른쪽 두 번째 문장입니다.", 0.52f, 0.23f, 0.92f, 0.25f, 10.0f),
            PdfLineInfo(0, "오른쪽 세 번째 문장입니다.", 0.52f, 0.26f, 0.92f, 0.28f, 10.0f),
            // 하단 각주 (2줄 병합)
            PdfLineInfo(0, "1) 이것은 페이지 하단의 첫 번째 각주이며", 0.08f, 0.78f, 0.88f, 0.80f, 8.5f),
            PdfLineInfo(0, "다음 줄로 이어지는 설명입니다.", 0.10f, 0.805f, 0.60f, 0.825f, 8.5f),
            // 하단 페이지 번호 (제거 대상)
            PdfLineInfo(0, "- 15 -", 0.46f, 0.93f, 0.54f, 0.95f, 9.0f)
        )

        val doc = PdfLayoutAnalyzer.analyze(
            pagesLines = listOf(pageLines),
            documentId = "pdf_1",
            title = "2단 PDF 테스트"
        )

        val allBodyText = doc.paragraphs.joinToString("\n") { it.text }
        assertFalse("머리글 제거", allBodyText.contains("한국학술지"))
        assertFalse("쪽번호 제거", allBodyText.contains("- 15 -"))

        val leftIdx = allBodyText.indexOf("왼쪽 세 번째")
        val rightIdx = allBodyText.indexOf("오른쪽 첫 번째")
        assertTrue("왼쪽 열이 오른쪽 열보다 먼저 읽혀야 함", leftIdx in 0 until rightIdx)

        assertEquals(1, doc.footnotes.size)
        assertEquals(
            "이것은 페이지 하단의 첫 번째 각주이며 다음 줄로 이어지는 설명입니다.",
            doc.footnotes["1"]?.text
        )
        assertTrue("각주 바운딩 박스 좌표 보존", doc.footnotes["1"]?.rects?.size == 2)
        assertTrue("본문에 각주 1 참조 매칭", doc.paragraphs.any { p -> p.footnoteRefs.any { it.number == "1" } })
    }

    @Test
    fun handlesSymbolFootnotesWithoutRegexCrash() {
        val pageLines = listOf(
            PdfLineInfo(0, "소설 쓰는 로봇*", 0.15f, 0.12f, 0.85f, 0.16f, 15.0f),
            PdfLineInfo(0, "노대원**", 0.42f, 0.18f, 0.58f, 0.21f, 11.0f),
            PdfLineInfo(0, "본문 첫 번째 문장입니다. 이어서 두 번째 문장이 나옵니다.", 0.10f, 0.28f, 0.90f, 0.30f, 10.0f),
            PdfLineInfo(0, "* 이 논문은 학술대회 발표문을 수정 보완한 것이다.", 0.10f, 0.78f, 0.88f, 0.80f, 8.5f),
            PdfLineInfo(0, "** 제주대학교 국어교육과 부교수", 0.10f, 0.82f, 0.65f, 0.84f, 8.5f)
        )

        val doc = PdfLayoutAnalyzer.analyze(
            pagesLines = listOf(pageLines),
            documentId = "pdf_sym",
            title = "기호 각주 테스트"
        )

        assertEquals(2, doc.footnotes.size)
        assertTrue(doc.footnotes.containsKey("*"))
        assertTrue(doc.footnotes.containsKey("**"))
        assertTrue(doc.paragraphs.any { p -> p.footnoteRefs.any { it.number == "*" } })
        assertTrue(doc.paragraphs.any { p -> p.footnoteRefs.any { it.number == "**" } })
    }

    @Test
    fun removesRepeatedJournalHeadersAndMergesCrossPageParagraph() {
        val p1 = listOf(
            PdfLineInfo(0, "논문 본문에서 실제로 언어 모델 AI로 생성", 0.15f, 0.70f, 0.84f, 0.72f, 10.2f)
        )
        val p2 = listOf(
            PdfLineInfo(1, "128 한국문예비평연구 제77집 2023. 3.", 0.17f, 0.108f, 0.50f, 0.123f, 8.6f),
            PdfLineInfo(1, "한 문학과 비평의 사례를 제시할 것이", 0.15f, 0.157f, 0.84f, 0.174f, 10.2f),
            PdfLineInfo(1, "다. 다음 문장입니다.", 0.15f, 0.182f, 0.55f, 0.199f, 10.2f)
        )
        val p3 = listOf(
            PdfLineInfo(2, "소설 쓰는 로봇 노대원 129", 0.58f, 0.107f, 0.83f, 0.123f, 8.6f),
            PdfLineInfo(2, "세 번째 페이지의 본문 내용입니다.", 0.15f, 0.157f, 0.80f, 0.174f, 10.2f)
        )
        val p4 = listOf(
            PdfLineInfo(3, "130 한국문예비평연구 제77집 2023. 3.", 0.17f, 0.108f, 0.50f, 0.123f, 8.6f),
            PdfLineInfo(3, "네 번째 페이지의 본문 내용입니다.", 0.15f, 0.157f, 0.80f, 0.174f, 10.2f)
        )

        val doc = PdfLayoutAnalyzer.analyze(
            pagesLines = listOf(p1, p2, p3, p4),
            documentId = "pdf_journal",
            title = "학술지 헤더 및 페이지 경계 테스트"
        )

        val allText = doc.paragraphs.joinToString("\n") { it.text }
        assertFalse("학술지명·날짜 머리글 제거", allText.contains("한국문예비평연구"))
        assertTrue("페이지 경계 '생성' + '한' 자연 연결", allText.contains("생성한 문학과"))
        assertTrue("줄 끝 '것이' + '다.' 자연 연결", allText.contains("제시할 것이다."))
    }
}
