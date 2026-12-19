export type DocumentFormat = 'PDF' | 'DOCX' | 'HWPX' | 'SAMPLE';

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

export type HighlightColor = 'YELLOW' | 'GREEN' | 'BLUE' | 'PINK';

export const HIGHLIGHT_HEX: Record<HighlightColor, string> = {
  YELLOW: '#FDE047',
  GREEN: '#86EFAC',
  BLUE: '#93C5FD',
  PINK: '#F9A8D4',
};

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
  koreanVoiceName: string | null;
  englishVoiceName: string | null;
  autoSwitchLanguage: boolean;
  speechRate: number;
  pitch: number;
  volume: number;
  footnoteMode: FootnoteMode;
  announceFootnoteCue: boolean;
  distinctFootnoteTone: boolean;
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
  koreanVoiceName: null,
  englishVoiceName: null,
  autoSwitchLanguage: true,
  speechRate: 1.0,
  pitch: 1.0,
  volume: 1.0,
  footnoteMode: 'INLINE_READ',
  announceFootnoteCue: true,
  distinctFootnoteTone: true,
};
