import * as pdfjsLib from 'pdfjs-dist';
import pdfjsWorker from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import type { ParsedDocument } from '../types/document';
import { buildDocumentFromPageSpans, type RawSpan } from './pdfLayout';

pdfjsLib.GlobalWorkerOptions.workerSrc = pdfjsWorker;

export async function parsePdfFile(file: File): Promise<ParsedDocument> {
  const buffer = await file.arrayBuffer();
  const rawBytes = new Uint8Array(buffer);
  const loadingTask = pdfjsLib.getDocument({ data: rawBytes.slice() });
  const pdf = await loadingTask.promise;

  const pagesRawSpans: RawSpan[][] = [];

  for (let p = 1; p <= pdf.numPages; p++) {
    const page = await pdf.getPage(p);
    const viewport = page.getViewport({ scale: 1 });
    const content = await page.getTextContent();

    const rawSpans: RawSpan[] = [];
    const pageW = Math.max(viewport.width, 1);
    const pageH = Math.max(viewport.height, 1);

    for (const item of content.items) {
      if (!('str' in item) || !item.str.trim()) continue;
      const tx = pdfjsLib.Util.transform(viewport.transform, item.transform);
      const x = tx[4];
      const baselineY = tx[5];
      const h = Math.max(Math.hypot(tx[2], tx[3]), Math.abs(item.height || 0), 8);
      const w = Math.max(item.width || 0, 2);

      const left = Math.max(0, Math.min(1, x / pageW));
      const right = Math.max(left, Math.min(1, (x + w) / pageW));
      const top = Math.max(0, Math.min(1, (baselineY - h) / pageH));
      const bottom = Math.max(top, Math.min(1, baselineY / pageH));

      rawSpans.push({
        text: item.str,
        left,
        top,
        right,
        bottom,
        fontSize: h,
        fontNorm: h / pageW,
        pageIndex: p - 1,
      });
    }

    pagesRawSpans.push(rawSpans);
  }

  const { paragraphs, footnotes, toc } = buildDocumentFromPageSpans(pagesRawSpans);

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
