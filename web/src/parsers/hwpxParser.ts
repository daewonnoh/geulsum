import JSZip from 'jszip';
import type { FootnoteItem, FootnoteRef, ParagraphBlock, ParsedDocument, TocEntry } from '../types/document';
import { detectHeadingLevel, isReferenceHeading } from '../core/smartFilter';

function getLocalName(el: Element): string {
  return el.localName || el.tagName.split(':').pop() || el.tagName;
}

export async function parseHwpxFile(file: File): Promise<ParsedDocument> {
  const zip = await JSZip.loadAsync(await file.arrayBuffer());
  const parser = new DOMParser();

  const sectionNames = Object.keys(zip.files)
    .filter((name) => /^Contents\/section\d+\.xml$/i.test(name))
    .sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));

  if (sectionNames.length === 0) {
    throw new Error('HWPX 본문 섹션(Contents/section*.xml)을 찾을 수 없습니다.');
  }

  const paragraphs: ParagraphBlock[] = [];
  const footnotes: Record<string, FootnoteItem> = {};
  const toc: TocEntry[] = [];
  let inReferenceSection = false;
  let idx = 0;
  let fnSeq = 1;

  for (const name of sectionNames) {
    const xmlStr = await zip.file(name)?.async('string');
    if (!xmlStr) continue;
    const xmlDoc = parser.parseFromString(xmlStr, 'application/xml');
    const secRoot = xmlDoc.documentElement;

    for (const node of Array.from(secRoot.childNodes)) {
      if (node.nodeType !== Node.ELEMENT_NODE) continue;
      const pEl = node as Element;
      if (getLocalName(pEl) !== 'p') continue;

      let text = '';
      const refs: FootnoteRef[] = [];

      const walk = (n: Node) => {
        if (n.nodeType !== Node.ELEMENT_NODE) return;
        const el = n as Element;
        const tag = getLocalName(el);
        if (tag === 't') {
          text += el.textContent ?? '';
          return;
        }
        if (tag === 'footNote') {
          const num = el.getAttribute('number') || String(fnSeq++);
          const fnText = Array.from(el.getElementsByTagName('*'))
            .filter((c) => getLocalName(c) === 't')
            .map((c) => c.textContent ?? '')
            .join('')
            .replace(/\s{2,}/g, ' ')
            .trim();
          if (fnText) {
            footnotes[num] = { number: num, text: fnText };
            refs.push({ number: num, charOffset: text.length });
          }
          return;
        }
        for (const child of Array.from(el.childNodes)) {
          walk(child);
        }
      };

      walk(pEl);
      const clean = text.replace(/\s{2,}/g, ' ').trim();
      if (!clean) continue;

      if (isReferenceHeading(clean)) inReferenceSection = true;
      const headingLevel = detectHeadingLevel(clean);
      const isHeading = headingLevel > 0;

      const block: ParagraphBlock = {
        index: idx++,
        text: clean,
        isHeading,
        headingLevel,
        footnoteRefs: refs,
        isReferenceSection: inReferenceSection,
      };
      paragraphs.push(block);
      if (isHeading) {
        toc.push({ title: clean, level: headingLevel, paragraphIndex: block.index });
      }
    }
  }

  return {
    id: `hwpx_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
    title: file.name.replace(/\.hwpx$/i, '') || 'HWPX 문서',
    format: 'HWPX',
    paragraphs,
    footnotes,
    toc,
    pageCount: sectionNames.length,
  };
}
