import React, { useEffect, useMemo, useRef } from 'react';
import {
  HIGHLIGHT_HEX,
  type AnnotationItem,
  type ParsedDocument,
  type SpeechSegment,
} from '../types/document';
import { buildRichDocumentHtml } from '../parsers/richHtmlBuilder';

interface RichHtmlOriginalPaneProps {
  document: ParsedDocument;
  segments: SpeechSegment[];
  currentIndex: number;
  annotations: AnnotationItem[];
  fontSizePx: number;
  onSelectSegment: (segmentIndex: number) => void;
  onContextSegment: (segmentIndex: number) => void;
  onFootnoteClick: (fnNum: string) => void;
}

export const RichHtmlOriginalPane: React.FC<RichHtmlOriginalPaneProps> = ({
  document,
  segments,
  currentIndex,
  annotations,
  fontSizePx,
  onSelectSegment,
  onContextSegment,
  onFootnoteClick,
}) => {
  const containerRef = useRef<HTMLDivElement | null>(null);

  const html = useMemo(() => buildRichDocumentHtml(document, segments), [document, segments]);

  useEffect(() => {
    const root = containerRef.current;
    if (!root) return;

    const annMap = new Map<number, string>();
    for (const ann of annotations) {
      annMap.set(ann.segmentIndex, HIGHLIGHT_HEX[ann.color] ?? '#FDE047');
    }

    const spans = root.querySelectorAll<HTMLElement>('.gs-seg');
    spans.forEach((el) => {
      const idx = Number(el.dataset.idx);
      const isActive = idx === currentIndex;
      const annColor = annMap.get(idx);
      if (isActive) {
        el.style.background = 'var(--highlight-bg)';
        el.style.boxShadow = '0 0 0 2px var(--highlight-ring)';
        el.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
      } else if (annColor) {
        el.style.background = `${annColor}66`;
        el.style.boxShadow = 'none';
      } else {
        el.style.background = 'transparent';
        el.style.boxShadow = 'none';
      }
    });
  }, [html, currentIndex, annotations]);

  const handleClick = (e: React.MouseEvent<HTMLDivElement>) => {
    const target = e.target as HTMLElement | null;
    if (!target) return;
    const fnBtn = target.closest<HTMLElement>('.gs-fn-chip');
    if (fnBtn?.dataset.fn) {
      e.stopPropagation();
      onFootnoteClick(fnBtn.dataset.fn);
      return;
    }
    const segEl = target.closest<HTMLElement>('.gs-seg');
    if (segEl?.dataset.idx !== undefined) {
      const idx = Number(segEl.dataset.idx);
      if (!Number.isNaN(idx)) onSelectSegment(idx);
    }
  };

  const handleContextMenu = (e: React.MouseEvent<HTMLDivElement>) => {
    const target = e.target as HTMLElement | null;
    const segEl = target?.closest<HTMLElement>('.gs-seg');
    if (segEl?.dataset.idx !== undefined) {
      e.preventDefault();
      const idx = Number(segEl.dataset.idx);
      if (!Number.isNaN(idx)) onContextSegment(idx);
    }
  };

  return (
    <div className="geulsum-scroll h-full overflow-y-auto p-5 md:p-8" style={{ background: 'var(--bg)' }}>
      <style>{`
        .gs-rich-doc { max-width: 44rem; margin: 0 auto; padding: 2rem 2.25rem; border-radius: 1rem; border: 1px solid var(--border); background: var(--surface); color: var(--ink); line-height: 1.85; word-break: keep-all; }
        .gs-doc-header { border-bottom: 1px solid var(--border); padding-bottom: 1rem; margin-bottom: 1.5rem; }
        .gs-doc-badge { display: inline-block; font-size: 11px; font-weight: 700; padding: 2px 8px; border-radius: 999px; background: var(--footnote-bg); color: var(--accent); margin-bottom: 0.5rem; }
        .gs-doc-title { font-size: 1.35em; font-weight: 800; line-height: 1.35; margin: 0; }
        .gs-h { font-weight: 800; margin: 1.4em 0 0.6em; line-height: 1.4; }
        .gs-h1 { font-size: 1.2em; border-bottom: 1px solid var(--border); padding-bottom: 0.35em; }
        .gs-h2 { font-size: 1.08em; }
        .gs-h3 { font-size: 1em; }
        .gs-p { margin: 0 0 1em; }
        .gs-muted { opacity: 0.55; font-size: 0.9em; }
        .gs-table-block { margin: 1em 0; padding: 0.75rem 1rem; border-radius: 0.75rem; border: 1px solid var(--border); background: var(--surface-2); font-size: 0.88em; }
        .gs-seg { cursor: pointer; border-radius: 3px; padding: 1px 2px; transition: background 0.15s; }
        .gs-seg:hover { outline: 1px dashed var(--accent); }
        .gs-fn-chip { margin: 0 2px; padding: 0 5px; border-radius: 4px; font-size: 0.75em; font-weight: 700; background: var(--footnote-bg); color: var(--footnote-ink); cursor: pointer; vertical-align: super; }
        .gs-footnotes { margin-top: 2rem; padding-top: 1rem; border-top: 1px solid var(--border); font-size: 0.85em; color: var(--muted); }
        .gs-fn-title { font-weight: 700; margin-bottom: 0.5rem; color: var(--ink); }
        .gs-fn-item { margin-bottom: 0.4rem; }
      `}</style>
      <div
        ref={containerRef}
        className="gs-rich-doc shadow-sm"
        style={{ fontSize: `${fontSizePx}px` }}
        onClick={handleClick}
        onContextMenu={handleContextMenu}
        dangerouslySetInnerHTML={{ __html: html }}
      />
    </div>
  );
};
