import React, { useEffect, useRef, useState } from 'react';
import * as pdfjsLib from 'pdfjs-dist';
import type { TextRect } from '../types/document';
import { ChevronLeft, ChevronRight, FileText } from 'lucide-react';

interface PdfOriginalPaneProps {
  rawFileData?: Uint8Array;
  activePageIndex: number;
  highlightRects: TextRect[];
  totalPages: number;
}

export const PdfOriginalPane: React.FC<PdfOriginalPaneProps> = ({
  rawFileData,
  activePageIndex,
  highlightRects,
  totalPages,
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [pdfDoc, setPdfDoc] = useState<pdfjsLib.PDFDocumentProxy | null>(null);
  const [displayPage, setDisplayPage] = useState(activePageIndex + 1);
  const [canvasSize, setCanvasSize] = useState({ width: 0, height: 0 });
  const [renderError, setRenderError] = useState<string | null>(null);

  useEffect(() => {
    setDisplayPage(Math.max(1, Math.min(totalPages || 1, activePageIndex + 1)));
  }, [activePageIndex, totalPages]);

  useEffect(() => {
    if (!rawFileData) {
      setPdfDoc(null);
      return;
    }
    let cancelled = false;
    const task = pdfjsLib.getDocument({ data: rawFileData.slice() });
    task.promise
      .then((doc) => {
        if (!cancelled) {
          setPdfDoc(doc);
          setRenderError(null);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setRenderError(err instanceof Error ? err.message : 'PDF 렌더링 오류');
        }
      });
    return () => {
      cancelled = true;
    };
  }, [rawFileData]);

  useEffect(() => {
    if (!pdfDoc || !canvasRef.current) return;
    let cancelled = false;
    const pageNum = Math.max(1, Math.min(pdfDoc.numPages, displayPage));
    pdfDoc.getPage(pageNum).then((page) => {
      if (cancelled || !canvasRef.current) return;
      const scale = 1.45;
      const viewport = page.getViewport({ scale });
      const canvas = canvasRef.current;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;
      canvas.width = viewport.width;
      canvas.height = viewport.height;
      setCanvasSize({ width: viewport.width, height: viewport.height });
      page.render({ canvasContext: ctx, viewport });
    });
    return () => {
      cancelled = true;
    };
  }, [pdfDoc, displayPage]);

  if (!rawFileData) {
    return (
      <div
        className="flex h-full flex-col items-center justify-center gap-3 p-8 text-center"
        style={{ background: 'var(--bg)', color: 'var(--muted)' }}
      >
        <FileText className="h-10 w-10 opacity-40" />
        <p className="text-sm font-medium">
          PDF 파일을 열면 원본 페이지가 이곳에 나란히 표시되며,<br />
          현재 읽고 있는 문장 위치가 노란 박스로 동기화됩니다.
        </p>
      </div>
    );
  }

  const pageRects = highlightRects.filter((r) => r.pageIndex === displayPage - 1);

  return (
    <div
      className="flex h-full flex-col"
      style={{ background: 'var(--surface-2)' }}
    >
      <div
        className="flex items-center justify-between border-b px-4 py-2 text-xs font-semibold"
        style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--muted)' }}
      >
        <span>원본 PDF 페이지</span>
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={() => setDisplayPage((p) => Math.max(1, p - 1))}
            disabled={displayPage <= 1}
            className="rounded p-1 hover:opacity-80 disabled:opacity-30"
            aria-label="이전 페이지"
          >
            <ChevronLeft className="h-4 w-4" />
          </button>
          <span style={{ color: 'var(--ink)' }}>
            {displayPage} / {pdfDoc?.numPages ?? totalPages} 쪽
          </span>
          <button
            type="button"
            onClick={() => setDisplayPage((p) => Math.min(pdfDoc?.numPages ?? totalPages, p + 1))}
            disabled={displayPage >= (pdfDoc?.numPages ?? totalPages)}
            className="rounded p-1 hover:opacity-80 disabled:opacity-30"
            aria-label="다음 페이지"
          >
            <ChevronRight className="h-4 w-4" />
          </button>
        </div>
      </div>

      <div className="geulsum-scroll flex-1 overflow-auto p-4">
        {renderError ? (
          <div className="rounded-xl border p-4 text-sm text-red-600" style={{ borderColor: 'var(--border)', background: 'var(--surface)' }}>
            {renderError}
          </div>
        ) : (
          <div className="relative mx-auto w-fit overflow-hidden rounded-lg shadow-md">
            <canvas ref={canvasRef} className="block max-w-full h-auto bg-white" />
            {canvasSize.width > 0 &&
              pageRects.map((rect, idx) => (
                <div
                  key={idx}
                  className="pointer-events-none absolute rounded-xs transition-all duration-200"
                  style={{
                    left: `${rect.left * 100}%`,
                    top: `${rect.top * 100}%`,
                    width: `${Math.max(0.01, rect.right - rect.left) * 100}%`,
                    height: `${Math.max(0.012, rect.bottom - rect.top) * 100}%`,
                    background: 'rgba(253, 224, 71, 0.42)',
                    boxShadow: '0 0 0 1px rgba(234, 179, 8, 0.65)',
                  }}
                />
              ))}
          </div>
        )}
      </div>
    </div>
  );
};
