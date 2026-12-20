import JSZip from 'jszip';
import type { FootnoteItem, FootnoteRef, ParagraphBlock, ParsedDocument, TocEntry } from '../types/document';
import { detectHeadingLevel, isReferenceHeading } from '../core/smartFilter';

function resolvePath(baseDir: string, href: string): string {
  const cleanHref = href.split('#')[0].replace(/^\.\//, '');
  if (!baseDir) return decodeURIComponent(cleanHref);
  const stack = baseDir.split('/').filter(Boolean);
  for (const part of cleanHref.split('/')) {
    if (!part || part === '.') continue;
    if (part === '..') stack.pop();
    else stack.push(part);
  }
  return decodeURIComponent(stack.join('/'));
}

function getLocalName(el: Element): string {
  return el.localName || el.tagName.split(':').pop() || el.tagName;
}

export async function parseEpubFile(file: File): Promise<ParsedDocument> {
  const zip = await JSZip.loadAsync(await file.arrayBuffer());
  const parser = new DOMParser();

  // DRM 사전 감지 (폰트 난독화만 있는 정상 EPUB은 허용)
  const encXml = await zip.file('META-INF/encryption.xml')?.async('string');
  if (encXml && /CipherData/i.test(encXml) && !/font|obfuscat/i.test(encXml)) {
    throw new Error('DRM으로 보호된 EPUB 파일입니다. DRM이 없는 전자책 파일을 선택해 주세요.');
  }

  const containerXml = await zip.file('META-INF/container.xml')?.async('string');
  if (!containerXml) {
    throw new Error('EPUB container.xml을 찾을 수 없습니다.');
  }
  const containerDoc = parser.parseFromString(containerXml, 'application/xml');
  const rootfile = Array.from(containerDoc.getElementsByTagName('*')).find(
    (el) => getLocalName(el) === 'rootfile',
  );
  const opfPath = rootfile?.getAttribute('full-path');
  if (!opfPath) {
    throw new Error('EPUB OPF 경로를 찾을 수 없습니다.');
  }

  const opfXml = await zip.file(opfPath)?.async('string');
  if (!opfXml) {
    throw new Error(`EPUB OPF 파일(${opfPath})을 읽을 수 없습니다.`);
  }
  const opfDir = opfPath.includes('/') ? opfPath.slice(0, opfPath.lastIndexOf('/')) : '';
  const opfDoc = parser.parseFromString(opfXml, 'application/xml');

  const titleEl = Array.from(opfDoc.getElementsByTagName('*')).find((el) => getLocalName(el) === 'title');
  const bookTitle = titleEl?.textContent?.trim() || file.name.replace(/\.epub$/i, '') || 'EPUB 전자책';

  const manifest = new Map<string, string>();
  for (const el of Array.from(opfDoc.getElementsByTagName('*'))) {
    if (getLocalName(el) === 'item') {
      const id = el.getAttribute('id');
      const href = el.getAttribute('href');
      if (id && href) manifest.set(id, resolvePath(opfDir, href));
    }
  }

  const spineHrefs: string[] = [];
  for (const el of Array.from(opfDoc.getElementsByTagName('*'))) {
    if (getLocalName(el) === 'itemref') {
      const idref = el.getAttribute('idref');
      const linear = el.getAttribute('linear');
      if (idref && linear !== 'no') {
        const path = manifest.get(idref);
        if (path) spineHrefs.push(path);
      }
    }
  }

  const paragraphs: ParagraphBlock[] = [];
  const footnotes: Record<string, FootnoteItem> = {};
  const toc: TocEntry[] = [];
  let inReferenceSection = false;
  let paraIdx = 0;

  for (let sIdx = 0; sIdx < spineHrefs.length; sIdx++) {
    const itemPath = spineHrefs[sIdx];
    const xhtml = await zip.file(itemPath)?.async('string');
    if (!xhtml) continue;

    const doc = parser.parseFromString(xhtml, 'application/xhtml+xml');
    const body = doc.querySelector('body') ?? parser.parseFromString(xhtml, 'text/html').body;
    if (!body) continue;

    // Collect EPUB 3 aside footnotes
    for (const aside of Array.from(body.querySelectorAll('aside'))) {
      const epubType = aside.getAttribute('epub:type') || aside.getAttribute('role') || '';
      if (/footnote|endnote|noteref/i.test(epubType)) {
        const id = aside.getAttribute('id') || String(Object.keys(footnotes).length + 1);
        const text = (aside.textContent ?? '').replace(/\s{2,}/g, ' ').trim();
        if (text) {
          footnotes[id] = { number: id, text, pageIndex: sIdx };
        }
        aside.remove();
      }
    }

    const blocks = Array.from(body.querySelectorAll('h1, h2, h3, h4, p, li'));
    for (const el of blocks) {
      // Skip nested duplicate blocks inside li
      if (el.tagName.toLowerCase() === 'p' && el.parentElement?.tagName.toLowerCase() === 'li') continue;
      const rawText = (el.textContent ?? '').replace(/\s{2,}/g, ' ').trim();
      if (!rawText) continue;

      const refs: FootnoteRef[] = [];
      for (const a of Array.from(el.querySelectorAll('a'))) {
        const href = a.getAttribute('href') || '';
        const epubType = a.getAttribute('epub:type') || '';
        if (/noteref/i.test(epubType) || href.includes('#')) {
          const id = href.split('#')[1];
          if (id && footnotes[id]) {
            const label = (a.textContent ?? '').trim();
            const pos = label ? Math.max(0, rawText.indexOf(label)) : rawText.length;
            refs.push({ number: id, charOffset: pos });
          }
        }
      }

      if (isReferenceHeading(rawText)) inReferenceSection = true;
      const tag = el.tagName.toLowerCase();
      const isHeadingTag = /^h[1-4]$/.test(tag);
      const headingLevel = isHeadingTag ? parseInt(tag[1], 10) : detectHeadingLevel(rawText);
      const isHeading = headingLevel > 0;

      const block: ParagraphBlock = {
        index: paraIdx++,
        text: rawText,
        isHeading,
        headingLevel,
        pageIndex: sIdx,
        footnoteRefs: refs,
        isReferenceSection: inReferenceSection,
      };
      paragraphs.push(block);
      if (isHeading) {
        toc.push({
          title: rawText.slice(0, 80),
          level: headingLevel,
          paragraphIndex: block.index,
          pageIndex: sIdx,
        });
      }
    }
  }

  return {
    id: `epub_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
    title: bookTitle,
    format: 'EPUB',
    paragraphs,
    footnotes,
    toc,
    pageCount: Math.max(1, spineHrefs.length),
  };
}
