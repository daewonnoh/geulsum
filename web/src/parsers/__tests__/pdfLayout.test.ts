import { describe, expect, it } from 'vitest';
import {
  buildDocumentFromPageSpans,
  groupSpansIntoLineSegments,
  orderColumns,
  type RawSpan,
} from '../pdfLayout';

function span(
  text: string,
  left: number,
  top: number,
  right: number,
  bottom: number,
  fontSize = 9.5,
  pageIndex = 0,
): RawSpan {
  return {
    text,
    left,
    top,
    right,
    bottom,
    fontSize,
    fontNorm: fontSize / 600,
    pageIndex,
  };
}

describe('pdfLayout two-column extraction', () => {
  it('never fuses narrow-gutter left and right columns on the same Y row', () => {
    const rawSpans: RawSpan[] = [
      span('1 Introduction', 0.08, 0.06, 0.24, 0.08, 12),
      // Left column paragraph 1
      span('The fruit tree industry constitutes a vital component of modern', 0.098, 0.11, 0.486, 0.126),
      span('agriculture wherein accurate yield information is essential for optimiz-', 0.08, 0.132, 0.486, 0.148),
      span('ing orchard productivity, improving resource use efficiency, and', 0.08, 0.154, 0.486, 0.17),
      span('elevating economic returns (Ou et al., 2022; Guo et al., 2025a). In', 0.08, 0.176, 0.486, 0.192),
      span('production systems (Dorj et al., 2017; Wang et al., 2025d).', 0.08, 0.198, 0.43, 0.214),
      // Left column paragraph 2
      span('Historically, conventional orchard yield estimation has pre-', 0.098, 0.22, 0.486, 0.236),
      span('dominantly relied upon manual visual assessment and indirect estima-', 0.08, 0.242, 0.486, 0.258),
      // Right column at identical Y coordinates with narrow gutter (0.514 - 0.486 = 0.028)
      span('tion methods with less attention paid to the systematic linkage', 0.514, 0.11, 0.92, 0.126),
      span('among yield indicators and field deployment requirements.', 0.514, 0.132, 0.92, 0.148),
      span('Compared with these studies, this review differs by linking', 0.514, 0.154, 0.92, 0.17),
      span('framework. In addition, this review emphasizes the practical suit-', 0.514, 0.176, 0.92, 0.192),
      span('ability and limitations in real production systems?', 0.514, 0.198, 0.78, 0.214),
      span('The remainder of this review is organized as follows: Section 2', 0.532, 0.22, 0.92, 0.236),
      span('details the systematic literature search strategy and prospects.', 0.514, 0.242, 0.92, 0.258),
    ];

    const segments = groupSpansIntoLineSegments(rawSpans);
    expect(segments.length).toBe(15);
    expect(
      segments.some(
        (s) => s.text.includes('elevating economic returns') && s.text.includes('framework. In addition'),
      ),
    ).toBe(false);

    const { paragraphs } = buildDocumentFromPageSpans([rawSpans]);
    const fullText = paragraphs.map((p) => p.text).join('\n\n');

    const left1 = fullText.indexOf('elevating economic returns');
    const left2 = fullText.indexOf('Historically, conventional orchard');
    const right1 = fullText.indexOf('framework. In addition');
    const right2 = fullText.indexOf('The remainder of this review');

    expect(left1).toBeGreaterThan(-1);
    expect(left1).toBeLessThan(left2);
    expect(left2).toBeLessThan(right1);
    expect(right1).toBeLessThan(right2);
    expect(fullText).toContain('indirect estimation methods');
    expect(paragraphs.length).toBeGreaterThanOrEqual(4);
  });

  it('orders vertical bands around mid-page full-width figures with an off-center gutter', () => {
    const rawSpans: RawSpan[] = [
      span('Upper left line one spanning left column.', 0.05, 0.1, 0.44, 0.12),
      span('Upper left line two spanning left column.', 0.05, 0.13, 0.44, 0.15),
      span('Upper left line three spanning left column.', 0.05, 0.16, 0.44, 0.18),
      span('Upper right line one spanning right column.', 0.47, 0.1, 0.88, 0.12),
      span('Upper right line two spanning right column.', 0.47, 0.13, 0.88, 0.15),
      span('Upper right line three spanning right column.', 0.47, 0.16, 0.88, 0.18),
      span('Figure 2. Full-width overview across both columns.', 0.08, 0.45, 0.85, 0.47, 9),
      span('Lower left line one below figure.', 0.05, 0.55, 0.44, 0.57),
      span('Lower left line two below figure.', 0.05, 0.58, 0.44, 0.6),
      span('Lower right line one below figure.', 0.47, 0.55, 0.88, 0.57),
      span('Lower right line two below figure.', 0.47, 0.58, 0.88, 0.6),
    ];

    const segments = groupSpansIntoLineSegments(rawSpans);
    const { lines } = orderColumns(segments);
    const texts = lines.map((l) => l.text);

    expect(texts.indexOf('Upper left line three spanning left column.')).toBeLessThan(
      texts.indexOf('Upper right line one spanning right column.'),
    );
    expect(texts.indexOf('Upper right line three spanning right column.')).toBeLessThan(
      texts.indexOf('Figure 2. Full-width overview across both columns.'),
    );
    expect(texts.indexOf('Figure 2. Full-width overview across both columns.')).toBeLessThan(
      texts.indexOf('Lower left line one below figure.'),
    );
    expect(texts.indexOf('Lower left line two below figure.')).toBeLessThan(
      texts.indexOf('Lower right line one below figure.'),
    );
  });

  it('uses document-wide 2-column context for a short final page', () => {
    const page1: RawSpan[] = [
      span('Page 1 left line one with full column width.', 0.08, 0.15, 0.48, 0.17, 9.5, 0),
      span('Page 1 left line two with full column width.', 0.08, 0.18, 0.48, 0.2, 9.5, 0),
      span('Page 1 left line three with full column width.', 0.08, 0.21, 0.48, 0.23, 9.5, 0),
      span('Page 1 left line four ends left.', 0.08, 0.24, 0.48, 0.26, 9.5, 0),
      span('Page 1 right line one with full column width.', 0.52, 0.15, 0.92, 0.17, 9.5, 0),
      span('Page 1 right line two with full column width.', 0.52, 0.18, 0.92, 0.2, 9.5, 0),
      span('Page 1 right line three with full column width.', 0.52, 0.21, 0.92, 0.23, 9.5, 0),
      span('Page 1 right line four ends right.', 0.52, 0.24, 0.92, 0.26, 9.5, 0),
    ];
    const page2: RawSpan[] = [
      span('Last page left line one.', 0.08, 0.15, 0.48, 0.17, 9.5, 1),
      span('Last page left line two.', 0.08, 0.18, 0.48, 0.2, 9.5, 1),
      span('Last page left line three.', 0.08, 0.21, 0.48, 0.23, 9.5, 1),
      span('Last page left line four.', 0.08, 0.24, 0.48, 0.26, 9.5, 1),
      span('Last page right line one.', 0.52, 0.15, 0.92, 0.17, 9.5, 1),
      span('Last page right line two.', 0.52, 0.18, 0.92, 0.2, 9.5, 1),
    ];

    const { paragraphs } = buildDocumentFromPageSpans([page1, page2]);
    const fullText = paragraphs.map((p) => p.text).join('\n');
    expect(fullText.indexOf('Last page left line four.')).toBeLessThan(
      fullText.indexOf('Last page right line one.'),
    );
  });

  it('keeps single-column prose with a narrow 2-column table in row order', () => {
    const rawSpans: RawSpan[] = [
      span('Single column line one spanning the full page width.', 0.1, 0.12, 0.9, 0.14, 10),
      span('Single column line two spanning the full page width.', 0.1, 0.15, 0.9, 0.17, 10),
      span('Single column line three spanning the full page width.', 0.1, 0.18, 0.9, 0.2, 10),
      span('Single column line four spanning the full page width.', 0.1, 0.21, 0.9, 0.23, 10),
      span('Single column line five spanning the full page width.', 0.1, 0.24, 0.9, 0.26, 10),
      span('Metric A', 0.15, 0.35, 0.32, 0.37, 9.5),
      span('95.2%', 0.58, 0.35, 0.68, 0.37, 9.5),
      span('Metric B', 0.15, 0.38, 0.32, 0.4, 9.5),
      span('97.4%', 0.58, 0.38, 0.68, 0.4, 9.5),
      span('Metric C', 0.15, 0.41, 0.32, 0.43, 9.5),
      span('98.1%', 0.58, 0.41, 0.68, 0.43, 9.5),
      span('Single column continues after the table cleanly.', 0.1, 0.48, 0.9, 0.5, 10),
    ];

    const { lines, splitX } = orderColumns(groupSpansIntoLineSegments(rawSpans));
    expect(splitX).toBeNull();
    const texts = lines.map((l) => l.text);
    expect(texts.indexOf('Metric A')).toBeLessThan(texts.indexOf('95.2%'));
    expect(texts.indexOf('95.2%')).toBeLessThan(texts.indexOf('Metric B'));
  });
});
