package com.myreader.app.parser

import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Acrobat Distiller / Windows PostScript(PScript5.dll) 기반 KCI 한글 PDF에서
 * ToUnicode CMap의 `beginbfrange`가 유니코드 하위 바이트 0xFF -> 0x00 경계를 넘을 때
 * pdfbox-android 2.0.x의 엄격 파서(`CMapParser(true)`)가 해당 글자(예: 대, 였, 영, 렀, 밀)를
 * null로 드롭하는 문제를 메모리 상에서 무손실 보정합니다.
 */
object PdfToUnicodeCMapSanitizer {

    private val bfrangeBlockRegex = Regex(
        """(\d+)\s+beginbfrange\b([\s\S]*?)\bendbfrange\b"""
    )

    private val entryTokenRegex = Regex(
        """<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*(?:(\[[\s\S]*?\])|<([0-9A-Fa-f]+)>)"""
    )

    /**
     * PDDocument 내 모든 페이지(및 중첩 Form XObject)의 폰트 ToUnicode COSStream을
     * PDFont 인스턴스화 이전에 메모리 상에서 점검하고, 0xFF 경계 초과 bfrange만 분할 보정합니다.
     * 원본 PDF 파일은 수정하지 않습니다.
     */
    fun repairDocumentToUnicodeCMaps(pdDoc: PDDocument): Int {
        val visitedStreams = Collections.newSetFromMap(IdentityHashMap<COSStream, Boolean>())
        val visitedDicts = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
        var repairedCount = 0

        for (pageIndex in 0 until pdDoc.numberOfPages) {
            val resDict = runCatching { pdDoc.getPage(pageIndex).resources?.cosObject }.getOrNull() ?: continue
            repairedCount += repairResourcesDict(resDict, visitedStreams, visitedDicts)
        }
        return repairedCount
    }

    private fun repairResourcesDict(
        resDict: COSDictionary,
        visitedStreams: MutableSet<COSStream>,
        visitedDicts: MutableSet<COSDictionary>
    ): Int {
        if (!visitedDicts.add(resDict)) return 0
        var repaired = 0

        val fontsDict = resDict.getCOSDictionary(COSName.FONT)
        if (fontsDict != null) {
            for (key in fontsDict.keySet()) {
                val fontDict = fontsDict.getDictionaryObject(key) as? COSDictionary ?: continue
                val toUnicodeStream = fontDict.getDictionaryObject(COSName.TO_UNICODE) as? COSStream ?: continue
                if (!visitedStreams.add(toUnicodeStream)) continue

                val fixed = runCatching {
                    val rawBytes = toUnicodeStream.createInputStream().use { it.readBytes() }
                    sanitizeCMapText(String(rawBytes, Charsets.ISO_8859_1))
                }.getOrNull()

                if (fixed != null) {
                    runCatching {
                        toUnicodeStream.createOutputStream().use { out ->
                            out.write(fixed.toByteArray(Charsets.ISO_8859_1))
                        }
                        repaired++
                    }
                }
            }
        }

        val xObjectsDict = resDict.getCOSDictionary(COSName.XOBJECT)
        if (xObjectsDict != null) {
            for (key in xObjectsDict.keySet()) {
                val xObjStream = xObjectsDict.getDictionaryObject(key) as? COSStream ?: continue
                val subRes = xObjStream.getCOSDictionary(COSName.RESOURCES) ?: continue
                repaired += repairResourcesDict(subRes, visitedStreams, visitedDicts)
            }
        }
        return repaired
    }

    /**
     * CMap 텍스트 내 `beginbfrange` 블록에서 2바이트 유니코드 목적지 하위 바이트가
     * 0xFF를 초과해 자리올림이 발생하는 항목만 0xFF 경계로 분할합니다.
     * 보정이 필요 없으면 `null`을 반환합니다.
     */
    internal fun sanitizeCMapText(rawCMap: String): String? {
        if (!rawCMap.contains("beginbfrange")) return null

        var anyModified = false
        val replaced = bfrangeBlockRegex.replace(rawCMap) { blockMatch ->
            val body = blockMatch.groupValues[2]
            val entries = mutableListOf<String>()
            var blockModified = false

            for (m in entryTokenRegex.findAll(body)) {
                val srcLoHex = m.groupValues[1]
                val srcHiHex = m.groupValues[2]
                val arrayPart = m.groupValues[3]
                val dstHex = m.groupValues[4]

                if (arrayPart.isNotEmpty()) {
                    entries.add("<$srcLoHex> <$srcHiHex> $arrayPart")
                    continue
                }

                val srcLo = srcLoHex.toLongOrNull(16)
                val srcHi = srcHiHex.toLongOrNull(16)
                val dstStart = if (dstHex.length == 4) dstHex.toLongOrNull(16) else null

                if (srcLo == null || srcHi == null || dstStart == null || srcHi <= srcLo) {
                    entries.add("<$srcLoHex> <$srcHiHex> <$dstHex>")
                    continue
                }

                val count = srcHi - srcLo
                if ((dstStart and 0xFFL) + count <= 0xFFL) {
                    entries.add("<$srcLoHex> <$srcHiHex> <$dstHex>")
                    continue
                }

                // 하위 바이트 0xFF 경계를 넘는 구간을 PDF 1.7 규격 준수 서브 범위로 분할
                blockModified = true
                anyModified = true
                val srcDigits = maxOf(srcLoHex.length, srcHiHex.length)
                var curSrc = srcLo
                var curDst = dstStart
                while (curSrc <= srcHi && curDst <= 0xFFFFL) {
                    val maxInByte = 0xFFL - (curDst and 0xFFL)
                    val chunkEndSrc = minOf(srcHi, curSrc + maxInByte)
                    entries.add(
                        "<${formatHex(curSrc, srcDigits)}> <${formatHex(chunkEndSrc, srcDigits)}> <${formatHex(curDst, 4)}>"
                    )
                    val step = (chunkEndSrc - curSrc) + 1L
                    curSrc += step
                    curDst += step
                }
            }

            if (!blockModified) {
                blockMatch.value
            } else {
                buildBfrangeBlocks(entries)
            }
        }

        return if (anyModified) replaced else null
    }

    private fun buildBfrangeBlocks(entries: List<String>): String {
        val sb = StringBuilder()
        val chunkSize = 100
        var i = 0
        while (i < entries.size) {
            val end = minOf(i + chunkSize, entries.size)
            val slice = entries.subList(i, end)
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(slice.size).append(" beginbfrange\n")
            for (line in slice) {
                sb.append(line).append('\n')
            }
            sb.append("endbfrange")
            i = end
        }
        return sb.toString()
    }

    private fun formatHex(value: Long, digits: Int): String {
        return value.toString(16).uppercase().padStart(digits, '0')
    }
}
