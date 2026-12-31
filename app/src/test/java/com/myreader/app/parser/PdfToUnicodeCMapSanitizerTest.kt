package com.myreader.app.parser

import com.tom_roush.fontbox.cmap.CMapParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class PdfToUnicodeCMapSanitizerTest {

    @Test
    fun splitsLowByteOverflowRangesAndRestoresStrictCMapParsing() {
        val brokenCMap = """
            /CIDInit /ProcSet findresource begin 12 dict begin begincmap
            /CMapType 2 def
            1 begincodespacerange <0001> <f31e> endcodespacerange
            5 beginbfrange
            <2d24> <2d25> <52FF>
            <c485> <c486> <B2FF>
            <c985> <c986> <B7FF>
            <cd85> <cd86> <BBFF>
            <d785> <d787> <C5FF>
            endbfrange
            endcmap CMapName currentdict /CMap defineresource pop end end
        """.trimIndent()

        // 보정 전 strict 파서에서는 0xFF 다음 음절들이 모두 null로 탈락함을 확인
        val rawStrict = CMapParser(true).parse(ByteArrayInputStream(brokenCMap.toByteArray(Charsets.ISO_8859_1)))
        assertEquals("닿", rawStrict.toUnicode(0xC485))
        assertNull(rawStrict.toUnicode(0xC486)) // 대 누락
        assertNull(rawStrict.toUnicode(0xD786)) // 였 누락
        assertNull(rawStrict.toUnicode(0xD787)) // 영 누락

        // 보정 후에는 strict 파서에서도 100% 복원되어야 함
        val sanitized = PdfToUnicodeCMapSanitizer.sanitizeCMapText(brokenCMap)
        assertNotNull(sanitized)

        val fixedStrict = CMapParser(true).parse(ByteArrayInputStream(sanitized!!.toByteArray(Charsets.ISO_8859_1)))
        assertEquals("勿", fixedStrict.toUnicode(0x2D24))
        assertEquals("匀", fixedStrict.toUnicode(0x2D25))
        assertEquals("닿", fixedStrict.toUnicode(0xC485))
        assertEquals("대", fixedStrict.toUnicode(0xC486))
        assertEquals("럿", fixedStrict.toUnicode(0xC985))
        assertEquals("렀", fixedStrict.toUnicode(0xC986))
        assertEquals("믿", fixedStrict.toUnicode(0xCD85))
        assertEquals("밀", fixedStrict.toUnicode(0xCD86))
        assertEquals("엿", fixedStrict.toUnicode(0xD785))
        assertEquals("였", fixedStrict.toUnicode(0xD786))
        assertEquals("영", fixedStrict.toUnicode(0xD787))
    }

    @Test
    fun returnsNullWhenNoOverflowExistsAndPreservesArrayEntries() {
        val cleanCMap = """
            /CIDInit /ProcSet findresource begin 12 dict begin begincmap
            1 begincodespacerange <0001> <ffff> endcodespacerange
            2 beginbfrange
            <0001> <0003> <0020>
            <0010> <0011> [<B2FF> <B300>]
            endbfrange
            endcmap end end
        """.trimIndent()

        assertNull(PdfToUnicodeCMapSanitizer.sanitizeCMapText(cleanCMap))
    }

    @Test
    fun splitsMultiBoundaryRangeAndChunksBlocksAt100Entries() {
        val sb = StringBuilder()
        sb.append("1 begincodespacerange <0001> <ffff> endcodespacerange\n")
        sb.append("100 beginbfrange\n")
        for (i in 0 until 99) {
            val code = (0x0100 + i).toString(16).uppercase().padStart(4, '0')
            sb.append("<$code> <$code> <AC00>\n")
        }
        // 100번째 항목이 0xB2FF -> 0xB3FF 두 번의 경계를 넘도록 구성 (3개 서브 범위로 분할 -> 총 102개 항목)
        sb.append("<1000> <1120> <B2F0>\n")
        sb.append("endbfrange\n")

        val sanitized = PdfToUnicodeCMapSanitizer.sanitizeCMapText(sb.toString())
        assertNotNull(sanitized)
        assertTrue("100개 초과 시 두 개 이상의 beginbfrange 블록으로 분할되어야 함", sanitized!!.contains("100 beginbfrange"))
        assertTrue(sanitized.contains("2 beginbfrange"))

        val parsed = CMapParser(true).parse(ByteArrayInputStream(sanitized.toByteArray(Charsets.ISO_8859_1)))
        assertEquals("\uB2F0", parsed.toUnicode(0x1000))
        assertEquals("\uB2FF", parsed.toUnicode(0x100F))
        assertEquals("대", parsed.toUnicode(0x1010)) // 0xB300
        assertEquals("\uB400", parsed.toUnicode(0x1110))
        assertEquals("\uB410", parsed.toUnicode(0x1120))
    }
}
