import { HIGHLIGHT_LABELS, type AnnotationItem, type ParsedDocument } from '../types/document';

export function buildAnnotationsMarkdown(doc: ParsedDocument, annotations: AnnotationItem[]): string {
  const lines: string[] = [];
  lines.push(`# ${doc.title}`);
  lines.push('');
  lines.push(`- 형식: ${doc.format}`);
  lines.push(`- 총 메모·형광펜: ${annotations.length}개`);
  lines.push('');
  lines.push('---');
  lines.push('');

  const sorted = [...annotations].sort(
    (a, b) => a.paragraphIndex - b.paragraphIndex || a.segmentIndex - b.segmentIndex,
  );

  for (const item of sorted) {
    const colorLabel = HIGHLIGHT_LABELS[item.color] ?? '노랑';
    lines.push(`### [${colorLabel}] 문단 ${item.paragraphIndex + 1}`);
    lines.push('');
    lines.push(`> ${item.quoteText}`);
    if (item.noteText?.trim()) {
      lines.push('');
      lines.push(`**메모:** ${item.noteText.trim()}`);
    }
    lines.push('');
  }

  return lines.join('\n');
}

export function downloadMarkdownFile(filename: string, content: string): void {
  const safeName = filename.replace(/[\\/:*?"<>|]/g, '_').trim() || 'geulsum_notes';
  const blob = new Blob([content], { type: 'text/markdown;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = safeName.endsWith('.md') ? safeName : `${safeName}.md`;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}
