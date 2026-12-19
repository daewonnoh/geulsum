import JSZip from 'jszip';
import type { FootnoteItem, FootnoteRef, ParagraphBlock, ParsedDocument, TocEntry } from '../types/document';
import { detectHeadingLevel, isReferenceHeading } from '../core/smartFilter';

function getLocalName(el: Element): string {
  return el.localName || el.tagName.split(':').pop() || el.tagName;
}

function extractParagraphTextAndRefs(pEl: Element): { text: string; refs: FootnoteRef[] } {
  let text = '';
  const refs: FootnoteRef[] = [];
  const walker = (node: Node) => {
    if (node.nodeType !== Node.ELEMENT_NODE) return;
    const el = node as Element;
    const name = getLocalName(el);
    if (name === 't') {
      text += el.textContent ?? '';
      return;
    }
    if (name === 'tab') {
      text += ' ';
      return;
    }
    if (name === 'br') {
      text += ' ';
      return;
    }
    if (name === 'footnoteReference') {
      const id = el.getAttribute('w:id') || el.getAttribute('id');
      if (id && id !== '0' && id !== '-1') {
        refs.push({ number: id, charOffset: text.length });
      }
      return;
    }
    for (const child of Array.from(el.childNodes)) {
      walker(child);
    }
  };
  walker(pEl);
  return { text: text.replace(/\s{2,}/g, ' ').trim(), refs };
}

export async function parseDocxFile(file: File): Promise<ParsedDocument> {
  const zip = await JSZip.loadAsync(await file.arrayBuffer());
  const parser = new DOMParser();

  const footnotes: Record<string, FootnoteItem> = {};
  const fnXml = await zip.file('word/footnotes.xml')?.async('string');
  if (fnXml) {
    const fnDoc = parser.parseFromString(fnXml, 'application/xml');
    const fnNodes = Array.from(fnDoc.getElementsByTagName('*')).filter(
      (el) => getLocalName(el) === 'footnote',
    );
    for (const fn of fnNodes) {
      const id = fn.getAttribute('w:id') || fn.getAttribute('id');
      if (!id || id === '0' || id === '-1') continue;
      const pNodes = Array.from(fn.getElementsByTagName('*')).filter((el) => getLocalName(el) === 'p');
      const text = pNodes
        .map((p) => extractParagraphTextAndRefs(p).text)
        .filter(Boolean)
        .join(' ')
        .trim();
      if (text) {
        footnotes[id] = { number: id, text };
      }
    }
  }

  const docXml = await zip.file('word/document.xml')?.async('string');
  if (!docXml) {
    throw new Error('DOCX 본문(word/document.xml)을 찾을 수 없습니다.');
  }
  const xmlDoc = parser.parseFromString(docXml, 'application/xml');
  const body = Array.from(xmlDoc.getElementsByTagName('*')).find((el) => getLocalName(el) === 'body');

  const paragraphs: ParagraphBlock[] = [];
  const toc: TocEntry[] = [];
  let inReferenceSection = false;
  let idx = 0;

  if (body) {
    for (const child of Array.from(body.childNodes)) {
      if (child.nodeType !== Node.ELEMENT_NODE) continue;
      const el = child as Element;
      const tag = getLocalName(el);
      if (tag === 'p') {
        const { text, refs } = extractParagraphTextAndRefs(el);
        if (!text) continue;
        if (isReferenceHeading(text)) inReferenceSection = true;

        const pStyle = Array.from(el.getElementsByTagName('*')).find((c) => getLocalName(c) === 'pStyle');
        const styleVal = (pStyle?.getAttribute('w:val') || pStyle?.getAttribute('val') || '').toLowerCase();
        const headingFromStyle = styleVal.startsWith('heading')
          ? parseInt(styleVal.replace('heading', ''), 10) || 1
          : 0;
        const headingLevel = headingFromStyle || detectHeadingLevel(text);
        const isHeading = headingLevel > 0;

        const block: ParagraphBlock = {
          index: idx++,
          text,
          isHeading,
          headingLevel,
          footnoteRefs: refs,
          isReferenceSection: inReferenceSection,
        };
        paragraphs.push(block);
        if (isHeading) {
          toc.push({ title: text, level: headingLevel, paragraphIndex: block.index });
        }
      } else if (tag === 'tbl') {
        const text = Array.from(el.getElementsByTagName('*'))
          .filter((c) => getLocalName(c) === 't')
          .map((c) => c.textContent ?? '')
          .join(' ')
          .replace(/\s{2,}/g, ' ')
          .trim();
        if (text) {
          paragraphs.push({
            index: idx++,
            text,
            isTableContent: true,
            isReferenceSection: inReferenceSection,
          });
        }
      }
    }
  }

  return {
    id: `docx_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
    title: file.name.replace(/\.docx$/i, '') || 'DOCX 문서',
    format: 'DOCX',
    paragraphs,
    footnotes,
    toc,
    pageCount: 1,
  };
}
