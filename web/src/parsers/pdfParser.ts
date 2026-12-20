import * as pdfjsLib from 'pdfjs-dist';
import pdfjsWorker from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import type { FootnoteItem, ParagraphBlock, ParsedDocument, TextRect, TocEntry } from '../types/document';
import { detectHeadingLevel, isReferenceHeading } from '../core/smartFilter';

pdfjsLib.GlobalWorkerOptions.workerSrc = pdfjsWorker;

interface RawSpan {
  text: string;
  left: number;
  top: number;
  right: number;
  bottom: number;
  fontSize: number;
  pageIndex: number;
}

interface GroupedLine {
  pageIndex: number;
  top: number;
  bottom: number;
  left: number;
  right: number;
  fontSize: number;
  spans: RawSpan[];
  text: string;
}

function buildLine(spans: RawSpan[]): GroupedLine {
  spans.sort((a, b) => a.left - b.left);
  let text = '';
  let prevRight = spans[0].left;
  let maxFont = 0;
  for (let i = 0; i < spans.length; i++) {
    const s = spans[i];
    if (i > 0) {
      const gap = s.left - prevRight;
      if (gap > 0.004 && !text.endsWith(' ') && !s.text.startsWith(' ')) {
        text += ' ';
      }
    }
    text += s.text;
    prevRight = Math.max(prevRight, s.right);
    maxFont = Math.max(maxFont, s.fontSize);
  }
  return {
    pageIndex: spans[0].pageIndex,
    top: Math.min(...spans.map((s) => s.top)),
    bottom: Math.max(...spans.map((s) => s.bottom)),
    left: Math.min(...spans.map((s) => s.left)),
    right: Math.max(...spans.map((s) => s.right)),
    fontSize: maxFont,
    spans,
    text: text.replace(/\s{2,}/g, ' ').trim(),
  };
}

function groupIntoLines(spans: RawSpan[]): GroupedLine[] {
  if (spans.length === 0) return [];
  const sorted = [...spans].sort((a, b) => a.top - b.top || a.left - b.left);
  const buckets: RawSpan[][] = [];
  for (const s of sorted) {
    const last = buckets[buckets.length - 1];
    if (last && Math.abs(last[0].top - s.top) < 0.012) {
      last.push(s);
    } else {
      buckets.push([s]);
    }
  }
  return buckets.map(buildLine).filter((l) => l.text.length > 0);
}

/** Sort lines for 2-column academic PDFs if a clear gutter exists. */
function sortLinesByColumns(lines: GroupedLine[]): GroupedLine[] {
  if (lines.length < 6) return lines;
  const leftCol = lines.filter((l) => l.right < 0.51);
  const rightCol = lines.filter((l) => l.left > 0.49);
  if (leftCol.length >= 3 && rightCol.length >= 3 && leftCol.length + rightCol.length >= lines.length * 0.55) {
    const fullWidth = lines.filter((l) => l.right >= 0.51 && l.left <= 0.49);
    const header = fullWidth.filter((l) => l.top < 0.28).sort((a, b) => a.top - b.top);
    const footer = fullWidth.filter((l) => l.top >= 0.28).sort((a, b) => a.top - b.top);
    leftCol.sort((a, b) => a.top - b.top);
    rightCol.sort((a, b) => a.top - b.top);
    return [...header, ...leftCol, ...rightCol, ...footer];
  }
  return [...lines].sort((a, b) => a.top - b.top);
}

export async function parsePdfFile(file: File): Promise<ParsedDocument> {
  const buffer = await file.arrayBuffer();
  const rawBytes = new Uint8Array(buffer);
  const loadingTask = pdfjsLib.getDocument({ data: rawBytes.slice() });
  const pdf = await loadingTask.promise;

  const paragraphs: ParagraphBlock[] = [];
  const footnotes: Record<string, FootnoteItem> = {};
  const toc: TocEntry[] = [];
  let inReferenceSection = false;
  let paraIndex = 0;

  for (let p = 1; p <= pdf.numPages; p++) {
    const page = await pdf.getPage(p);
    const viewport = page.getViewport({ scale: 1 });
    const content = await page.getTextContent();

    const rawSpans: RawSpan[] = [];
    for (const item of content.items) {
      if (!('str' in item) || !item.str.trim()) continue;
      const tx = item.transform;
      const x = tx[4];
      const y = tx[5];
      const h = Math.max(Math.abs(tx[3]), Math.abs(item.height || 0), 8);
      const w = Math.max(item.width || 0, 2);

      const left = Math.max(0, Math.min(1, x / viewport.width));
      const right = Math.max(left, Math.min(1, (x + w) / viewport.width));
      const top = Math.max(0, Math.min(1, (viewport.height - y - h) / viewport.height));
      const bottom = Math.max(top, Math.min(1, (viewport.height - y) / viewport.height));

      rawSpans.push({
        text: item.str,
        left,
        top,
        right,
        bottom,
        fontSize: h,
        pageIndex: p - 1,
      });
    }

    const lines = sortLinesByColumns(groupIntoLines(rawSpans));
    if (lines.length === 0) continue;

    // Estimate median font size on page for footnote heuristic
    const fontSizes = lines.map((l) => l.fontSize).sort((a, b) => a - b);
    const medianFont = fontSizes[Math.floor(fontSizes.length / 2)] || 10;

    // Merge consecutive lines into paragraphs
    let currentLines: GroupedLine[] = [];
    const flushParagraph = () => {
      if (currentLines.length === 0) return;
      const text = currentLines.map((l) => l.text).join(' ').replace(/-\s+/g, '').replace(/\s{2,}/g, ' ').trim();
      if (!text) {
        currentLines = [];
        return;
      }

      const firstRect: TextRect = {
        pageIndex: p - 1,
        left: Math.min(...currentLines.map((l) => l.left)),
        top: Math.min(...currentLines.map((l) => l.top)),
        right: Math.max(...currentLines.map((l) => l.right)),
        bottom: Math.max(...currentLines.map((l) => l.bottom)),
      };
      const rects: TextRect[] = currentLines.map((l) => ({
        pageIndex: p - 1,
        left: l.left,
        top: l.top,
        right: l.right,
        bottom: l.bottom,
      }));

      // Filter standalone page numbers (e.g. "5", "- 5 -", "page 5")
      if (/^\s*[-–—]?\s*(?:page\s*)?\d{1,4}\s*[-–—]?\s*$/i.test(text) && (firstRect.top < 0.08 || firstRect.bottom > 0.90)) {
        currentLines = [];
        return;
      }

      // Bottom-of-page small-font footnote detection (numeric + asterisk/symbol)
      const symbolFnMatch = text.match(/^(\*\*\*|\*\*|\*|†|‡)\s*(.+)$/);
      const numFnMatch = text.match(/^(\d{1,3})\)\s+(.+)$/) || text.match(/^(\d{1,3})\.\s+(.+)$/);
      const fnMatch = symbolFnMatch || numFnMatch;
      const isSymbolFootnote = Boolean(symbolFnMatch);
      const minTop = isSymbolFootnote ? 0.52 : 0.65;
      const maxFontRatio = isSymbolFootnote ? 0.98 : 0.94;
      if (fnMatch && firstRect.top > minTop && currentLines[0].fontSize <= medianFont * maxFontRatio) {
        footnotes[fnMatch[1]] = {
          number: fnMatch[1],
          text: fnMatch[2].trim(),
          pageIndex: p - 1,
          rects,
        };
        currentLines = [];
        return;
      }

      if (isReferenceHeading(text)) {
        inReferenceSection = true;
      }
      const lineFont = currentLines[0].fontSize;
      const isLargeShortHeading =
        !inReferenceSection &&
        lineFont >= medianFont * 1.16 &&
        text.length >= 2 &&
        text.length <= 60 &&
        !/[.?!。？！]$/.test(text);
      const regexHeadingLevel = inReferenceSection
        ? (isReferenceHeading(text) ? 1 : 0)
        : detectHeadingLevel(text);
      const headingLevel = regexHeadingLevel || (isLargeShortHeading ? 1 : 0);
      const isHeading = headingLevel > 0;

      // Cross-page paragraph continuation: if previous paragraph ended without terminal punctuation
      // and this block is NOT a heading, merge them seamlessly (fixes "지적한" + "다. 그러나..." split).
      const prevPara = paragraphs[paragraphs.length - 1];
      if (
        prevPara &&
        !prevPara.isHeading &&
        !isHeading &&
        (prevPara.pageIndex ?? -1) < p - 1 &&
        !/[.?!。？！]$/.test(prevPara.text.trim()) &&
        !/^([ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩ\d]+[.)]|[-•·])/.test(text)
      ) {
        const joiner = /^[가-힣]/.test(text) && /[가-힣]$/.test(prevPara.text) ? '' : ' ';
        prevPara.text = `${prevPara.text}${joiner}${text}`;
        prevPara.rects = [...(prevPara.rects ?? []), ...rects];
        currentLines = [];
        return;
      }

      const block: ParagraphBlock = {
        index: paraIndex++,
        text,
        isHeading,
        headingLevel,
        pageIndex: p - 1,
        rects,
        isReferenceSection: inReferenceSection,
      };
      paragraphs.push(block);

      if (isHeading) {
        toc.push({
          title: text,
          level: headingLevel,
          paragraphIndex: block.index,
          pageIndex: p - 1,
        });
      }
      currentLines = [];
    };

    for (let i = 0; i < lines.length; i++) {
      const line = lines[i];
      if (currentLines.length === 0) {
        currentLines.push(line);
        continue;
      }
      const prev = currentLines[currentLines.length - 1];
      const sameCol = Math.abs(prev.left - line.left) < 0.14;
      const vGap = line.top - prev.bottom;
      const lineH = Math.max(0.012, prev.bottom - prev.top);
      const prevHeading = detectHeadingLevel(prev.text) > 0;
      const curHeading = detectHeadingLevel(line.text) > 0;
      const startsNewFootnote =
        line.top > 0.52 &&
        (/^(\*\*\*|\*\*|\*|†|‡)\s+\S/.test(line.text) || /^\d{1,3}\)\s+\S/.test(line.text));

      if (!sameCol || vGap > lineH * 1.15 || vGap < -0.02 || prevHeading || curHeading || startsNewFootnote) {
        flushParagraph();
      }
      currentLines.push(line);
    }
    flushParagraph();
  }

  // Attach unreferenced asterisk/symbol footnotes (*, **, ***, †, ‡) from page 1
  // directly to the paper title or author name paragraph so they are read right after title/author.
  const symbolOrder = ['*', '**', '***', '†', '‡'];
  const alreadyReferenced = new Set<string>();
  for (const para of paragraphs) {
    for (const ref of para.footnoteRefs ?? []) alreadyReferenced.add(ref.number);
  }
  const page0Paras = paragraphs.filter((para) => (para.pageIndex ?? 0) === 0);
  if (page0Paras.length > 0) {
    for (const sym of symbolOrder) {
      if (!footnotes[sym] || alreadyReferenced.has(sym)) continue;
      // 1) Try to find an explicit marker in a page-1 paragraph
      const explicit = page0Paras.find((para) => para.text.includes(sym));
      if (explicit) {
        explicit.footnoteRefs = explicit.footnoteRefs ?? [];
        explicit.footnoteRefs.push({ number: sym, charOffset: explicit.text.indexOf(sym) });
        alreadyReferenced.add(sym);
        continue;
      }
      // 2) Fallback: '*' attaches to title (first para), '**' / others attach to author (second para if available)
      const targetPara =
        sym === '*' ? page0Paras[0] : (page0Paras[1] ?? page0Paras[0]);
      targetPara.footnoteRefs = targetPara.footnoteRefs ?? [];
      targetPara.footnoteRefs.push({ number: sym, charOffset: targetPara.text.length });
      alreadyReferenced.add(sym);
    }
  }

  const title = file.name.replace(/\.pdf$/i, '') || 'PDF 문서';
  return {
    id: `pdf_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
    title,
    format: 'PDF',
    paragraphs,
    footnotes,
    toc,
    pageCount: pdf.numPages,
    rawFileData: rawBytes,
  };
}
