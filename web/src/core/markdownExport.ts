import {
  HIGHLIGHT_LABELS,
  type AnnotationItem,
  type NoteExportFormat,
  type ParsedDocument,
} from '../types/document';

function formatTimestamp(epochMs: number): string {
  const d = new Date(epochMs);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function buildAnnotationsMarkdown(doc: ParsedDocument, annotations: AnnotationItem[]): string {
  const lines: string[] = [];
  lines.push(`# ${doc.title}`);
  lines.push('');
  lines.push(`- 형식: ${doc.format}`);
  lines.push(`- 내보낸 시각: ${formatTimestamp(Date.now())}`);
  lines.push(`- 총 기록 수: ${annotations.length}건`);
  lines.push('');
  lines.push('---');
  lines.push('');

  const sorted = [...annotations].sort(
    (a, b) => a.paragraphIndex - b.paragraphIndex || a.segmentIndex - b.segmentIndex,
  );

  sorted.forEach((item, idx) => {
    const colorLabel = HIGHLIGHT_LABELS[item.color] ?? '노랑';
    lines.push(`## ${idx + 1}. [${colorLabel} 하이라이트] (문단 ${item.paragraphIndex + 1})`);
    lines.push('');
    lines.push(`> ${item.quoteText}`);
    lines.push('');
    if (item.noteText?.trim()) {
      lines.push(`- **텍스트 메모**: ${item.noteText.trim()}`);
    }
    if (item.voiceMemoBlob && item.voiceDurationMs) {
      lines.push(`- **음성 메모**: 녹음 파일 첨부 (${(item.voiceDurationMs / 1000).toFixed(1)}초)`);
    }
    lines.push(`- 기록 시각: ${formatTimestamp(item.createdAtEpochMs)}`);
    lines.push('');
  });

  return lines.join('\n');
}

export function buildAnnotationsPlainText(doc: ParsedDocument, annotations: AnnotationItem[]): string {
  const lines: string[] = [];
  lines.push(doc.title);
  lines.push(`형식: ${doc.format} | 내보낸 시각: ${formatTimestamp(Date.now())} | 총 기록 수: ${annotations.length}건`);
  lines.push('========================================');
  lines.push('');

  const sorted = [...annotations].sort(
    (a, b) => a.paragraphIndex - b.paragraphIndex || a.segmentIndex - b.segmentIndex,
  );

  sorted.forEach((item, idx) => {
    const colorLabel = HIGHLIGHT_LABELS[item.color] ?? '노랑';
    lines.push(`[${idx + 1}] ${colorLabel} 하이라이트 (문단 ${item.paragraphIndex + 1})`);
    lines.push(item.quoteText);
    if (item.noteText?.trim()) {
      lines.push(`메모: ${item.noteText.trim()}`);
    }
    if (item.voiceMemoBlob && item.voiceDurationMs) {
      lines.push(`음성 메모: 녹음 파일 첨부 (${(item.voiceDurationMs / 1000).toFixed(1)}초)`);
    }
    lines.push(`기록 시각: ${formatTimestamp(item.createdAtEpochMs)}`);
    lines.push('----------------------------------------');
    lines.push('');
  });

  return lines.join('\n');
}

export function buildAnnotationsExport(
  doc: ParsedDocument,
  annotations: AnnotationItem[],
  format: NoteExportFormat,
): string {
  return format === 'TXT'
    ? buildAnnotationsPlainText(doc, annotations)
    : buildAnnotationsMarkdown(doc, annotations);
}

export function downloadAnnotationsFile(
  filename: string,
  content: string,
  format: NoteExportFormat = 'MARKDOWN',
): void {
  const ext = format === 'TXT' ? '.txt' : '.md';
  const mime = format === 'TXT' ? 'text/plain;charset=utf-8' : 'text/markdown;charset=utf-8';
  const safeName = filename.replace(/[\\/:*?"<>|]/g, '_').trim() || 'geulsum_notes';
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = safeName.endsWith(ext) ? safeName : `${safeName}${ext}`;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}

export function downloadMarkdownFile(filename: string, content: string): void {
  downloadAnnotationsFile(filename, content, 'MARKDOWN');
}
