import type { ParsedDocument, SpeechSegment } from '../types/document';

function escapeHtml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

/**
 * DOCX / HWPX / EPUB / Markdown / TXT 문서를 문장 단위 <span>이 바인딩된
 * 서식 HTML 구조로 렌더링하기 위한 빌더.
 */
export function buildRichDocumentHtml(doc: ParsedDocument, segments: SpeechSegment[]): string {
  const segsByPara = new Map<number, { idx: number; seg: SpeechSegment }[]>();
  segments.forEach((seg, idx) => {
    if (seg.isFootnote) return;
    const list = segsByPara.get(seg.paragraphIndex) ?? [];
    list.push({ idx, seg });
    segsByPara.set(seg.paragraphIndex, list);
  });

  const parts: string[] = [];
  parts.push(`<header class="gs-doc-header">`);
  parts.push(`<div class="gs-doc-badge">${escapeHtml(doc.format)} 원본 서식 뷰</div>`);
  parts.push(`<h1 class="gs-doc-title">${escapeHtml(doc.title)}</h1>`);
  parts.push(`</header>`);

  for (const para of doc.paragraphs) {
    const segEntries = segsByPara.get(para.index);
    if (para.isHeading) {
      const level = Math.max(1, Math.min(3, para.headingLevel || 1));
      const tag = level === 1 ? 'h2' : level === 2 ? 'h3' : 'h4';
      if (segEntries && segEntries.length > 0) {
        const first = segEntries[0];
        parts.push(
          `<${tag} class="gs-h gs-h${level}"><span class="gs-seg" data-idx="${first.idx}" data-p="${para.index}" data-s="${first.seg.sentenceIndexInParagraph}">${escapeHtml(para.text)}</span></${tag}>`,
        );
      } else {
        parts.push(`<${tag} class="gs-h gs-h${level}">${escapeHtml(para.text)}</${tag}>`);
      }
      continue;
    }

    if (para.isTableContent) {
      parts.push(`<div class="gs-table-block">${escapeHtml(para.text)}</div>`);
      continue;
    }

    if (!segEntries || segEntries.length === 0) {
      parts.push(`<p class="gs-p gs-muted">${escapeHtml(para.text)}</p>`);
      continue;
    }

    const inner = segEntries
      .map(({ idx, seg }) => {
        const fnButtons = seg.footnoteRefs
          .map(
            (fnNum) =>
              `<button type="button" class="gs-fn-chip" data-fn="${escapeHtml(fnNum)}">[${escapeHtml(fnNum)}]</button>`,
          )
          .join('');
        return `<span class="gs-seg" data-idx="${idx}" data-p="${seg.paragraphIndex}" data-s="${seg.sentenceIndexInParagraph}">${escapeHtml(seg.displayText)}</span>${fnButtons}`;
      })
      .join(' ');

    parts.push(`<p class="gs-p">${inner}</p>`);
  }

  const fnEntries = Object.values(doc.footnotes);
  if (fnEntries.length > 0) {
    parts.push(`<section class="gs-footnotes">`);
    parts.push(`<h3 class="gs-fn-title">각주 (${fnEntries.length})</h3>`);
    for (const fn of fnEntries) {
      parts.push(
        `<div class="gs-fn-item" data-fn="${escapeHtml(fn.number)}"><strong>[${escapeHtml(fn.number)}]</strong> ${escapeHtml(fn.text)}</div>`,
      );
    }
    parts.push(`</section>`);
  }

  return parts.join('\n');
}
