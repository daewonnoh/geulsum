import type { ParsedDocument } from '../types/document';
import { parsePdfFile } from './pdfParser';
import { parseDocxFile } from './docxParser';
import { parseHwpxFile } from './hwpxParser';
import { parseEpubFile } from './epubParser';

export async function parseDocumentFile(file: File): Promise<ParsedDocument> {
  const lower = file.name.toLowerCase();
  if (lower.endsWith('.pdf')) {
    return parsePdfFile(file);
  }
  if (lower.endsWith('.docx')) {
    return parseDocxFile(file);
  }
  if (lower.endsWith('.hwpx')) {
    return parseHwpxFile(file);
  }
  if (lower.endsWith('.epub')) {
    return parseEpubFile(file);
  }
  throw new Error('지원하지 않는 파일 형식입니다. PDF, DOCX, HWPX, EPUB 파일을 선택해 주세요.');
}
