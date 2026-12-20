import type { FootnoteItem, FootnoteRef, ParagraphBlock, ParsedDocument, TocEntry } from '../types/document';
import { detectHeadingLevel, isReferenceHeading } from '../core/smartFilter';

const FOOTNOTE_DEF_REGEX = /^\[\^([^\]]+)]:\s*(.+)$/;
const FOOTNOTE_REF_REGEX = /\[\^([^\]]+)]/g;
const HEADING_REGEX = /^(#{1,6})\s+(.+?)\s*#*$/;
const LIST_ITEM_REGEX = /^\s*(?:[-*+]|\d+[.)])\s+(.+)$/;
const BLOCKQUOTE_REGEX = /^\s*>\s?(.*)$/;
const TABLE_SEP_REGEX = /^\s*\|?[\s:|-]+\|?\s*$/;

function decodeBytes(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer);
  if (bytes.length === 0) return '';
  const utf8 = new TextDecoder('utf-8', { fatal: false }).decode(bytes).replace(/^\uFEFF/, '');
  if (!utf8.includes('\uFFFD')) return utf8;
  try {
    return new TextDecoder('euc-kr', { fatal: false }).decode(bytes).replace(/^\uFEFF/, '');
  } catch {
    return utf8;
  }
}

function cleanInlineMarkdown(input: string): string {
  return input
    .replace(/!\[([^\]]*)]\([^)]+\)/g, '$1')
    .replace(/\[([^\]]+)]\([^)]+\)/g, '$1')
    .replace(/\*\*(.+?)\*\*/g, '$1')
    .replace(/__(.+?)__/g, '$1')
    .replace(/~~(.+?)~~/g, '$1')
    .replace(/\*([^*]+)\*/g, '$1')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/<br\s*\/?>/gi, ' ')
    .replace(/\s{2,}/g, ' ')
    .trim();
}

function stripFrontmatter(text: string): { title: string | null; body: string } {
  if (!text.startsWith('---\n')) return { title: null, body: text };
  const endIdx = text.indexOf('\n---\n', 4);
  if (endIdx < 0) return { title: null, body: text };
  const yaml = text.slice(4, endIdx);
  const body = text.slice(endIdx + 5);
  const titleLine = yaml
    .split('\n')
    .map((l) => l.trim())
    .find((l) => l.startsWith('title:'));
  const title = titleLine
    ? titleLine.slice('title:'.length).trim().replace(/^["']|["']$/g, '')
    : null;
  return { title: title || null, body };
}

function parseMarkdownText(rawText: string, fileName: string): ParsedDocument {
  const normalized = rawText.replace(/\r\n/g, '\n').replace(/\r/g, '\n');
  const { title: fmTitle, body } = stripFrontmatter(normalized);
  const resolvedTitle = fmTitle || fileName.replace(/\.(md|markdown)$/i, '') || 'Markdown 문서';

  const allLines = body.split('\n');
  const rawFootnoteDefs = new Map<string, string>();
  const contentLines: string[] = [];

  for (let i = 0; i < allLines.length; i++) {
    const line = allLines[i];
    const fnMatch = line.trim().match(FOOTNOTE_DEF_REGEX);
    if (fnMatch) {
      const fnId = fnMatch[1].trim();
      let fnText = fnMatch[2].trim();
      while (i + 1 < allLines.length && allLines[i + 1].startsWith('  ') && !FOOTNOTE_DEF_REGEX.test(allLines[i + 1].trim())) {
        fnText += ' ' + allLines[i + 1].trim();
        i++;
      }
      rawFootnoteDefs.set(fnId, cleanInlineMarkdown(fnText));
    } else {
      contentLines.push(line);
    }
  }

  const paragraphs: ParagraphBlock[] = [];
  const toc: TocEntry[] = [];
  const footnotes: Record<string, FootnoteItem> = {};
  const fnIdToNum = new Map<string, string>();
  let nextFnNum = 1;
  let inReferenceSection = false;

  const resolveFootnoteNum = (fnId: string): string | null => {
    const existing = fnIdToNum.get(fnId);
    if (existing) return existing;
    const def = rawFootnoteDefs.get(fnId);
    if (!def) return null;
    const num = String(nextFnNum++);
    fnIdToNum.set(fnId, num);
    footnotes[num] = { number: num, text: def };
    return num;
  };

  const pushParagraph = (rawBlock: string, headingLevel: number) => {
    const preCleaned = cleanInlineMarkdown(rawBlock);
    let cleanText = '';
    const fnRefs: FootnoteRef[] = [];
    let cursor = 0;
    FOOTNOTE_REF_REGEX.lastIndex = 0;
    let m: RegExpExecArray | null;
    while ((m = FOOTNOTE_REF_REGEX.exec(preCleaned)) !== null) {
      cleanText += preCleaned.slice(cursor, m.index);
      const fnNum = resolveFootnoteNum(m[1].trim());
      if (fnNum) {
        fnRefs.push({ number: fnNum, charOffset: cleanText.length });
      }
      cursor = m.index + m[0].length;
    }
    cleanText += preCleaned.slice(cursor);
    cleanText = cleanText.replace(/\s{2,}/g, ' ').trim();
    if (!cleanText) return;

    const effHeading = headingLevel > 0 ? headingLevel : detectHeadingLevel(cleanText);
    if (isReferenceHeading(cleanText)) inReferenceSection = true;

    const idx = paragraphs.length;
    const isHeading = effHeading > 0;
    paragraphs.push({
      index: idx,
      text: cleanText,
      isHeading,
      headingLevel: effHeading,
      isReferenceSection: inReferenceSection,
      footnoteRefs: fnRefs,
    });
    if (isHeading) {
      toc.push({ title: cleanText, paragraphIndex: idx, level: effHeading });
    }
  };

  let paraBuf: string[] = [];
  const flushPara = () => {
    if (paraBuf.length === 0) return;
    const joined = paraBuf.join(' ').trim();
    paraBuf = [];
    if (joined) pushParagraph(joined, 0);
  };

  for (let i = 0; i < contentLines.length; i++) {
    const line = contentLines[i];
    const trimmed = line.trim();

    if (trimmed.startsWith('```') || trimmed.startsWith('~~~')) {
      flushPara();
      const fence = trimmed.slice(0, 3);
      i++;
      while (i < contentLines.length && !contentLines[i].trim().startsWith(fence)) i++;
      continue;
    }
    if (!trimmed) {
      flushPara();
      continue;
    }
    if (/^(?:-{3,}|\*{3,}|_{3,})$/.test(trimmed)) {
      flushPara();
      continue;
    }
    const hMatch = trimmed.match(HEADING_REGEX);
    if (hMatch) {
      flushPara();
      pushParagraph(hMatch[2].trim(), Math.min(3, hMatch[1].length));
      continue;
    }
    const bqMatch = line.match(BLOCKQUOTE_REGEX);
    if (bqMatch) {
      flushPara();
      const qLines = [bqMatch[1].trim()];
      while (i + 1 < contentLines.length) {
        const nextBq = contentLines[i + 1].match(BLOCKQUOTE_REGEX);
        if (!nextBq) break;
        qLines.push(nextBq[1].trim());
        i++;
      }
      pushParagraph(qLines.join(' '), 0);
      continue;
    }
    if (trimmed.startsWith('|') && trimmed.endsWith('|') && i + 1 < contentLines.length && TABLE_SEP_REGEX.test(contentLines[i + 1].trim())) {
      flushPara();
      while (i < contentLines.length && contentLines[i].trim().startsWith('|')) i++;
      i--;
      continue;
    }
    const listMatch = line.match(LIST_ITEM_REGEX);
    if (listMatch) {
      flushPara();
      pushParagraph(listMatch[1].trim(), 0);
      continue;
    }
    paraBuf.push(trimmed);
  }
  flushPara();

  if (paragraphs.length === 0) {
    throw new Error('Markdown 파일에서 읽을 수 있는 본문을 찾을 수 없습니다.');
  }

  return {
    id: `md_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
    title: resolvedTitle,
    format: 'MARKDOWN',
    pageCount: 1,
    paragraphs,
    footnotes,
    toc,
  };
}

function parsePlainText(rawText: string, fileName: string): ParsedDocument {
  const normalized = rawText.replace(/\r\n/g, '\n').replace(/\r/g, '\n');
  const blocks = normalized
    .split(/\n\s*\n+/)
    .map((b) => b.replace(/\s+/g, ' ').trim())
    .filter(Boolean);

  if (blocks.length === 0) {
    throw new Error('텍스트 파일에 내용이 없습니다.');
  }

  const paragraphs: ParagraphBlock[] = [];
  const toc: TocEntry[] = [];
  let inReferenceSection = false;

  for (const block of blocks) {
    const headingLevel = detectHeadingLevel(block);
    if (isReferenceHeading(block)) inReferenceSection = true;
    const idx = paragraphs.length;
    const isHeading = headingLevel > 0;
    paragraphs.push({
      index: idx,
      text: block,
      isHeading,
      headingLevel,
      isReferenceSection: inReferenceSection,
      footnoteRefs: [],
    });
    if (isHeading) {
      toc.push({ title: block, paragraphIndex: idx, level: headingLevel });
    }
  }

  return {
    id: `txt_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
    title: fileName.replace(/\.txt$/i, '') || '텍스트 문서',
    format: 'TXT',
    pageCount: 1,
    paragraphs,
    footnotes: {},
    toc,
  };
}

export async function parseMarkdownFile(file: File): Promise<ParsedDocument> {
  const buf = await file.arrayBuffer();
  return parseMarkdownText(decodeBytes(buf), file.name);
}

export async function parseTxtFile(file: File): Promise<ParsedDocument> {
  const buf = await file.arrayBuffer();
  return parsePlainText(decodeBytes(buf), file.name);
}
