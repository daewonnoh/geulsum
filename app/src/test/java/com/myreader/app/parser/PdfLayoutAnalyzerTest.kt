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

    @Test
    fun narrowGutterTwoColumnPaperReadsLeftColumnCompletelyBeforeRightColumn() {
        // 사용자 스크린샷과 동일한 Elsevier 2단 논문 구조 (좁은 gutter ~0.028, 동일 Y 높이, 좁은 들여쓰기 ~0.018)
        val rawFragments = listOf(
            // 왼쪽 열: 1 Introduction + 2개 문단
            PdfLineInfo(0, "1 Introduction", 0.080f, 0.060f, 0.240f, 0.080f, 12.0f),
            PdfLineInfo(0, "The fruit tree industry constitutes a vital component of modern", 0.098f, 0.110f, 0.486f, 0.126f, 9.5f),
            PdfLineInfo(0, "agriculture wherein accurate yield information is essential for optimiz-", 0.080f, 0.132f, 0.486f, 0.148f, 9.5f),
            PdfLineInfo(0, "ing orchard productivity, improving resource use efficiency, and", 0.080f, 0.154f, 0.486f, 0.170f, 9.5f),
            PdfLineInfo(0, "elevating economic returns (Ou et al., 2022; Guo et al., 2025a). In", 0.080f, 0.176f, 0.486f, 0.192f, 9.5f),
            PdfLineInfo(0, "production systems (Dorj et al., 2017; Wang et al., 2025d).", 0.080f, 0.198f, 0.430f, 0.214f, 9.5f),
            PdfLineInfo(0, "Historically, conventional orchard yield estimation has pre-", 0.098f, 0.220f, 0.486f, 0.236f, 9.5f),
            PdfLineInfo(0, "dominantly relied upon manual visual assessment and indirect estima-", 0.080f, 0.242f, 0.486f, 0.258f, 9.5f),
            // 오른쪽 열: 같은 Y 높이에 바로 배치 (gutter = 0.514 - 0.486 = 0.028)
            PdfLineInfo(0, "tion methods with less attention paid to the systematic linkage", 0.514f, 0.110f, 0.920f, 0.126f, 9.5f),
            PdfLineInfo(0, "among yield indicators and field deployment requirements.", 0.514f, 0.132f, 0.920f, 0.148f, 9.5f),
            PdfLineInfo(0, "Compared with these studies, this review differs by linking", 0.514f, 0.154f, 0.920f, 0.170f, 9.5f),
            PdfLineInfo(0, "framework. In addition, this review emphasizes the practical suit-", 0.514f, 0.176f, 0.920f, 0.192f, 9.5f),
            PdfLineInfo(0, "ability and limitations in real production systems?", 0.514f, 0.198f, 0.780f, 0.214f, 9.5f),
            PdfLineInfo(0, "The remainder of this review is organized as follows: Section 2", 0.532f, 0.220f, 0.920f, 0.236f, 9.5f),
            PdfLineInfo(0, "details the systematic literature search strategy and prospects.", 0.514f, 0.242f, 0.920f, 0.258f, 9.5f)
        )

        // 1) mergeLineFragments가 좁은 2단 여백(0.028)을 절대 가로질러 합치지 않아야 함
        val merged = PdfParser.mergeLineFragments(rawFragments)
        assertEquals("좁은 2단 여백은 합쳐지지 않고 15줄 유지", 15, merged.size)
        assertFalse(
            "좌·우 열이 한 줄로 합쳐지면 안 됨",
            merged.any { it.text.contains("elevating economic returns") && it.text.contains("framework. In addition") }
        )

        // 2) 전체 레이아웃 분석: 왼쪽 단 전체 -> 오른쪽 단 전체 순서 + 하이픈 열 넘김 복원 + 문단 분리
        val doc = PdfLayoutAnalyzer.analyze(
            pagesLines = listOf(merged),
            documentId = "pdf_elsevier_2col",
            title = "Elsevier 2단 테스트"
        )
        val allText = doc.paragraphs.joinToString("\n\n") { it.text }

        val left1 = allText.indexOf("elevating economic returns")
        val left2 = allText.indexOf("Historically, conventional orchard")
        val right1 = allText.indexOf("framework. In addition")
        val right2 = allText.indexOf("The remainder of this review")

        assertTrue("왼쪽 1문단 < 왼쪽 2문단 < 오른쪽 1문단 < 오른쪽 2문단", left1 in 0 until left2 && left2 < right1 && right1 < right2)
        assertTrue("왼쪽 끝 'estima-'와 오른쪽 첫 줄 'tion' 자연 연결", allText.contains("indirect estimation methods"))
        assertTrue("문단 경계 유지(최소 4개 문단: 제목 + 좌1 + 좌2/우1연속 + 우2)", doc.paragraphs.size >= 4)
    }

    @Test
    fun handlesMidPageFullWidthFigureAndOffCenterGutter() {
        // 비대칭 여백 (splitX ≈ 0.455) + 페이지 중간 full-width 그림 캡션이 있는 2단 페이지
        val pageLines = listOf(
            // 상단 2단 밴드
            PdfLineInfo(0, "Upper left column line one with full prose width.", 0.05f, 0.10f, 0.44f, 0.12f, 9.5f),
            PdfLineInfo(0, "Upper left column line two continues here.", 0.05f, 0.13f, 0.44f, 0.15f, 9.5f),
            PdfLineInfo(0, "Upper left column line three ends band.", 0.05f, 0.16f, 0.44f, 0.18f, 9.5f),
            PdfLineInfo(0, "Upper right column line one with full prose width.", 0.47f, 0.10f, 0.88f, 0.12f, 9.5f),
            PdfLineInfo(0, "Upper right column line two continues here.", 0.47f, 0.13f, 0.88f, 0.15f, 9.5f),
            PdfLineInfo(0, "Upper right column line three ends band.", 0.47f, 0.16f, 0.88f, 0.18f, 9.5f),
            // 중간 full-width 그림 캡션
            PdfLineInfo(0, "Figure 2. Full-width system overview across both columns.", 0.08f, 0.45f, 0.85f, 0.47f, 9.0f),
            // 하단 2단 밴드
            PdfLineInfo(0, "Lower left column line one starts below figure.", 0.05f, 0.55f, 0.44f, 0.57f, 9.5f),
            PdfLineInfo(0, "Lower left column line two ends lower left.", 0.05f, 0.58f, 0.44f, 0.60f, 9.5f),
            PdfLineInfo(0, "Lower right column line one starts below figure.", 0.47f, 0.55f, 0.88f, 0.57f, 9.5f),
            PdfLineInfo(0, "Lower right column line two ends page.", 0.47f, 0.58f, 0.88f, 0.60f, 9.5f)
        )

        val ordered = PdfLayoutAnalyzer.orderColumns(pageLines)
        val texts = ordered.map { it.text }
        val ul3 = texts.indexOfFirst { it.startsWith("Upper left column line three") }
        val ur1 = texts.indexOfFirst { it.startsWith("Upper right column line one") }
        val fig = texts.indexOfFirst { it.startsWith("Figure 2.") }
        val ll1 = texts.indexOfFirst { it.startsWith("Lower left column line one") }
        val lr1 = texts.indexOfFirst { it.startsWith("Lower right column line one") }

        assertTrue("상단 좌 -> 상단 우 -> 중간 그림 -> 하단 좌 -> 하단 우", ul3 < ur1 && ur1 < fig && fig < ll1 && ll1 < lr1)
    }

    @Test
    fun usesDocumentContextForShortLastPageOfTwoColumnPaper() {
        val page1 = listOf(
            PdfLineInfo(0, "Page 1 left column line one with ample text width.", 0.08f, 0.15f, 0.48f, 0.17f, 9.5f),
            PdfLineInfo(0, "Page 1 left column line two with ample text width.", 0.08f, 0.18f, 0.48f, 0.20f, 9.5f),
            PdfLineInfo(0, "Page 1 left column line three with ample text width.", 0.08f, 0.21f, 0.48f, 0.23f, 9.5f),
            PdfLineInfo(0, "Page 1 left column line four ends left column.", 0.08f, 0.24f, 0.48f, 0.26f, 9.5f),
            PdfLineInfo(0, "Page 1 right column line one with ample text width.", 0.52f, 0.15f, 0.92f, 0.17f, 9.5f),
            PdfLineInfo(0, "Page 1 right column line two with ample text width.", 0.52f, 0.18f, 0.92f, 0.20f, 9.5f),
            PdfLineInfo(0, "Page 1 right column line three with ample text width.", 0.52f, 0.21f, 0.92f, 0.23f, 9.5f),
            PdfLineInfo(0, "Page 1 right column line four ends right column.", 0.52f, 0.24f, 0.92f, 0.26f, 9.5f)
        )
        // 마지막 페이지: 왼쪽 열 4줄, 오른쪽 열 2줄뿐이지만 문서 전체가 2단이므로 2단 순서 유지해야 함
        val page2 = listOf(
            PdfLineInfo(1, "Last page left line one.", 0.08f, 0.15f, 0.48f, 0.17f, 9.5f),
            PdfLineInfo(1, "Last page left line two.", 0.08f, 0.18f, 0.48f, 0.20f, 9.5f),
            PdfLineInfo(1, "Last page left line three.", 0.08f, 0.21f, 0.48f, 0.23f, 9.5f),
            PdfLineInfo(1, "Last page left line four.", 0.08f, 0.24f, 0.48f, 0.26f, 9.5f),
            PdfLineInfo(1, "Last page right line one.", 0.52f, 0.15f, 0.92f, 0.17f, 9.5f),
            PdfLineInfo(1, "Last page right line two.", 0.52f, 0.18f, 0.92f, 0.20f, 9.5f)
        )

        val doc = PdfLayoutAnalyzer.analyze(
            pagesLines = listOf(page1, page2),
            documentId = "pdf_2col_last",
            title = "마지막 페이지 2단 테스트"
        )
        val allText = doc.paragraphs.joinToString("\n") { it.text }
        val lastLeft4 = allText.indexOf("Last page left line four")
        val lastRight1 = allText.indexOf("Last page right line one")
        assertTrue("마지막 페이지도 왼쪽 열이 오른쪽 열보다 먼저 읽혀야 함", lastLeft4 in 0 until lastRight1)
    }

    @Test
    fun keepsSingleColumnPaperWithSmallTwoColumnTableInTopToBottomOrder() {
        val pageLines = listOf(
            PdfLineInfo(0, "Single column body paragraph line one spanning across the page.", 0.10f, 0.12f, 0.90f, 0.14f, 10.0f),
            PdfLineInfo(0, "Single column body paragraph line two spanning across the page.", 0.10f, 0.15f, 0.90f, 0.17f, 10.0f),
            PdfLineInfo(0, "Single column body paragraph line three spanning across the page.", 0.10f, 0.18f, 0.90f, 0.20f, 10.0f),
            PdfLineInfo(0, "Single column body paragraph line four spanning across the page.", 0.10f, 0.21f, 0.90f, 0.23f, 10.0f),
            PdfLineInfo(0, "Single column body paragraph line five spanning across the page.", 0.10f, 0.24f, 0.90f, 0.26f, 10.0f),
            PdfLineInfo(0, "Single column body paragraph line six spanning across the page.", 0.10f, 0.27f, 0.90f, 0.29f, 10.0f),
            // 좁은 2열 요약 표 (3행)
            PdfLineInfo(0, "Metric A", 0.15f, 0.35f, 0.32f, 0.37f, 9.5f),
            PdfLineInfo(0, "95.2%", 0.58f, 0.35f, 0.68f, 0.37f, 9.5f),
            PdfLineInfo(0, "Metric B", 0.15f, 0.38f, 0.32f, 0.40f, 9.5f),
            PdfLineInfo(0, "97.4%", 0.58f, 0.38f, 0.68f, 0.40f, 9.5f),
            PdfLineInfo(0, "Metric C", 0.15f, 0.41f, 0.32f, 0.43f, 9.5f),
            PdfLineInfo(0, "98.1%", 0.58f, 0.41f, 0.68f, 0.43f, 9.5f),
            PdfLineInfo(0, "Single column body continues after the table across the page.", 0.10f, 0.48f, 0.90f, 0.50f, 10.0f)
        )

        val ordered = PdfLayoutAnalyzer.orderColumns(pageLines)
        val texts = ordered.map { it.text }
        val metricA = texts.indexOf("Metric A")
        val valA = texts.indexOf("95.2%")
        val metricB = texts.indexOf("Metric B")
        assertTrue("1단 논문의 작은 2열 표는 행 순서(Metric A -> 95.2% -> Metric B)로 유지", metricA < valA && valA < metricB)
    }

    @Test
    fun horizontalGlyphGapSplitterSeparatesFusedTwoColumnRowWithoutSplittingNormalSpaces() {
        // PDFBox writeString이 A4(595pt) 2단 논문의 좌단 + 16pt(2.69%) 좁은 여백 + 우단을 한 줄로 합쳐 넘긴 상황 시뮬레이션
        val pageWidth = 595f
        val fontNorm = 9.5f / pageWidth
        val splitThreshold = (fontNorm * 1.15f).coerceIn(0.014f, 0.022f) // ~0.0184 (~11pt)

        // 토큰 0..2: 좌단 단어 3개 (일반 공백 3pt = 0.005, justified 넓은 공백 7pt = 0.0118)
        // 토큰 3..5: 우단 단어 3개 (좌단 끝 288pt -> 우단 시작 304pt, gap = 16pt = 0.0269)
        val starts = floatArrayOf(48f, 120f, 200f, 304f, 385f, 468f)
        val ends = floatArrayOf(117f, 193f, 288f, 381f, 462f, 545f)
        val blanks = booleanArrayOf(false, false, false, false, false, false)

        val ranges = PdfParser.splitIndexRangesByHorizontalGap(
            starts = starts,
            ends = ends,
            isBlank = blanks,
            pageWidth = pageWidth,
            splitThresholdNorm = splitThreshold
        )

        assertEquals("좌단(0..2)과 우단(3..5) 2개 세그먼트로 정확히 분리", 2, ranges.size)
        assertEquals(0..2, ranges[0])
        assertEquals(3..5, ranges[1])
    }
}
