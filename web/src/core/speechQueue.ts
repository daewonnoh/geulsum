import type {
  FootnoteMode,
  ParsedDocument,
  SmartFilterConfig,
  SpeechSegment,
  TextRect,
} from '../types/document';
import {
  detectLanguage,
  processForSpeech,
  shouldSkipForTableMath,
} from './smartFilter';

const ABBREVIATION_ENDINGS = [
  'et al.', 'dr.', 'prof.', 'mr.', 'mrs.', 'ms.', 'fig.', 'tab.',
  'eq.', 'p.', 'pp.', 'cf.', 'e.g.', 'i.e.', 'vs.', 'no.', 'vol.',
  'ibid.', 'cit.', 'st.', 'jr.', 'sr.',
];

const CLOSING_CHARS = new Set(['"', "'", '”', '’', ')', ']', '」', '』']);
const TERMINAL_CHARS = new Set(['.', '?', '!', '。', '？', '！']);

export interface SentenceSpan {
  text: string;
  startOffset: number;
  endOffset: number;
}

function isDecimalOrNumberList(text: string, dotIdx: number): boolean {
  const prev = dotIdx > 0 ? text[dotIdx - 1] : '';
  const next = dotIdx + 1 < text.length ? text[dotIdx + 1] : '';
  if (/\d/.test(prev) && /\d/.test(next)) return true;
  const prefix = text.slice(0, dotIdx).trim();
  if (prefix.length > 0 && prefix.length <= 4 && /^[\dⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩIVX]+$/.test(prefix)) {
    return true;
  }
  return false;
}

function endsWithAbbreviation(text: string, dotIdx: number): boolean {
  const windowStart = Math.max(0, dotIdx - 10);
  const suffix = text.slice(windowStart, dotIdx + 1).toLowerCase();
  return ABBREVIATION_ENDINGS.some((abbr) => suffix.endsWith(abbr));
}

export function splitSentences(text: string): SentenceSpan[] {
  if (!text.trim()) return [];
  const spans: SentenceSpan[] = [];
  let start = 0;
  let i = 0;
  const len = text.length;

  while (i < len) {
    const ch = text[i];
    if (TERMINAL_CHARS.has(ch)) {
      let end = i + 1;
      while (end < len && CLOSING_CHARS.has(text[end])) end++;
      const isEndOrSpace = end >= len || /\s/.test(text[end]);
      const shouldSplit =
        isEndOrSpace &&
        !(ch === '.' && isDecimalOrNumberList(text, i)) &&
        !(ch === '.' && endsWithAbbreviation(text, i));

      if (shouldSplit) {
        const piece = text.slice(start, end).trim();
        if (piece.length > 0) {
          spans.push({ text: piece, startOffset: start, endOffset: end });
        }
        start = end;
        while (start < len && /\s/.test(text[start])) start++;
        i = start;
        continue;
      }
    }
    i++;
  }

  if (start < len) {
    const tail = text.slice(start).trim();
    if (tail.length > 0) {
      spans.push({ text: tail, startOffset: start, endOffset: len });
    }
  }
  return spans;
}

function sliceRectsForRange(
  charRects: (TextRect | null)[],
  startOffset: number,
  endOffset: number,
): TextRect[] {
  const out: TextRect[] = [];
  const s = Math.max(0, startOffset);
  const e = Math.min(charRects.length, endOffset);
  for (let i = s; i < e; i++) {
    const r = charRects[i];
    if (!r) continue;
    const prev = out[out.length - 1];
    if (
      prev &&
      prev.pageIndex === r.pageIndex &&
      Math.abs(prev.top - r.top) < 0.015 &&
      Math.abs(prev.bottom - r.bottom) < 0.015
    ) {
      prev.left = Math.min(prev.left, r.left);
      prev.right = Math.max(prev.right, r.right);
      prev.top = Math.min(prev.top, r.top);
      prev.bottom = Math.max(prev.bottom, r.bottom);
    } else {
      out.push({ ...r });
    }
  }
  return out;
}

export function buildSpeechQueue(
  document: ParsedDocument,
  footnoteMode: FootnoteMode,
  filterConfig: SmartFilterConfig,
  announceFootnoteCue = true,
): SpeechSegment[] {
  const segments: SpeechSegment[] = [];
  let seq = 0;

  for (const para of document.paragraphs) {
    if (
      !para.isHeading &&
      shouldSkipForTableMath(
        para.text,
        Boolean(para.isTableContent),
        filterConfig.tableMathMode,
      )
    ) {
      continue;
    }

    const spans = para.isHeading
      ? [{ text: para.text, startOffset: 0, endOffset: para.text.length }]
      : splitSentences(para.text);

    spans.forEach((span, sentIdx) => {
      const refs = (para.footnoteRefs ?? [])
        .filter(
          (ref) =>
            (ref.charOffset >= span.startOffset && ref.charOffset <= span.endOffset) ||
            (sentIdx === spans.length - 1 && ref.charOffset >= span.startOffset),
        )
        .map((r) => r.number);
      const sentenceRefs = [...new Set(refs)];

      const language = detectLanguage(span.text);
      const spoken = processForSpeech(span.text, filterConfig, language);

      if (spoken.length > 0) {
        const sentRects =
          para.charRects && para.charRects.length > 0
            ? sliceRectsForRange(para.charRects, span.startOffset, span.endOffset)
            : para.rects ?? [];

        segments.push({
          id: `seg_${seq++}`,
          paragraphIndex: para.index,
          sentenceIndexInParagraph: sentIdx,
          displayText: span.text,
          spokenText: spoken,
          startOffset: span.startOffset,
          endOffset: span.endOffset,
          rects: sentRects,
          isHeading: Boolean(para.isHeading),
          headingLevel: para.headingLevel ?? 0,
          isFootnote: false,
          footnoteNumber: null,
          language,
          isReferenceSection: Boolean(para.isReferenceSection),
          footnoteRefs: footnoteMode === 'SKIP' ? [] : sentenceRefs,
          pageIndex: sentRects[0]?.pageIndex ?? para.pageIndex ?? null,
        });
      }

      if (footnoteMode === 'INLINE_READ' && sentenceRefs.length > 0) {
        for (const fnNum of sentenceRefs) {
          const fnItem = document.footnotes[fnNum];
          if (!fnItem) continue;
          const fnLang = detectLanguage(fnItem.text);
          const fnProcessed = processForSpeech(fnItem.text, filterConfig, fnLang);
          if (!fnProcessed) continue;

          const isSymbolFn = /^(\*+|†|‡)$/.test(fnNum);
          const fnLabelKo =
            fnNum === '*'
              ? '별표 각주'
              : fnNum === '**'
                ? '별표 두 개 각주'
                : isSymbolFn
                  ? `각주`
                  : `각주 ${fnNum}번`;
          const fnLabelEn = isSymbolFn ? 'Footnote' : `Footnote ${fnNum}`;
          const fnSpoken = announceFootnoteCue
            ? fnLang === 'ko-KR'
              ? `${fnLabelKo}. ${fnProcessed} 각주 끝.`
              : `${fnLabelEn}. ${fnProcessed} End of footnote.`
            : fnProcessed;

          segments.push({
            id: `seg_${seq++}`,
            paragraphIndex: para.index,
            sentenceIndexInParagraph: sentIdx,
            displayText: `[각주 ${fnNum}] ${fnItem.text}`,
            spokenText: fnSpoken,
            startOffset: span.startOffset,
            endOffset: span.endOffset,
            rects: fnItem.rects ?? [],
            isHeading: false,
            headingLevel: 0,
            isFootnote: true,
            footnoteNumber: fnNum,
            language: fnLang,
            isReferenceSection: Boolean(para.isReferenceSection),
            footnoteRefs: [],
            pageIndex: fnItem.pageIndex ?? para.pageIndex ?? null,
          });
        }
      }
    });
  }

  return segments;
}
