package com.myreader.app.tts

import com.myreader.app.model.SpeechLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiTtsEngineTest {

    @Test
    fun googleCloudRequestJsonContainsExpectedFields() {
        val json = CloudAndCustomTtsClient.buildGoogleCloudRequestJson(
            text = "안녕하세요. 논문 낭독 테스트입니다.",
            voiceName = "ko-KR-Neural2-A",
            language = SpeechLanguage.KOREAN,
            rate = 1.25f,
            pitch = 1.0f
        )
        assertTrue(json.contains("\"ko-KR-Neural2-A\""))
        assertTrue(json.contains("\"MP3\""))
        assertTrue(json.contains("\"speakingRate\":1.25"))
    }

    @Test
    fun azureSsmlEscapesXmlAndFormatsProsody() {
        val ssml = CloudAndCustomTtsClient.buildAzureSsml(
            text = "A & B < C",
            voiceName = "ko-KR-JiMinNeural",
            language = SpeechLanguage.KOREAN,
            rate = 1.2f,
            pitch = 1.1f
        )
        assertTrue(ssml.contains("ko-KR-JiMinNeural"))
        assertTrue(ssml.contains("A &amp; B &lt; C"))
        assertTrue(ssml.contains("rate='+20%'"))
        assertTrue(ssml.contains("pitch='+5Hz'"))
    }

    @Test
    fun customOpenAiEndpointNormalizationWorks() {
        assertEquals(
            "http://192.168.0.10:8880/v1/audio/speech",
            CloudAndCustomTtsClient.normalizeCustomSpeechEndpoint("http://192.168.0.10:8880/")
        )
        assertEquals(
            "http://192.168.0.10:8880/v1/audio/speech",
            CloudAndCustomTtsClient.normalizeCustomSpeechEndpoint("http://192.168.0.10:8880/v1")
        )
        assertEquals(
            "http://192.168.0.10:8880/v1/audio/speech",
            CloudAndCustomTtsClient.normalizeCustomSpeechEndpoint("http://192.168.0.10:8880/v1/audio/speech")
        )
    }

    @Test
    fun supertonicPreprocessAndChunkingWork() {
        val processed = SupertonicOnnxTtsClient.preprocessText("인공지능 문학 연구", "ko")
        assertTrue(processed.startsWith("<ko>"))
        assertTrue(processed.endsWith(".</ko>"))

        val longText = "가나다라마바사아자차카타파하 ".repeat(15)
        val chunks = SupertonicOnnxTtsClient.chunkText(longText, 120)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.length <= 120 })
    }

    @Test
    fun supertonicWavEncodingProducesValidHeader() {
        val samples = FloatArray(100) { if (it % 2 == 0) 0.5f else -0.5f }
        val wav = SupertonicOnnxTtsClient.encodeWav16BitMono(samples, 44100)
        assertEquals(44 + 200, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
    }

    @Test
    fun supertonicFiltersUnsupportedTokenIdsAndNormalizesKoreanSymbols() {
        val processed = SupertonicOnnxTtsClient.preprocessText("「자유주의」·민주주의 50% e.g., 자유", "ko")
        assertTrue(processed.startsWith("<ko>"))
        assertTrue(processed.contains(java.text.Normalizer.normalize("50 퍼센트", java.text.Normalizer.Form.NFKD)))
        assertTrue(processed.contains(java.text.Normalizer.normalize("예를 들어", java.text.Normalizer.Form.NFKD)))
        assertTrue(!processed.contains("·"))
        assertTrue(!processed.contains("「"))

        // 가짜 indexer: 'a'와 'b'만 지원하고 나머지는 -1
        val indexer = IntArray(65536) { -1 }
        indexer['a'.code] = 10
        indexer['b'.code] = 20
        val ids = SupertonicOnnxTtsClient.mapTextToSupportedTokenIds("a·b「」漢", indexer)
        assertEquals(2, ids.size)
        assertTrue(ids.all { it >= 0L })
        assertEquals(10L, ids[0])
        assertEquals(20L, ids[1])
    }

    @Test
    fun supertonicChunkingPrefersWordBoundaries() {
        val sentence = "한국어 학술 논문에서 매우 긴 복문이 입력되더라도 어절 단위로 자연스럽게 분할되어 중간 발음이 씹히지 않고 명확하게 읽혀야 합니다."
        val chunks = SupertonicOnnxTtsClient.chunkText(sentence, 65)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.length <= 65 })
        // 공백으로 재결합했을 때 원문이 손실 없이 복원되는지 확인 (어절 중간 절단 없음)
        assertEquals(sentence, chunks.joinToString(" "))
    }
}
