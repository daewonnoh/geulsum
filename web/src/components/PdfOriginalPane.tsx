import React, { useEffect, useMemo, useRef, useState } from 'react';
import * as pdfjsLib from 'pdfjs-dist';
import {
  DEFAULT_CROP_MARGINS,
  HIGHLIGHT_HEX,
  isDefaultCropMargins,
  type AnnotationItem,
  type CropMargins,
  type ParagraphBlock,
  type SpeechSegment,
  type TextRect,
} from '../types/document';
import { ChevronLeft, ChevronRight, Crop, FileText, ZoomIn, ZoomOut } from 'lucide-react';

interface PdfOriginalPaneProps {
  rawFileData?: Uint8Array;
  activePageIndex: number;
  highlightRects: TextRect[];
  totalPages: number;
  segments: SpeechSegment[];
  paragraphs: ParagraphBlock[];
  annotations: AnnotationItem[];
  cropMargins: CropMargins;
  isCropEditMode: boolean;
  onToggleCropEdit: () => void;
  onSaveCropMargins: (margins: CropMargins) => void;
  onSelectSegment: (segmentIndex: number) => void;
  onContextSegment: (segmentIndex: number) => void;
}

export const PdfOriginalPane: React.FC<PdfOriginalPaneProps> = ({
  rawFileData,
  activePageIndex,
  highlightRects,
  totalPages,
  segments,
  paragraphs,
  annotations,
  cropMargins,
  isCropEditMode,
  onToggleCropEdit,
  onSaveCropMargins,
  onSelectSegment,
  onContextSegment,
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [pdfDoc, setPdfDoc] = useState<pdfjsLib.PDFDocumentProxy | null>(null);
  const [displayPage, setDisplayPage] = useState(activePageIndex + 1);
  const [zoomScale, setZoomScale] = useState(1.45);
  const [canvasSize, setCanvasSize] = useState({ width: 0, height: 0 });
  const [renderError, setRenderError] = useState<string | null>(null);
  const [draftCrop, setDraftCrop] = useState<CropMargins>(cropMargins);

  useEffect(() => {
    setDraftCrop(cropMargins);
  }, [cropMargins, isCropEditMode]);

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
    let renderTask: pdfjsLib.RenderTask | null = null;
    const pageNum = Math.max(1, Math.min(pdfDoc.numPages, displayPage));
    pdfDoc.getPage(pageNum).then((page) => {
      if (cancelled || !canvasRef.current) return;
      const viewport = page.getViewport({ scale: zoomScale });
      const canvas = canvasRef.current;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;
      canvas.width = viewport.width;
      canvas.height = viewport.height;
      setCanvasSize({ width: viewport.width, height: viewport.height });
      renderTask = page.render({ canvasContext: ctx, viewport });
      renderTask.promise.catch(() => {});
    });
    return () => {
      cancelled = true;
      renderTask?.cancel();
    };
  }, [pdfDoc, displayPage, zoomScale]);

  const pageAnnotationRects = useMemo(() => {
    const pageIdx = displayPage - 1;
    const out: { rect: TextRect; color: string }[] = [];
    for (const ann of annotations) {
      const seg = segments[ann.segmentIndex];
      const rects =
        seg && seg.rects.length > 0
          ? seg.rects
          : paragraphs[ann.paragraphIndex]?.rects ?? [];
      const hex = HIGHLIGHT_HEX[ann.color] ?? '#FDE047';
      for (const r of rects) {
        if (r.pageIndex === pageIdx) {
          out.push({ rect: r, color: hex });
        }
      }
    }
    return out;
  }, [annotations, segments, paragraphs, displayPage]);

  const findSegmentAtNormalized = (nx: number, ny: number): number => {
    const pageIdx = displayPage - 1;
    const hitSeg = segments.findIndex(
      (seg) =>
        !seg.isFootnote &&
        seg.rects.some(
          (r) =>
            r.pageIndex === pageIdx &&
            nx >= r.left - 0.02 &&
            nx <= r.right + 0.02 &&
            ny >= r.top - 0.015 &&
            ny <= r.bottom + 0.015,
        ),
    );
    if (hitSeg >= 0) return hitSeg;
    const hitPara = paragraphs.find((p) =>
      (p.rects ?? []).some(
        (r) =>
          r.pageIndex === pageIdx &&
          nx >= r.left - 0.03 &&
          nx <= r.right + 0.03 &&
          ny >= r.top - 0.02 &&
          ny <= r.bottom + 0.02,
      ),
    );
    if (hitPara) {
      return segments.findIndex((s) => !s.isFootnote && s.paragraphIndex === hitPara.index);
    }
    return -1;
  };

  const handleCanvasPointer = (e: React.MouseEvent<HTMLDivElement>, isContext: boolean) => {
    const box = e.currentTarget.getBoundingClientRect();
    if (box.width <= 0 || box.height <= 0) return;
    const activeCrop = isCropEditMode ? DEFAULT_CROP_MARGINS : cropMargins;
    const relX = (e.clientX - box.left) / box.width;
    const relY = (e.clientY - box.top) / box.height;
    const nx = activeCrop.left + relX * (activeCrop.right - activeCrop.left);
    const ny = activeCrop.top + relY * (activeCrop.bottom - activeCrop.top);
    const idx = findSegmentAtNormalized(nx, ny);
    if (idx >= 0) {
      if (isContext) {
        e.preventDefault();
        onContextSegment(idx);
      } else {
        onSelectSegment(idx);
      }
    }
  };

  if (!rawFileData) {
    return (
      <div
        className="flex h-full flex-col items-center justify-center gap-3 p-8 text-center"
        style={{ background: 'var(--bg)', color: 'var(--muted)' }}
      >
        <FileText className="h-10 w-10 opacity-40" />
        <p className="text-sm font-medium">
          PDF 파일을 열면 원본 페이지가 이곳에 나란히 표시되며,<br />
          문장을 클릭하면 해당 위치부터 바로 낭독합니다.
        </p>
      </div>
    );
  }

  const pageRects = highlightRects.filter((r) => r.pageIndex === displayPage - 1);
  const appliedCrop = isCropEditMode ? DEFAULT_CROP_MARGINS : cropMargins;
  const hasCrop = !isDefaultCropMargins(appliedCrop);
  const cropW = Math.max(0.2, appliedCrop.right - appliedCrop.left);
  const cropH = Math.max(0.2, appliedCrop.bottom - appliedCrop.top);

  const mapRectStyle = (rect: TextRect) => {
    const leftPct = ((rect.left - appliedCrop.left) / cropW) * 100;
    const topPct = ((rect.top - appliedCrop.top) / cropH) * 100;
    const widthPct = (Math.max(0.01, rect.right - rect.left) / cropW) * 100;
    const heightPct = (Math.max(0.012, rect.bottom - rect.top) / cropH) * 100;
    return {
      left: `${leftPct}%`,
      top: `${topPct}%`,
      width: `${widthPct}%`,
      height: `${heightPct}%`,
    };
  };

  return (
    <div className="flex h-full flex-col" style={{ background: 'var(--surface-2)' }}>
      <div
        className="flex flex-wrap items-center justify-between gap-2 border-b px-3 py-2 text-xs font-semibold"
        style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--muted)' }}
      >
        <div className="flex items-center gap-1.5">
          <span>원본 PDF</span>
          <button
            type="button"
            onClick={onToggleCropEdit}
            className="inline-flex items-center gap-1 rounded-lg border px-2 py-1 text-[11px] font-bold transition"
            style={{
              borderColor: isCropEditMode || !isDefaultCropMargins(cropMargins) ? 'var(--accent)' : 'var(--border)',
              background: isCropEditMode ? 'var(--accent)' : 'var(--surface-2)',
              color: isCropEditMode ? '#fff' : 'var(--ink)',
            }}
            title="상하좌우 여백 자르기"
          >
            <Crop className="h-3 w-3" />
            {isCropEditMode ? '여백 편집 닫기' : '여백 자르기'}
          </button>
        </div>

        <div className="flex items-center gap-2">
          <div className="flex items-center gap-1 rounded-lg border px-1 py-0.5" style={{ borderColor: 'var(--border)' }}>
            <button
              type="button"
              onClick={() => setZoomScale((z) => Math.max(0.8, Math.round((z - 0.2) * 100) / 100))}
              className="rounded p-1 hover:opacity-80"
              aria-label="축소"
            >
              <ZoomOut className="h-3.5 w-3.5" />
            </button>
            <button
              type="button"
              onClick={() => setZoomScale(1.45)}
              className="min-w-[40px] text-center text-[11px] font-bold tabular-nums"
              style={{ color: 'var(--ink)' }}
              title="기본 배율로 복귀"
            >
              {Math.round((zoomScale / 1.45) * 100)}%
            </button>
            <button
              type="button"
              onClick={() => setZoomScale((z) => Math.min(3.2, Math.round((z + 0.2) * 100) / 100))}
              className="rounded p-1 hover:opacity-80"
              aria-label="확대"
            >
              <ZoomIn className="h-3.5 w-3.5" />
            </button>
          </div>

          <div className="flex items-center gap-1">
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
      </div>

      {isCropEditMode && (
        <div
          className="space-y-2 border-b px-4 py-3 text-xs"
          style={{ borderColor: 'var(--border)', background: 'var(--surface)' }}
        >
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
            <label className="space-y-1">
              <div className="flex justify-between"><span>왼쪽</span><span>{Math.round(draftCrop.left * 100)}%</span></div>
              <input
                type="range"
                min={0}
                max={0.35}
                step={0.01}
                value={draftCrop.left}
                onChange={(e) => setDraftCrop((m) => ({ ...m, left: parseFloat(e.target.value) }))}
                className="w-full accent-indigo-700"
              />
            </label>
            <label className="space-y-1">
              <div className="flex justify-between"><span>오른쪽</span><span>{Math.round((1 - draftCrop.right) * 100)}%</span></div>
              <input
                type="range"
                min={0.65}
                max={1}
                step={0.01}
                value={draftCrop.right}
                onChange={(e) => setDraftCrop((m) => ({ ...m, right: parseFloat(e.target.value) }))}
                className="w-full accent-indigo-700"
              />
            </label>
            <label className="space-y-1">
              <div className="flex justify-between"><span>위쪽</span><span>{Math.round(draftCrop.top * 100)}%</span></div>
              <input
                type="range"
                min={0}
                max={0.35}
                step={0.01}
                value={draftCrop.top}
                onChange={(e) => setDraftCrop((m) => ({ ...m, top: parseFloat(e.target.value) }))}
                className="w-full accent-indigo-700"
              />
            </label>
            <label className="space-y-1">
              <div className="flex justify-between"><span>아래쪽</span><span>{Math.round((1 - draftCrop.bottom) * 100)}%</span></div>
              <input
                type="range"
                min={0.65}
                max={1}
                step={0.01}
                value={draftCrop.bottom}
                onChange={(e) => setDraftCrop((m) => ({ ...m, bottom: parseFloat(e.target.value) }))}
                className="w-full accent-indigo-700"
              />
            </label>
          </div>
          <div className="flex justify-end gap-2">
            <button
              type="button"
              onClick={() => setDraftCrop({ ...DEFAULT_CROP_MARGINS })}
              className="rounded-lg border px-2.5 py-1 font-bold"
              style={{ borderColor: 'var(--border)', color: 'var(--muted)' }}
            >
              초기화
            </button>
            <button
              type="button"
              onClick={() => onSaveCropMargins(draftCrop)}
              className="rounded-lg px-3 py-1 font-bold text-white"
              style={{ background: 'var(--accent)' }}
            >
              적용
            </button>
          </div>
        </div>
      )}

      <div className="geulsum-scroll flex-1 overflow-auto p-4">
        {renderError ? (
          <div className="rounded-xl border p-4 text-sm text-red-600" style={{ borderColor: 'var(--border)', background: 'var(--surface)' }}>
            {renderError}
          </div>
        ) : (
          <div
            onClick={(e) => handleCanvasPointer(e, false)}
            onContextMenu={(e) => handleCanvasPointer(e, true)}
            className="relative mx-auto w-fit cursor-pointer overflow-hidden rounded-lg shadow-md"
            style={
              hasCrop && canvasSize.width > 0
                ? {
                    width: `${canvasSize.width * cropW}px`,
                    height: `${canvasSize.height * cropH}px`,
                  }
                : undefined
            }
            title="클릭: 해당 문장부터 낭독 · 우클릭: 형광펜/메모/AI 질문"
          >
            <canvas
              ref={canvasRef}
              className="block bg-white"
              style={
                hasCrop && canvasSize.width > 0
                  ? {
                      transform: `translate(${-appliedCrop.left * canvasSize.width}px, ${-appliedCrop.top * canvasSize.height}px)`,
                    }
                  : { maxWidth: '100%', height: 'auto' }
              }
            />

            {/* Crop preview guides when editing */}
            {isCropEditMode && canvasSize.width > 0 && (
              <div
                className="pointer-events-none absolute border-2 border-dashed border-indigo-500"
                style={{
                  left: `${draftCrop.left * 100}%`,
                  top: `${draftCrop.top * 100}%`,
                  width: `${(draftCrop.right - draftCrop.left) * 100}%`,
                  height: `${(draftCrop.bottom - draftCrop.top) * 100}%`,
                  boxShadow: '0 0 0 9999px rgba(15, 23, 42, 0.35)',
                }}
              />
            )}

            {/* Saved annotation highlights */}
            {canvasSize.width > 0 &&
              pageAnnotationRects.map(({ rect, color }, idx) => (
                <div
                  key={`ann_${idx}`}
                  className="pointer-events-none absolute rounded-xs"
                  style={{
                    ...mapRectStyle(rect),
                    background: color,
                    opacity: 0.34,
                  }}
                />
              ))}

            {/* Active reading highlight */}
            {canvasSize.width > 0 &&
              pageRects.map((rect, idx) => (
                <div
                  key={idx}
                  className="pointer-events-none absolute rounded-xs transition-all duration-200"
                  style={{
                    ...mapRectStyle(rect),
                    background: 'rgba(253, 224, 71, 0.45)',
                    boxShadow: '0 0 0 1px rgba(234, 179, 8, 0.7)',
                  }}
                />
              ))}
          </div>
        )}
      </div>
    </div>
  );
};
