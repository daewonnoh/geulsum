export type DocumentFormat = 'PDF' | 'DOCX' | 'HWPX' | 'EPUB' | 'MARKDOWN' | 'TXT' | 'SAMPLE';

export type FootnoteMode = 'INLINE_READ' | 'TAP_ONLY' | 'SKIP';

export const FOOTNOTE_MODE_LABELS: Record<FootnoteMode, { label: string; short: string }> = {
  INLINE_READ: { label: '바로 이어서 읽기', short: '각주 이어서' },
  TAP_ONLY: { label: '터치 시 읽기', short: '각주 터치' },
  SKIP: { label: '각주 건너뛰기', short: '각주 생략' },
};

export type ReaderThemeMode = 'LIGHT' | 'SEPIA' | 'DARK';

export const THEME_MODE_LABELS: Record<ReaderThemeMode, string> = {
  LIGHT: '라이트',
  SEPIA: '페이퍼',
  DARK: '다크',
};

export type ReaderViewMode = 'REFLOW' | 'ORIGINAL' | 'SPLIT';

export type TableMathMode = 'READ_ALL' | 'CAPTION_ONLY' | 'SKIP_ALL';

export const TABLE_MATH_MODE_LABELS: Record<TableMathMode, string> = {
  READ_ALL: '그대로 읽기',
  CAPTION_ONLY: '캡션만 읽기',
  SKIP_ALL: '모두 건너뛰기',
};

export type SleepTimerMode =
  | 'OFF'
  | 'MIN_15'
  | 'MIN_30'
  | 'MIN_45'
  | 'MIN_60'
  | 'END_OF_PARAGRAPH'
  | 'END_OF_CHAPTER';

export type SpeechLanguage = 'ko-KR' | 'en-US';

export type TtsEngineId =
  | 'web-speech'
  | 'supertonic'
  | 'supertonic-2'
  | 'google-cloud'
  | 'azure-speech'
  | 'custom-openai';

export const TTS_ENGINE_LABELS: Record<TtsEngineId, { label: string; desc: string }> = {
  'web-speech': { label: '브라우저 기본 음성', desc: '설치 없음 · 즉시 실행 (Web Speech API)' },
  supertonic: { label: 'Supertonic 3 (오프라인 기본)', desc: '10성우 · 31개 언어 · 약 380MB 1회 다운로드' },
  'supertonic-2': { label: 'Supertonic 2 (오프라인 경량)', desc: '10성우 · 한·영 · 약 251MB 1회 다운로드' },
  'google-cloud': { label: 'Google Cloud TTS', desc: '월 100만 자 무료 (API 키 직접 입력)' },
  'azure-speech': { label: 'Azure AI Speech', desc: '월 50만 자 무료 (API 키 직접 입력)' },
  'custom-openai': { label: '커스텀 OpenAI 호환 서버', desc: 'CosyVoice / Kokoro 등 로컬 서버 연결' },
};

export interface SupertonicVoiceInfo {
  id: string;
  label: string;
  gender: 'F' | 'M';
}

export const SUPERTONIC_VOICES: SupertonicVoiceInfo[] = [
  { id: 'F1', label: 'F1 (여성 · 차분한 낭독)', gender: 'F' },
  { id: 'F2', label: 'F2 (여성 · 밝은 톤)', gender: 'F' },
  { id: 'F3', label: 'F3 (여성 · 또렷한 발성)', gender: 'F' },
  { id: 'F4', label: 'F4 (여성 · 부드러운 톤)', gender: 'F' },
  { id: 'F5', label: 'F5 (여성 · 안정적 내레이션)', gender: 'F' },
  { id: 'M1', label: 'M1 (남성 · 차분한 낭독)', gender: 'M' },
  { id: 'M2', label: 'M2 (남성 · 중저음)', gender: 'M' },
  { id: 'M3', label: 'M3 (남성 · 밝은 톤)', gender: 'M' },
  { id: 'M4', label: 'M4 (남성 · 또렷한 발성)', gender: 'M' },
  { id: 'M5', label: 'M5 (남성 · 안정적 내레이션)', gender: 'M' },
];

export type HighlightColor = 'YELLOW' | 'GREEN' | 'BLUE' | 'PINK';

export const HIGHLIGHT_HEX: Record<HighlightColor, string> = {
  YELLOW: '#FDE047',
  GREEN: '#86EFAC',
  BLUE: '#93C5FD',
  PINK: '#F9A8D4',
};

export const HIGHLIGHT_LABELS: Record<HighlightColor, string> = {
  YELLOW: '노랑',
  GREEN: '초록',
  BLUE: '파랑',
  PINK: '분홍',
};

export interface AnnotationItem {
  id: string;
  documentId: string;
  paragraphIndex: number;
  segmentIndex: number;
  quoteText: string;
  color: HighlightColor;
  noteText?: string;
  createdAtEpochMs: number;
}

export interface TextRect {
  pageIndex: number;
  left: number;
  top: number;
  right: number;
  bottom: number;
}

export interface FootnoteRef {
  number: string;
  charOffset: number;
}

export interface FootnoteItem {
  number: string;
  text: string;
  pageIndex?: number | null;
  rects?: TextRect[];
}

export interface TocEntry {
  title: string;
  level: number;
  paragraphIndex: number;
  pageIndex?: number | null;
}

export interface ParagraphBlock {
  index: number;
  text: string;
  isHeading?: boolean;
  headingLevel?: number;
  pageIndex?: number | null;
  rects?: TextRect[];
  charRects?: (TextRect | null)[];
  footnoteRefs?: FootnoteRef[];
  isReferenceSection?: boolean;
  isTableContent?: boolean;
}

export interface ParsedDocument {
  id: string;
  title: string;
  format: DocumentFormat;
  paragraphs: ParagraphBlock[];
  footnotes: Record<string, FootnoteItem>;
  toc: TocEntry[];
  pageCount: number;
  /** Optional raw file blob URL or Uint8Array for original PDF canvas rendering */
  rawFileData?: Uint8Array;
}

export interface PronunciationRule {
  id: number;
  pattern: string;
  replacement: string;
  isRegex: boolean;
  enabled: boolean;
}

export interface SmartFilterConfig {
  stripHanjaInParentheses: boolean;
  skipInlineCitations: boolean;
  normalizeAcademicAbbr: boolean;
  stopAtReferences: boolean;
  tableMathMode: TableMathMode;
  pronunciationRules: PronunciationRule[];
}

export interface TtsSettings {
  engineId: TtsEngineId;
  koreanVoiceName: string | null;
  englishVoiceName: string | null;
  supertonicKoVoice: string;
  supertonicEnVoice: string;
  autoSwitchLanguage: boolean;
  speechRate: number;
  pitch: number;
  volume: number;
  footnoteMode: FootnoteMode;
  announceFootnoteCue: boolean;
  distinctFootnoteTone: boolean;
  googleCloudApiKey: string;
  azureSpeechKey: string;
  azureSpeechRegion: string;
  customTtsBaseUrl: string;
  customTtsApiKey: string;
  customTtsModel: string;
  customTtsVoice: string;
}

export interface SpeechSegment {
  id: string;
  paragraphIndex: number;
  sentenceIndexInParagraph: number;
  displayText: string;
  spokenText: string;
  startOffset: number;
  endOffset: number;
  rects: TextRect[];
  isHeading: boolean;
  headingLevel: number;
  isFootnote: boolean;
  footnoteNumber: string | null;
  language: SpeechLanguage;
  isReferenceSection: boolean;
  footnoteRefs: string[];
  pageIndex: number | null;
}

export const DEFAULT_SMART_FILTER: SmartFilterConfig = {
  stripHanjaInParentheses: true,
  skipInlineCitations: true,
  normalizeAcademicAbbr: true,
  stopAtReferences: true,
  tableMathMode: 'CAPTION_ONLY',
  pronunciationRules: [],
};

export const DEFAULT_TTS_SETTINGS: TtsSettings = {
  engineId: 'web-speech',
  koreanVoiceName: null,
  englishVoiceName: null,
  supertonicKoVoice: 'F1',
  supertonicEnVoice: 'F1',
  autoSwitchLanguage: true,
  speechRate: 1.0,
  pitch: 1.0,
  volume: 1.0,
  footnoteMode: 'INLINE_READ',
  announceFootnoteCue: true,
  distinctFootnoteTone: true,
  googleCloudApiKey: '',
  azureSpeechKey: '',
  azureSpeechRegion: 'koreacentral',
  customTtsBaseUrl: '',
  customTtsApiKey: '',
  customTtsModel: 'tts-1',
  customTtsVoice: 'alloy',
};
