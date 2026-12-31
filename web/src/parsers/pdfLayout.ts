import type { FootnoteItem, ParagraphBlock, TextRect, TocEntry } from '../types/document';
import { detectHeadingLevel, isReferenceHeading } from '../core/smartFilter';

export interface RawSpan {
  text: string;
  left: number;
  top: number;
  right: number;
  bottom: number;
  fontSize: number;
  pageIndex: number;
  /** Font size normalized by page width (fontSize / pageWidth). Optional fallback uses 600pt width. */
  fontNorm?: number;
}

export interface GroupedLine {
  pageIndex: number;
  top: number;
  bottom: number;
  left: number;
  right: number;
  fontSize: number;
  spans: RawSpan[];
  text: string;
}

export interface ColumnGutter {
  splitX: number;
  gutterLeft: number;
  gutterRight: number;
  pairedRows: number;
  strong: boolean;
}

function clamp(v: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, v));
}

function buildLine(spans: RawSpan[]): GroupedLine {
  const ordered = [...spans].sort((a, b) => a.left - b.left);
  let text = '';
  let prevRight = ordered[0].left;
  let maxFont = 0;
  for (let i = 0; i < ordered.length; i++) {
    const s = ordered[i];
    if (i > 0) {
      const gap = s.left - prevRight;
      if (gap > 0.0035 && !text.endsWith(' ') && !s.text.startsWith(' ')) {
        text += ' ';
      }
    }
    text += s.text;
    prevRight = Math.max(prevRight, s.right);
    maxFont = Math.max(maxFont, s.fontSize);
  }
  return {
    pageIndex: ordered[0].pageIndex,
    top: Math.min(...ordered.map((s) => s.top)),
    bottom: Math.max(...ordered.map((s) => s.bottom)),
    left: Math.min(...ordered.map((s) => s.left)),
    right: Math.max(...ordered.map((s) => s.right)),
    fontSize: maxFont,
    spans: ordered,
    text: text.replace(/\s{2,}/g, ' ').trim(),
  };
}

/**
 * Group spans on the same horizontal baseline into line segments without merging across column gutters.
 * Any horizontal gap >= splitThreshold (1.4%..2.2% of page width, scaled by font size) splits the row
 * into separate segments so left-column and right-column text are never fused before gutter detection.
 */
export function groupSpansIntoLineSegments(spans: RawSpan[]): GroupedLine[] {
  if (spans.length === 0) return [];
  const sorted = [...spans].sort((a, b) => {
    const midA = (a.top + a.bottom) * 0.5;
    const midB = (b.top + b.bottom) * 0.5;
    return midA - midB || a.left - b.left;
  });

  const yBuckets: RawSpan[][] = [];
  for (const s of sorted) {
    const sMid = (s.top + s.bottom) * 0.5;
    const sH = Math.max(0.01, s.bottom - s.top);
    let placed = false;
    for (let i = yBuckets.length - 1; i >= Math.max(0, yBuckets.length - 4); i--) {
      const ref = yBuckets[i][0];
      const refMid = (ref.top + ref.bottom) * 0.5;
      const refH = Math.max(0.01, ref.bottom - ref.top);
      if (Math.abs(sMid - refMid) <= Math.max(sH, refH) * 0.55) {
        yBuckets[i].push(s);
        placed = true;
        break;
      }
    }
    if (!placed) {
      yBuckets.push([s]);
    }
  }

  const segments: GroupedLine[] = [];
  for (const bucket of yBuckets) {
    bucket.sort((a, b) => a.left - b.left);
    const fontNorms = bucket
      .map((s) => s.fontNorm ?? clamp(s.fontSize / 600, 0.008, 0.04))
      .sort((a, b) => a - b);
    const rowFontNorm = fontNorms[Math.floor(fontNorms.length / 2)] ?? 0.016;
    const splitThreshold = clamp(rowFontNorm * 1.15, 0.014, 0.022);

    let current: RawSpan[] = [bucket[0]];
    let curRight = bucket[0].right;
    for (let i = 1; i < bucket.length; i++) {
      const next = bucket[i];
      const gap = next.left - curRight;
      if (gap >= splitThreshold) {
        const built = buildLine(current);
        if (built.text.length > 0) segments.push(built);
        current = [next];
        curRight = next.right;
      } else {
        current.push(next);
        curRight = Math.max(curRight, next.right);
      }
    }
    const built = buildLine(current);
    if (built.text.length > 0) segments.push(built);
  }

  return segments;
}

/**
 * Dynamically detect a 2-column vertical gutter across [0.35, 0.65].
 */
export function detectPageGutter(
  lines: GroupedLine[],
  hintSplitX?: number | null,
): ColumnGutter | null {
  if (lines.length < 2) return null;

  const sortedByY = [...lines].sort((a, b) => {
    const midA = (a.top + a.bottom) * 0.5;
    const midB = (b.top + b.bottom) * 0.5;
    return midA - midB || a.left - b.left;
  });

  const rows: GroupedLine[][] = [];
  for (const line of sortedByY) {
    const midY = (line.top + line.bottom) * 0.5;
    const h = Math.max(0.01, line.bottom - line.top);
    const lastRow = rows[rows.length - 1];
    if (lastRow) {
      const ref = lastRow[0];
      const refMidY = (ref.top + ref.bottom) * 0.5;
      const refH = Math.max(0.01, ref.bottom - ref.top);
      if (Math.abs(midY - refMidY) <= Math.max(h, refH) * 0.7) {
        lastRow.push(line);
        continue;
      }
    }
    rows.push([line]);
  }

  interface RowGap {
    rowIdx: number;
    leftEnd: number;
    rightStart: number;
  }
  const rowGaps: RowGap[] = [];
  rows.forEach((row, rowIdx) => {
    if (row.length < 2) return;
    row.sort((a, b) => a.left - b.left);
    for (let i = 0; i < row.length - 1; i++) {
      const l = row[i];
      const r = row[i + 1];
      const gap = r.left - l.right;
      if (gap >= 0.012 && l.right >= 0.3 && l.right <= 0.66 && r.left >= 0.34 && r.left <= 0.7) {
        rowGaps.push({ rowIdx, leftEnd: l.right, rightStart: r.left });
      }
    }
  });

  const candidates: number[] = [];
  for (let x = 0.36; x <= 0.641; x += 0.005) {
    candidates.push(Number(x.toFixed(4)));
  }
  if (hintSplitX != null && hintSplitX >= 0.34 && hintSplitX <= 0.66) {
    candidates.push(hintSplitX);
  }

  let bestX = 0.5;
  let bestPaired = 0;
  let bestCross = Number.MAX_SAFE_INTEGER;
  let bestMargin = -1;
  let bestLeftEnds: number[] = [];
  let bestRightStarts: number[] = [];

  for (const x of candidates) {
    const matchedRows = new Set<number>();
    const leftEnds: number[] = [];
    const rightStarts: number[] = [];
    let marginSum = 0;

    for (const g of rowGaps) {
      if (g.leftEnd <= x + 0.008 && g.rightStart >= x - 0.008) {
        if (!matchedRows.has(g.rowIdx)) {
          matchedRows.add(g.rowIdx);
          leftEnds.push(g.leftEnd);
          rightStarts.push(g.rightStart);
          marginSum += Math.min(x - g.leftEnd, g.rightStart - x);
        }
      }
    }
    const paired = matchedRows.size;
    if (paired === 0) continue;

    let cross = 0;
    for (const l of lines) {
      if (l.left < x - 0.035 && l.right > x + 0.035) cross++;
    }
    const avgMargin = marginSum / paired;

    const isBetter =
      paired !== bestPaired
        ? paired > bestPaired
        : cross !== bestCross
          ? cross < bestCross
          : Math.abs(avgMargin - bestMargin) > 0.001
            ? avgMargin > bestMargin
            : Math.abs(x - 0.5) < Math.abs(bestX - 0.5);

    if (isBetter) {
      bestX = x;
      bestPaired = paired;
      bestCross = cross;
      bestMargin = avgMargin;
      bestLeftEnds = leftEnds;
      bestRightStarts = rightStarts;
    }
  }

  if (bestPaired >= 3) {
    const leftLines = lines.filter((l) => l.right <= bestX + 0.015);
    const rightLines = lines.filter((l) => l.left >= bestX - 0.015);
    const leftMaxW = leftLines.reduce((m, l) => Math.max(m, l.right - l.left), 0);
    const rightMaxW = rightLines.reduce((m, l) => Math.max(m, l.right - l.left), 0);
    const colRatio = (leftLines.length + rightLines.length) / lines.length;
    const strong =
      leftLines.length >= 3 &&
      rightLines.length >= 3 &&
      leftMaxW >= 0.22 &&
      rightMaxW >= 0.22 &&
      (bestPaired >= 5 || colRatio >= 0.42);

    if (strong) {
      const sortedL = [...bestLeftEnds].sort((a, b) => a - b);
      const sortedR = [...bestRightStarts].sort((a, b) => a - b);
      const gLeft = sortedL[Math.floor(sortedL.length / 2)];
      const gRight = sortedR[Math.floor(sortedR.length / 2)];
      const refinedX = clamp((gLeft + gRight) * 0.5, 0.35, 0.65);
      return {
        splitX: refinedX,
        gutterLeft: gLeft,
        gutterRight: gRight,
        pairedRows: bestPaired,
        strong: true,
      };
    }
  }

  if (hintSplitX != null && hintSplitX >= 0.34 && hintSplitX <= 0.66) {
    const useX = bestPaired >= 1 && Math.abs(bestX - hintSplitX) <= 0.04 ? bestX : hintSplitX;
    const leftLines = lines.filter((l) => l.right <= useX + 0.018);
    const rightLines = lines.filter((l) => l.left >= useX - 0.018);
    const crossingLines = lines.filter((l) => l.left < useX - 0.035 && l.right > useX + 0.035).length;
    const pairedAtHint = new Set(
      rowGaps
        .filter((g) => g.leftEnd <= useX + 0.01 && g.rightStart >= useX - 0.01)
        .map((g) => g.rowIdx),
    ).size;
    const leftMaxW = leftLines.reduce((m, l) => Math.max(m, l.right - l.left), 0);
    const rightMaxW = rightLines.reduce((m, l) => Math.max(m, l.right - l.left), 0);

    const validWeakTwoCol =
      leftLines.length > 0 &&
      rightLines.length > 0 &&
      (leftMaxW >= 0.2 || rightMaxW >= 0.2) &&
      (pairedAtHint >= 2 ||
        (pairedAtHint >= 1 && crossingLines <= leftLines.length + rightLines.length) ||
        (leftLines.length >= 2 && rightLines.length >= 1 && crossingLines === 0));

    if (validWeakTwoCol) {
      return {
        splitX: useX,
        gutterLeft: Math.max(0, useX - 0.015),
        gutterRight: Math.min(1, useX + 0.015),
        pairedRows: pairedAtHint,
        strong: false,
      };
    }
  }

  return null;
}

export function detectDocumentSplitX(pagesLines: GroupedLine[][]): number | null {
  const strongSplits = pagesLines
    .map((page) => detectPageGutter(page))
    .filter((g): g is ColumnGutter => g != null && g.strong)
    .map((g) => g.splitX)
    .sort((a, b) => a - b);

  if (strongSplits.length === 0) return null;
  const median = strongSplits[Math.floor(strongSplits.length / 2)];
  const consistent = strongSplits.filter((x) => Math.abs(x - median) <= 0.05);
  if (consistent.length === 0) return null;
  return consistent[Math.floor(consistent.length / 2)];
}

/**
 * Re-merge fragmented segments on the same Y row when they lie within the same column
 * (or on a 1-column page), while strictly refusing to merge across the detected column gutter.
 */
export function mergeLineFragments(
  fragments: GroupedLine[],
  splitX?: number | null,
): GroupedLine[] {
  if (fragments.length <= 1) return fragments;
  const effectiveSplitX = splitX ?? detectPageGutter(fragments)?.splitX ?? null;
  const maxMergeGap = effectiveSplitX != null ? 0.045 : 0.055;

  const sorted = [...fragments].sort((a, b) => {
    const midA = (a.top + a.bottom) * 0.5;
    const midB = (b.top + b.bottom) * 0.5;
    return midA - midB || a.left - b.left;
  });

  const groups: GroupedLine[][] = [];
  for (const frag of sorted) {
    const fragMidY = (frag.top + frag.bottom) * 0.5;
    const fragH = Math.max(0.01, frag.bottom - frag.top);
    const target = groups.find((g) => {
      const ref = g[0];
      const refMidY = (ref.top + ref.bottom) * 0.5;
      const refH = Math.max(0.01, ref.bottom - ref.top);
      return Math.abs(fragMidY - refMidY) <= Math.max(fragH, refH) * 0.55;
    });
    if (target) {
      target.push(frag);
    } else {
      groups.push([frag]);
    }
  }

  const merged: GroupedLine[] = [];
  for (const group of groups) {
    group.sort((a, b) => a.left - b.left);
    let cur = group[0];
    for (let i = 1; i < group.length; i++) {
      const next = group[i];
      const gap = next.left - cur.right;
      const crossesGutter =
        effectiveSplitX != null &&
        cur.right <= effectiveSplitX + 0.012 &&
        next.left >= effectiveSplitX - 0.012 &&
        gap >= 0.012;
      if (!crossesGutter && gap < maxMergeGap) {
        const needSpace = gap > 0.0035 && !cur.text.endsWith(' ') && !next.text.startsWith(' ');
        cur = {
          pageIndex: cur.pageIndex,
          top: Math.min(cur.top, next.top),
          bottom: Math.max(cur.bottom, next.bottom),
          left: Math.min(cur.left, next.left),
          right: Math.max(cur.right, next.right),
          fontSize: cur.text.length >= next.text.length ? cur.fontSize : next.fontSize,
          spans: [...cur.spans, ...next.spans],
          text: `${cur.text}${needSpace ? ' ' : ''}${next.text}`.replace(/\s{2,}/g, ' ').trim(),
        };
      } else {
        merged.push(cur);
        cur = next;
      }
    }
    merged.push(cur);
  }
  return merged;
}

/**
 * Order lines into reading order using vertical bands split by full-width barriers.
 */
export function orderColumns(
  lines: GroupedLine[],
  docSplitX?: number | null,
): { lines: GroupedLine[]; splitX: number | null } {
  if (lines.length < 2) {
    return {
      lines: [...lines].sort((a, b) => a.top - b.top || a.left - b.left),
      splitX: null,
    };
  }

  const gutter = detectPageGutter(lines, docSplitX);
  if (!gutter) {
    return {
      lines: [...lines].sort((a, b) => a.top - b.top || a.left - b.left),
      splitX: null,
    };
  }

  const splitX = gutter.splitX;
  const leftCol: GroupedLine[] = [];
  const rightCol: GroupedLine[] = [];
  const fullWidth: GroupedLine[] = [];

  const hasSameRowPartner = (target: GroupedLine, lookRight: boolean): boolean => {
    const tMid = (target.top + target.bottom) * 0.5;
    const tH = Math.max(0.01, target.bottom - target.top);
    return lines.some((other) => {
      if (other === target) return false;
      const oMid = (other.top + other.bottom) * 0.5;
      const oH = Math.max(0.01, other.bottom - other.top);
      if (Math.abs(tMid - oMid) > Math.max(tH, oH) * 0.7) return false;
      return lookRight ? other.left >= splitX - 0.015 : other.right <= splitX + 0.015;
    });
  };

  for (const line of lines) {
    const isLeft =
      line.right <= splitX + 0.015 ||
      (line.left < splitX - 0.05 && line.right <= splitX + 0.05 && hasSameRowPartner(line, true));
    const isRight =
      !isLeft &&
      (line.left >= splitX - 0.015 ||
        (line.right > splitX + 0.05 && line.left >= splitX - 0.05 && hasSameRowPartner(line, false)));
    if (isLeft) leftCol.push(line);
    else if (isRight) rightCol.push(line);
    else fullWidth.push(line);
  }

  if (leftCol.length === 0 || rightCol.length === 0) {
    return {
      lines: [...lines].sort((a, b) => a.top - b.top || a.left - b.left),
      splitX: null,
    };
  }

  const sortedFull = [...fullWidth].sort((a, b) => a.top - b.top || a.left - b.left);
  const bandCount = sortedFull.length + 1;
  const bandLeft: GroupedLine[][] = Array.from({ length: bandCount }, () => []);
  const bandRight: GroupedLine[][] = Array.from({ length: bandCount }, () => []);

  for (const line of leftCol) {
    const midY = (line.top + line.bottom) * 0.5;
    const bandIdx = sortedFull.filter((fw) => (fw.top + fw.bottom) * 0.5 < midY).length;
    bandLeft[bandIdx].push(line);
  }
  for (const line of rightCol) {
    const midY = (line.top + line.bottom) * 0.5;
    const bandIdx = sortedFull.filter((fw) => (fw.top + fw.bottom) * 0.5 < midY).length;
    bandRight[bandIdx].push(line);
  }

  const ordered: GroupedLine[] = [];
  for (let b = 0; b < bandCount; b++) {
    ordered.push(...bandLeft[b].sort((a, bLine) => a.top - bLine.top || a.left - bLine.left));
    ordered.push(...bandRight[b].sort((a, bLine) => a.top - bLine.top || a.left - bLine.left));
    if (b < sortedFull.length) {
      ordered.push(sortedFull[b]);
    }
  }

  return { lines: ordered, splitX };
}

function endsWithSentenceTerminal(text: string): boolean {
  const cleaned = text.replace(/["”'’\s]+$/g, '');
  return /[.?!。？！]$/.test(cleaned);
}

function startsWithListMarker(text: string): boolean {
  return /^(?:[•\-*<]|\(\d+\)\s+|\d+[.)]\s+|[ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩ]+[.)]\s+)/.test(text);
}

function joinLinesText(lines: GroupedLine[]): string {
  let out = '';
  for (let i = 0; i < lines.length; i++) {
    const part = lines[i].text.trim();
    if (!part) continue;
    if (!out) {
      out = part;
    } else if (out.endsWith('-') && /^[A-Za-z]/.test(part)) {
      out = out.slice(0, -1) + part;
    } else if (/[가-힣]$/.test(out) && /^[가-힣]/.test(part) && /^(?:다[.,]|고 |며 |은 |는 |이 |가 |을 |를 |에 |에서|으로|로 |의 |과 |와 |한 |하는|된 |하여|했다|한다|이다|까지|부터|처럼|보다)/.test(part)) {
      out += part;
    } else {
      out += ` ${part}`;
    }
  }
  return out.replace(/\s{2,}/g, ' ').trim();
}

export function buildDocumentFromPageSpans(pagesRawSpans: RawSpan[][]): {
  paragraphs: ParagraphBlock[];
  footnotes: Record<string, FootnoteItem>;
  toc: TocEntry[];
} {
  const rawPageSegments = pagesRawSpans.map((spans) => groupSpansIntoLineSegments(spans));
  const docSplitX = detectDocumentSplitX(rawPageSegments);

  const paragraphs: ParagraphBlock[] = [];
  const footnotes: Record<string, FootnoteItem> = {};
  const toc: TocEntry[] = [];
  let inReferenceSection = false;
  let paraIndex = 0;

  for (let pageIdx = 0; pageIdx < rawPageSegments.length; pageIdx++) {
    const pageSegments = rawPageSegments[pageIdx];
    const pageHint = detectPageGutter(pageSegments, docSplitX)?.splitX ?? docSplitX;
    const mergedLines = mergeLineFragments(pageSegments, pageHint);
    const { lines, splitX } = orderColumns(mergedLines, docSplitX);
    if (lines.length === 0) continue;

    const fontSizes = lines.map((l) => l.fontSize).sort((a, b) => a - b);
    const medianFont = fontSizes[Math.floor(fontSizes.length / 2)] || 10;

    const colOf = (line: GroupedLine): number => {
      if (splitX == null) return 0;
      if (line.right <= splitX + 0.02) return 1; // LEFT
      if (line.left >= splitX - 0.02) return 2; // RIGHT
      return 0; // FULL
    };

    const colMetrics = new Map<number, { baseLeft: number; maxRight: number; width: number }>();
    for (const colId of [0, 1, 2]) {
      const colLines = lines.filter((l) => colOf(l) === colId);
      if (colLines.length === 0) continue;
      const lefts = colLines.map((l) => l.left).sort((a, b) => a - b);
      const rights = colLines.map((l) => l.right).sort((a, b) => a - b);
      const baseLeft = lefts[Math.floor(lefts.length * 0.25)];
      const maxRight = rights[Math.min(rights.length - 1, Math.floor(rights.length * 0.85))];
      colMetrics.set(colId, {
        baseLeft,
        maxRight,
        width: Math.max(0.05, maxRight - baseLeft),
      });
    }

    let currentLines: GroupedLine[] = [];
    const flushParagraph = () => {
      if (currentLines.length === 0) return;
      const text = joinLinesText(currentLines);
      if (!text) {
        currentLines = [];
        return;
      }

      const firstRect: TextRect = {
        pageIndex: pageIdx,
        left: Math.min(...currentLines.map((l) => l.left)),
        top: Math.min(...currentLines.map((l) => l.top)),
        right: Math.max(...currentLines.map((l) => l.right)),
        bottom: Math.max(...currentLines.map((l) => l.bottom)),
      };
      const rects: TextRect[] = currentLines.map((l) => ({
        pageIndex: pageIdx,
        left: l.left,
        top: l.top,
        right: l.right,
        bottom: l.bottom,
      }));

      // Filter standalone page numbers (e.g. "5", "- 5 -", "page 5")
      if (
        /^\s*[-–—]?\s*(?:page\s*)?\d{1,4}\s*[-–—]?\s*$/i.test(text) &&
        (firstRect.top < 0.08 || firstRect.bottom > 0.9)
      ) {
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
          pageIndex: pageIdx,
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
        ? isReferenceHeading(text)
          ? 1
          : 0
        : detectHeadingLevel(text);
      const headingLevel = regexHeadingLevel || (isLargeShortHeading ? 1 : 0);
      const isHeading = headingLevel > 0;

      // Cross-page paragraph continuation
      const prevPara = paragraphs[paragraphs.length - 1];
      if (
        prevPara &&
        !prevPara.isHeading &&
        !isHeading &&
        !prevPara.isReferenceSection &&
        !inReferenceSection &&
        (prevPara.pageIndex ?? -1) === pageIdx - 1 &&
        !endsWithSentenceTerminal(prevPara.text.trim()) &&
        !startsWithListMarker(text)
      ) {
        const prevTrim = prevPara.text.trim();
        if (prevTrim.endsWith('-') && /^[A-Za-z]/.test(text)) {
          prevPara.text = prevTrim.slice(0, -1) + text;
        } else {
          const joiner = /^[가-힣]/.test(text) && /[가-힣]$/.test(prevTrim) ? '' : ' ';
          prevPara.text = `${prevTrim}${joiner}${text}`;
        }
        prevPara.rects = [...(prevPara.rects ?? []), ...rects];
        currentLines = [];
        return;
      }

      const block: ParagraphBlock = {
        index: paraIndex++,
        text,
        isHeading,
        headingLevel,
        pageIndex: pageIdx,
        rects,
        isReferenceSection: inReferenceSection,
      };
      paragraphs.push(block);

      if (isHeading) {
        toc.push({
          title: text,
          level: headingLevel,
          paragraphIndex: block.index,
          pageIndex: pageIdx,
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
      const prevCol = colOf(prev);
      const curCol = colOf(line);
      const sameCol = prevCol === curCol && Math.abs(prev.left - line.left) < 0.14;
      const vGap = line.top - prev.bottom;
      const lineH = Math.max(0.012, prev.bottom - prev.top);
      const jumpedColumn = !sameCol || line.top + 0.08 < prev.top;
      const prevHeading =
        detectHeadingLevel(prev.text) > 0 ||
        (prev.fontSize >= medianFont * 1.16 && prev.text.length <= 60 && !endsWithSentenceTerminal(prev.text));
      const curHeading =
        detectHeadingLevel(line.text) > 0 ||
        (line.fontSize >= medianFont * 1.16 && line.text.length <= 60 && !endsWithSentenceTerminal(line.text));
      const startsNewFootnote =
        line.top > 0.52 &&
        (/^(\*\*\*|\*\*|\*|†|‡)\s+\S/.test(line.text) || /^\d{1,3}\)\s+\S/.test(line.text));
      const prevEndedSentence = endsWithSentenceTerminal(prev.text.trim());

      let shouldSplit = false;
      if (prevHeading || curHeading || startsNewFootnote) {
        shouldSplit = true;
      } else if (jumpedColumn) {
        const rightBaseLeft = colMetrics.get(2)?.baseLeft ?? line.left;
        const isLeftToRightContinuation =
          prevCol === 1 &&
          curCol === 2 &&
          !inReferenceSection &&
          !prevEndedSentence &&
          line.left - rightBaseLeft <= 0.012 &&
          !startsWithListMarker(line.text.trim());
        shouldSplit = !isLeftToRightContinuation;
      } else {
        const metrics = colMetrics.get(curCol);
        const colBaseLeft = metrics?.baseLeft ?? prev.left;
        const colMaxRight = metrics?.maxRight ?? prev.right;
        const colWidth = metrics?.width ?? 0.5;
        const largeGap = vGap > lineH * 1.35 || vGap < -0.02;
        const indentedStart =
          prevEndedSentence &&
          (line.left - prev.left > 0.012 ||
            (line.left - colBaseLeft > 0.012 && prev.left - colBaseLeft <= 0.008));
        const shortPrevLine =
          prevEndedSentence &&
          colWidth >= 0.25 &&
          colMaxRight - prev.right >= Math.max(0.06, colWidth * 0.18);
        const refLineBreak = inReferenceSection && Math.abs(line.left - prev.left) > 0.015;
        shouldSplit = largeGap || indentedStart || shortPrevLine || refLineBreak;
      }

      if (shouldSplit) {
        flushParagraph();
      }
      currentLines.push(line);
    }
    flushParagraph();
  }

  // Attach unreferenced asterisk/symbol footnotes (*, **, ***, †, ‡) from page 1
  const symbolOrder = ['*', '**', '***', '†', '‡'];
  const alreadyReferenced = new Set<string>();
  for (const para of paragraphs) {
    for (const ref of para.footnoteRefs ?? []) alreadyReferenced.add(ref.number);
  }
  const page0Paras = paragraphs.filter((para) => (para.pageIndex ?? 0) === 0);
  if (page0Paras.length > 0) {
    for (const sym of symbolOrder) {
      if (!footnotes[sym] || alreadyReferenced.has(sym)) continue;
      const explicit = page0Paras.find((para) => para.text.includes(sym));
      if (explicit) {
        explicit.footnoteRefs = explicit.footnoteRefs ?? [];
        explicit.footnoteRefs.push({ number: sym, charOffset: explicit.text.indexOf(sym) });
        alreadyReferenced.add(sym);
        continue;
      }
      const targetPara = sym === '*' ? page0Paras[0] : (page0Paras[1] ?? page0Paras[0]);
      targetPara.footnoteRefs = targetPara.footnoteRefs ?? [];
      targetPara.footnoteRefs.push({ number: sym, charOffset: targetPara.text.length });
      alreadyReferenced.add(sym);
    }
  }

  return { paragraphs, footnotes, toc };
}
