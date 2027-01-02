package com.myreader.app.model

import kotlinx.serialization.Serializable

enum class DocumentFormat {
    PDF,
    DOCX,
    HWPX,
    EPUB,
    MARKDOWN,
    TXT,
    SAMPLE
}

enum class FootnoteMode(val labelKo: String, val shortLabelKo: String) {
    INLINE_READ("바로 이어서 읽기", "각주 이어서"),
    TAP_ONLY("터치 시 읽기", "각주 터치"),
    SKIP("각주 건너뛰기", "각주 생략")
}

enum class ReaderThemeMode(val labelKo: String, val designLabelKo: String) {
    LIGHT("라이트", "Prism Glass"),
    SEPIA("페이퍼", "Indigo Paper"),
    DARK("다크", "Obsidian Prism")
}

enum class ReaderViewMode(val labelKo: String) {
    REFLOW("텍스트"),
    ORIGINAL("원본")
}

enum class SleepTimerMode(val labelKo: String, val durationMinutes: Int? = null) {
    OFF("꺼짐"),
    MIN_15("15분 후 정지", 15),
    MIN_30("30분 후 정지", 30),
    MIN_45("45분 후 정지", 45),
    MIN_60("60분 후 정지", 60),
    END_OF_PARAGRAPH("현재 문단 끝 정지"),
    END_OF_CHAPTER("현재 챕터 끝 정지")
}

enum class TableMathMode(val labelKo: String, val descKo: String) {
    READ_ALL("그대로 읽기", "표 숫자와 수식 기호를 원문 그대로 읽습니다"),
    CAPTION_ONLY("캡션만 읽기", "표·그림 제목(Table 1, 표 1 등)만 읽고 숫자 나열·깨진 수식은 건너뜁니다"),
    SKIP_ALL("모두 건너뛰기", "표 데이터와 수식 구간을 모두 생략합니다")
}

enum class HighlightColor(val labelKo: String, val hex: Long) {
    YELLOW("노랑", 0xFFFDE047),
    GREEN("초록", 0xFF86EFAC),
    BLUE("파랑", 0xFF93C5FD),
    PINK("분홍", 0xFFF9A8D4),
    ORANGE("주황", 0xFFFDBA74),
    RED("빨강", 0xFFFCA5A5)
}

@Serializable
data class CropMargins(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    val isDefault: Boolean
        get() = left <= 0.005f && top <= 0.005f && right >= 0.995f && bottom >= 0.995f
}

data class AnnotationItem(
    val id: Long = 0L,
    val documentId: String,
    val paragraphIndex: Int,
    val sentenceIndex: Int,
    val quoteText: String,
    val color: HighlightColor = HighlightColor.YELLOW,
    val noteText: String? = null,
    val voiceMemoPath: String? = null,
    val voiceDurationMs: Long = 0L,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

enum class SpeechLanguage(val localeTag: String, val labelKo: String) {
    KOREAN("ko-KR", "한국어"),
    ENGLISH("en-US", "English")
}

@Serializable
data class TextRect(
    val pageIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

@Serializable
data class FootnoteRef(
    val number: String,
    val charOffset: Int
)

@Serializable
data class FootnoteItem(
    val number: String,
    val text: String,
    val pageIndex: Int? = null,
    val rects: List<TextRect> = emptyList()
)

@Serializable
data class TocEntry(
    val title: String,
    val level: Int,
    val paragraphIndex: Int,
    val pageIndex: Int? = null
)

@Serializable
data class ParagraphBlock(
    val index: Int,
    val text: String,
    val isHeading: Boolean = false,
    val headingLevel: Int = 0,
    val pageIndex: Int? = null,
    val rects: List<TextRect> = emptyList(),
    val charRects: List<TextRect?> = emptyList(),
    val footnoteRefs: List<FootnoteRef> = emptyList(),
    val isReferenceSection: Boolean = false,
    val isTableContent: Boolean = false
)

data class ParsedDocument(
    val id: String,
    val title: String,
    val format: DocumentFormat,
    val localFilePath: String? = null,
    val paragraphs: List<ParagraphBlock>,
    val footnotes: Map<String, FootnoteItem>,
    val toc: List<TocEntry>,
    val pageCount: Int = 1,
    val richHtml: String? = null
)

@Serializable
data class PronunciationRule(
    val id: Long = 0L,
    val pattern: String,
    val replacement: String,
    val isRegex: Boolean = false,
    val enabled: Boolean = true
)

@Serializable
data class SmartFilterConfig(
    val stripHanjaInParentheses: Boolean = true,
    val skipInlineCitations: Boolean = true,
    val normalizeAcademicAbbr: Boolean = true,
    val stopAtReferences: Boolean = true,
    val tableMathMode: TableMathMode = TableMathMode.CAPTION_ONLY,
    val pronunciationRules: List<PronunciationRule> = emptyList()
)

@Serializable
data class TtsSettings(
    val enginePackage: String? = null,
    val koreanVoiceName: String? = null,
    val englishVoiceName: String? = null,
    val autoSwitchLanguage: Boolean = true,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val volume: Float = 1.0f,
    val footnoteMode: FootnoteMode = FootnoteMode.INLINE_READ,
    val announceFootnoteCue: Boolean = true,
    val distinctFootnoteTone: Boolean = true,
    val googleCloudApiKey: String = "",
    val azureSpeechKey: String = "",
    val azureSpeechRegion: String = "koreacentral",
    val customTtsBaseUrl: String = "",
    val customTtsApiKey: String = "",
    val customTtsModel: String = "tts-1",
    val customTtsVoice: String = "alloy"
)

data class SpeechSegment(
    val id: String,
    val paragraphIndex: Int,
    val sentenceIndexInParagraph: Int,
    val displayText: String,
    val spokenText: String,
    val startOffset: Int = 0,
    val endOffset: Int = 0,
    val rects: List<TextRect> = emptyList(),
    val isHeading: Boolean = false,
    val headingLevel: Int = 0,
    val isFootnote: Boolean = false,
    val footnoteNumber: String? = null,
    val language: SpeechLanguage = SpeechLanguage.KOREAN,
    val isReferenceSection: Boolean = false,
    val footnoteRefs: List<String> = emptyList(),
    val pageIndex: Int? = null
)

data class TtsEngineInfo(
    val packageName: String,
    val label: String
)

data class VoiceOption(
    val name: String,
    val displayName: String,
    val localeTag: String,
    val language: SpeechLanguage,
    val isNetwork: Boolean,
    val quality: Int
)
