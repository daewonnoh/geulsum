import React, { useEffect, useMemo, useRef } from 'react';
import {
  BookOpen,
  ChevronLeft,
  ChevronRight,
  Columns2,
  Download,
  FilePlus2,
  FileText,
  Filter,
  Home,
  Loader2,
  Moon,
  Pause,
  Play,
  Settings,
  SkipBack,
  SkipForward,
  Sun,
  Timer,
  Trash2,
  Volume2,
  X,
} from 'lucide-react';
import { useReaderStore } from './store/useReaderStore';
import { webSpeechClient } from './tts/webSpeechClient';
import {
  FOOTNOTE_MODE_LABELS,
  HIGHLIGHT_HEX,
  HIGHLIGHT_LABELS,
  type FootnoteMode,
  type HighlightColor,
  type ReaderThemeMode,
  type ReaderViewMode,
  type SleepTimerMode,
} from './types/document';
import { PdfOriginalPane } from './components/PdfOriginalPane';
import { SettingsModal } from './components/SettingsModal';

const NEXT_THEME: Record<ReaderThemeMode, ReaderThemeMode> = {
  SEPIA: 'LIGHT',
  LIGHT: 'DARK',
  DARK: 'SEPIA',
};

const NEXT_FOOTNOTE_MODE: Record<FootnoteMode, FootnoteMode> = {
  INLINE_READ: 'TAP_ONLY',
  TAP_ONLY: 'SKIP',
  SKIP: 'INLINE_READ',
};

export default function App() {
  const {
    documents,
    activeDocId,
    segments,
    annotations,
    currentIndex,
    isPlaying,
    isSynthesizing,
    isLoadingFile,
    errorMessage,
    statusMessage,
    viewMode,
    themeMode,
    fontSizePx,
    sidebarTab,
    sidebarOpen,
    activeFootnotePopup,
    filterConfig,
    ttsSettings,
    sleepTimerMode,
    hydrateFromDb,
    loadFile,
    selectDocument,
    deleteDocument,
    addAnnotation,
    deleteAnnotation,
    exportAnnotationsMarkdown,
    setViewMode,
    setThemeMode,
    setFontSizePx,
    setSidebarTab,
    setSidebarOpen,
    setSettingsOpen,
    setActiveFootnotePopup,
    playFootnoteOnce,
    togglePlay,
    playAt,
    nextSentence,
    prevSentence,
    nextParagraph,
    prevParagraph,
    jumpToParagraph,
    setSpeechRate,
    setFootnoteMode,
    setSleepTimerMode,
    toggleFilterOption,
    updateTtsSettings,
    clearError,
  } = useReaderStore();

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const activeSegRef = useRef<HTMLSpanElement | null>(null);
  const reflowScrollRef = useRef<HTMLElement | null>(null);
  const [isDragging, setIsDragging] = React.useState(false);
  const [noteInput, setNoteInput] = React.useState('');

  const activeDoc = useMemo(
    () => documents.find((d) => d.id === activeDocId) ?? documents[0],
    [documents, activeDocId],
  );
  const currentSegment = segments[currentIndex];

  useEffect(() => {
    document.documentElement.setAttribute('data-theme', themeMode);
  }, [themeMode]);

  useEffect(() => {
    webSpeechClient.warmup();
    void hydrateFromDb();
  }, [hydrateFromDb]);

  useEffect(() => {
    const el = activeSegRef.current;
    const container = reflowScrollRef.current;
    if (!el || !container) return;
    const elRect = el.getBoundingClientRect();
    const boxRect = container.getBoundingClientRect();
    const topBound = boxRect.top + boxRect.height * 0.08;
    const bottomBound = boxRect.top + boxRect.height * 0.85;
    if (elRect.bottom > bottomBound || elRect.top < topBound) {
      const targetTop = container.scrollTop + (elRect.top - boxRect.top) - boxRect.height * 0.14;
      container.scrollTo({ top: Math.max(0, targetTop), behavior: 'smooth' });
    }
  }, [currentIndex]);

  // Keyboard shortcuts: Space (play/pause), ArrowLeft/Right (sentence), ArrowUp/Down (paragraph)
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      if (target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName)) return;
      if (e.code === 'Space') {
        e.preventDefault();
        togglePlay();
      } else if (e.code === 'ArrowRight') {
        e.preventDefault();
        nextSentence();
      } else if (e.code === 'ArrowLeft') {
        e.preventDefault();
        prevSentence();
      } else if (e.code === 'ArrowDown') {
        e.preventDefault();
        nextParagraph();
      } else if (e.code === 'ArrowUp') {
        e.preventDefault();
        prevParagraph();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [togglePlay, nextSentence, prevSentence, nextParagraph, prevParagraph]);

  const segmentsByParagraph = useMemo(() => {
    const map = new Map<number, { index: number; seg: (typeof segments)[number] }[]>();
    segments.forEach((seg, index) => {
      const list = map.get(seg.paragraphIndex) ?? [];
      list.push({ index, seg });
      map.set(seg.paragraphIndex, list);
    });
    return map;
  }, [segments]);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (file) {
      void loadFile(file);
    }
    e.target.value = '';
  };

  const anyFilterOn =
    filterConfig.stripHanjaInParentheses ||
    filterConfig.skipInlineCitations ||
    filterConfig.normalizeAcademicAbbr;

  return (
    <div
      className="relative flex h-dvh flex-col overflow-hidden"
      style={{ background: 'var(--bg)', color: 'var(--ink)' }}
      onDragOver={(e) => {
        e.preventDefault();
        if (!isDragging) setIsDragging(true);
      }}
      onDragLeave={(e) => {
        if (e.currentTarget === e.target) setIsDragging(false);
      }}
      onDrop={(e) => {
        e.preventDefault();
        setIsDragging(false);
        const file = e.dataTransfer.files?.[0];
        if (file) void loadFile(file);
      }}
    >
      {isDragging && (
        <div className="pointer-events-none fixed inset-0 z-50 flex items-center justify-center bg-indigo-950/55 backdrop-blur-xs">
          <div className="rounded-3xl border-2 border-dashed border-white bg-indigo-900/80 px-10 py-8 text-center text-white shadow-2xl">
            <FilePlus2 className="mx-auto mb-3 h-10 w-10" />
            <div className="text-lg font-extrabold">여기에 파일을 놓아 바로 열기</div>
            <div className="mt-1 text-xs opacity-80">PDF · DOCX · HWPX · EPUB · MD · TXT 지원</div>
          </div>
        </div>
      )}
      {/* Hidden file input */}
      <input
        ref={fileInputRef}
        type="file"
        accept=".pdf,.docx,.hwpx,.epub,.md,.markdown,.txt"
        onChange={handleFileChange}
        className="hidden"
      />

      {/* Top Toolbar */}
      <header
        className="flex h-14 shrink-0 items-center justify-between gap-3 border-b px-4"
        style={{ background: 'var(--surface)', borderColor: 'var(--border)' }}
      >
        <div className="flex min-w-0 items-center gap-2.5">
          <button
            type="button"
            onClick={() => setSidebarOpen(!sidebarOpen)}
            className="rounded-lg p-1.5 hover:opacity-75"
            style={{ color: 'var(--muted)' }}
            aria-label="사이드바 토글"
          >
            <Columns2 className="h-5 w-5" />
          </button>
          <a
            href="../"
            className="flex shrink-0 items-center gap-2 transition hover:opacity-80"
            title="글숨 공식 홈페이지로 돌아가기"
          >
            <img src="./icon.png" alt="글숨" className="h-7 w-7 rounded-lg border" style={{ borderColor: 'var(--border)' }} />
            <span className="shrink-0 text-sm font-extrabold tracking-tight" style={{ color: 'var(--ink)' }}>글숨 Web</span>
            <span
              className="hidden rounded-full border px-1.5 py-0.5 text-[10px] font-bold sm:inline-block"
              style={{ borderColor: 'var(--border)', background: 'var(--surface-2)', color: 'var(--muted)' }}
            >
              v{__APP_VERSION__}
            </span>
          </a>
          <span className="hidden truncate border-l pl-2.5 text-sm font-medium md:inline" style={{ borderColor: 'var(--border)', color: 'var(--muted)' }}>
            {activeDoc.title}
          </span>
        </div>

        {/* Center view mode switcher */}
        <div
          className="hidden items-center gap-1 rounded-xl border p-1 sm:flex"
          style={{ borderColor: 'var(--border)', background: 'var(--surface-2)' }}
        >
          {(
            [
              { id: 'REFLOW', label: '텍스트' },
              { id: 'ORIGINAL', label: '원본' },
              { id: 'SPLIT', label: '나란히 보기' },
            ] as { id: ReaderViewMode; label: string }[]
          ).map((tab) => {
            const active = viewMode === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                onClick={() => setViewMode(tab.id)}
                className="rounded-lg px-3 py-1 text-xs font-bold transition"
                style={{
                  background: active ? 'var(--accent)' : 'transparent',
                  color: active ? '#fff' : 'var(--muted)',
                }}
              >
                {tab.label}
              </button>
            );
          })}
        </div>

        {/* Right controls */}
        <div className="flex shrink-0 items-center gap-1.5">
          <button
            type="button"
            onClick={() => setFootnoteMode(NEXT_FOOTNOTE_MODE[ttsSettings.footnoteMode])}
            className="hidden rounded-full border px-3 py-1 text-xs font-bold transition lg:inline-flex"
            style={{
              borderColor: 'var(--border)',
              background: 'var(--footnote-bg)',
              color: 'var(--footnote-ink)',
            }}
            title="클릭하여 각주 모드 전환"
          >
            {FOOTNOTE_MODE_LABELS[ttsSettings.footnoteMode].short}
          </button>

          <button
            type="button"
            onClick={() => toggleFilterOption('stripHanjaInParentheses')}
            className="hidden items-center gap-1 rounded-full border px-3 py-1 text-xs font-bold transition lg:inline-flex"
            style={{
              borderColor: anyFilterOn ? 'var(--accent)' : 'var(--border)',
              background: anyFilterOn ? 'var(--footnote-bg)' : 'var(--surface-2)',
              color: anyFilterOn ? 'var(--accent)' : 'var(--muted)',
            }}
            title="한자·영문 병기 스마트 필터 전환"
          >
            <Filter className="h-3.5 w-3.5" />
            필터 {anyFilterOn ? 'ON' : 'OFF'}
          </button>

          <button
            type="button"
            onClick={() => setThemeMode(NEXT_THEME[themeMode])}
            className="rounded-lg p-2 hover:opacity-75"
            style={{ color: 'var(--muted)' }}
            title={`테마 전환 (현재: ${themeMode})`}
            aria-label="테마 전환"
          >
            {themeMode === 'DARK' ? <Moon className="h-4 w-4" /> : <Sun className="h-4 w-4" />}
          </button>

          <button
            type="button"
            onClick={() => setSettingsOpen(true)}
            className="rounded-lg p-2 hover:opacity-75"
            style={{ color: 'var(--muted)' }}
            aria-label="설정 열기"
          >
            <Settings className="h-4 w-4" />
          </button>

          <a
            href="../"
            className="inline-flex items-center gap-1 rounded-full border px-3 py-1 text-xs font-bold transition hover:opacity-80"
            style={{ borderColor: 'var(--border)', background: 'var(--surface-2)', color: 'var(--ink)' }}
            title="글숨 공식 홈페이지로 돌아가기"
          >
            <Home className="h-3.5 w-3.5" style={{ color: 'var(--accent)' }} />
            <span>글숨 홈</span>
          </a>
        </div>
      </header>

      {/* Mobile quick-action bar (hidden on lg desktop) */}
      <div
        className="flex shrink-0 items-center gap-1.5 overflow-x-auto border-b px-3 py-2 lg:hidden"
        style={{ background: 'var(--surface)', borderColor: 'var(--border)' }}
      >
        <button
          type="button"
          onClick={() => setSidebarOpen(true)}
          className="shrink-0 rounded-full border px-2.5 py-1 text-[11px] font-bold"
          style={{ borderColor: 'var(--border)', background: 'var(--surface-2)', color: 'var(--ink)' }}
        >
          목차·서재
        </button>
        <button
          type="button"
          onClick={() => setViewMode(viewMode === 'ORIGINAL' ? 'REFLOW' : 'ORIGINAL')}
          className="shrink-0 rounded-full border px-2.5 py-1 text-[11px] font-bold"
          style={{
            borderColor: viewMode === 'ORIGINAL' ? 'var(--accent)' : 'var(--border)',
            background: viewMode === 'ORIGINAL' ? 'var(--accent)' : 'var(--surface-2)',
            color: viewMode === 'ORIGINAL' ? '#fff' : 'var(--ink)',
          }}
        >
          {viewMode === 'ORIGINAL' ? '텍스트 보기' : '원본 보기'}
        </button>
        <button
          type="button"
          onClick={() => setFootnoteMode(NEXT_FOOTNOTE_MODE[ttsSettings.footnoteMode])}
          className="shrink-0 rounded-full border px-2.5 py-1 text-[11px] font-bold"
          style={{ borderColor: 'var(--border)', background: 'var(--footnote-bg)', color: 'var(--footnote-ink)' }}
        >
          {FOOTNOTE_MODE_LABELS[ttsSettings.footnoteMode].short}
        </button>
        <button
          type="button"
          onClick={() => toggleFilterOption('stripHanjaInParentheses')}
          className="shrink-0 rounded-full border px-2.5 py-1 text-[11px] font-bold"
          style={{
            borderColor: anyFilterOn ? 'var(--accent)' : 'var(--border)',
            background: anyFilterOn ? 'var(--footnote-bg)' : 'var(--surface-2)',
            color: anyFilterOn ? 'var(--accent)' : 'var(--muted)',
          }}
        >
          필터 {anyFilterOn ? 'ON' : 'OFF'}
        </button>
        <button
          type="button"
          onClick={() => setSettingsOpen(true)}
          className="shrink-0 rounded-full border px-2.5 py-1 text-[11px] font-bold"
          style={{ borderColor: 'var(--border)', background: 'var(--surface-2)', color: 'var(--ink)' }}
        >
          {ttsSettings.engineId === 'supertonic'
            ? `Supertonic 3`
            : ttsSettings.engineId === 'supertonic-2'
              ? `Supertonic 2`
              : '성우 설정'}
        </button>
      </div>

      {/* Main workspace */}
      <div className="relative flex min-h-0 flex-1 overflow-hidden">
        {/* Mobile backdrop for overlay drawer */}
        {sidebarOpen && (
          <div
            className="fixed inset-0 z-30 bg-black/40 lg:hidden"
            onClick={() => setSidebarOpen(false)}
            aria-hidden="true"
          />
        )}
        {/* Left Sidebar (overlay drawer on mobile, inline on lg desktop) */}
        {sidebarOpen && (
          <aside
            className="fixed inset-y-0 left-0 z-40 flex w-72 max-w-[85vw] shrink-0 flex-col border-r shadow-2xl lg:static lg:z-auto lg:w-64 lg:shadow-none"
            style={{ background: 'var(--surface)', borderColor: 'var(--border)' }}
          >
            <div className="flex items-center border-b text-xs font-bold" style={{ borderColor: 'var(--border)' }}>
              <div className="grid flex-1 grid-cols-3">
                {(['TOC', 'LIBRARY', 'NOTES'] as const).map((t) => {
                  const active = sidebarTab === t;
                  return (
                    <button
                      key={t}
                      type="button"
                      onClick={() => setSidebarTab(t)}
                      className="border-b-2 py-2.5 transition"
                      style={{
                        borderColor: active ? 'var(--accent)' : 'transparent',
                        color: active ? 'var(--accent)' : 'var(--muted)',
                      }}
                    >
                      {t === 'TOC' ? '목차' : t === 'LIBRARY' ? '서재' : `메모${annotations.length > 0 ? ` (${annotations.length})` : ''}`}
                    </button>
                  );
                })}
              </div>
              <button
                type="button"
                onClick={() => setSidebarOpen(false)}
                className="shrink-0 p-2.5 hover:opacity-75"
                style={{ color: 'var(--muted)' }}
                aria-label="사이드바 닫기"
                title="목차 닫기"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="geulsum-scroll flex-1 overflow-y-auto p-3">
              {sidebarTab === 'TOC' ? (
                activeDoc.toc.length > 0 ? (
                  <ul className="space-y-1">
                    {(() => {
                      const curPara = currentSegment?.paragraphIndex ?? -1;
                      let activeTocIdx = -1;
                      for (let i = 0; i < activeDoc.toc.length; i++) {
                        if (activeDoc.toc[i].paragraphIndex <= curPara) activeTocIdx = i;
                        else break;
                      }
                      return activeDoc.toc.map((entry, idx) => {
                        const active = idx === activeTocIdx;
                        return (
                          <li key={idx}>
                            <button
                              type="button"
                              onClick={() => {
                                jumpToParagraph(entry.paragraphIndex);
                                if (window.innerWidth < 1024) setSidebarOpen(false);
                              }}
                              className="flex w-full items-center justify-between gap-2 rounded-lg border-l-2 px-2.5 py-2 text-left text-xs transition hover:opacity-85"
                              style={{
                                paddingLeft: `${10 + Math.max(0, entry.level - 1) * 12}px`,
                                borderLeftColor: active ? 'var(--accent)' : 'transparent',
                                background: active ? 'var(--footnote-bg)' : 'transparent',
                                color: active ? 'var(--accent)' : 'var(--ink)',
                                fontWeight: active ? 700 : 500,
                              }}
                            >
                              <span className="min-w-0 flex-1 truncate">{entry.title}</span>
                              {active && (
                                <span
                                  className="shrink-0 rounded px-1.5 py-0.5 text-[10px] font-bold"
                                  style={{ background: 'var(--accent)', color: '#fff' }}
                                >
                                  낭독 중
                                </span>
                              )}
                            </button>
                          </li>
                        );
                      });
                    })()}
                  </ul>
                ) : (
                  <p className="p-3 text-xs" style={{ color: 'var(--muted)' }}>
                    감지된 목차 항목이 없습니다.
                  </p>
                )
              ) : sidebarTab === 'LIBRARY' ? (
                <ul className="space-y-2">
                  {documents.map((doc) => {
                    const active = doc.id === activeDoc.id;
                    return (
                      <li key={doc.id} className="group relative">
                        <button
                          type="button"
                          onClick={() => selectDocument(doc.id)}
                          className="w-full rounded-xl border p-2.5 pr-8 text-left transition"
                          style={{
                            borderColor: active ? 'var(--accent)' : 'var(--border)',
                            background: active ? 'var(--footnote-bg)' : 'var(--bg)',
                          }}
                        >
                          <div className="flex items-center gap-1.5 text-[11px] font-bold" style={{ color: 'var(--accent)' }}>
                            <BookOpen className="h-3.5 w-3.5" />
                            <span>{doc.format}</span>
                          </div>
                          <div className="mt-1 line-clamp-2 text-xs font-semibold">{doc.title}</div>
                        </button>
                        {doc.format !== 'SAMPLE' && (
                          <button
                            type="button"
                            onClick={() => deleteDocument(doc.id)}
                            className="absolute right-2 top-2.5 rounded p-1 text-red-500 opacity-60 transition hover:opacity-100"
                            title="서재에서 삭제"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        )}
                      </li>
                    );
                  })}
                </ul>
              ) : (
                <div className="space-y-2.5">
                  <button
                    type="button"
                    onClick={exportAnnotationsMarkdown}
                    className="flex w-full items-center justify-center gap-1.5 rounded-xl border px-3 py-2 text-xs font-bold transition hover:opacity-85"
                    style={{ borderColor: 'var(--accent)', color: 'var(--accent)', background: 'var(--footnote-bg)' }}
                  >
                    <Download className="h-3.5 w-3.5" />
                    Markdown(.md) 내보내기
                  </button>
                  {annotations.length === 0 ? (
                    <p className="p-2 text-center text-xs leading-relaxed" style={{ color: 'var(--muted)' }}>
                      저장된 형광펜·메모가 없습니다.<br />
                      본문 상단의 색상 버튼으로 현재 문장을 기록해 보세요.
                    </p>
                  ) : (
                    <ul className="space-y-2">
                      {annotations.map((ann) => (
                        <li
                          key={ann.id}
                          className="rounded-xl border p-2.5 text-xs"
                          style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}
                        >
                          <div className="mb-1 flex items-center justify-between">
                            <span className="inline-flex items-center gap-1.5 font-bold">
                              <span
                                className="inline-block h-2.5 w-2.5 rounded-full"
                                style={{ background: HIGHLIGHT_HEX[ann.color] }}
                              />
                              {HIGHLIGHT_LABELS[ann.color]} · 문단 {ann.paragraphIndex + 1}
                            </span>
                            <button
                              type="button"
                              onClick={() => deleteAnnotation(ann.id)}
                              className="text-red-500 hover:opacity-80"
                              title="삭제"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                            </button>
                          </div>
                          <button
                            type="button"
                            onClick={() => playAt(ann.segmentIndex)}
                            className="line-clamp-3 text-left leading-relaxed hover:underline"
                            style={{ color: 'var(--ink)' }}
                          >
                            {ann.quoteText}
                          </button>
                          {ann.noteText && (
                            <p className="mt-1.5 rounded-lg px-2 py-1 text-[11px]" style={{ background: 'var(--surface)', color: 'var(--muted)' }}>
                              {ann.noteText}
                            </p>
                          )}
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              )}
            </div>

            <div className="border-t p-3" style={{ borderColor: 'var(--border)' }}>
              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                disabled={isLoadingFile}
                className="flex w-full items-center justify-center gap-1.5 rounded-xl border px-3 py-2.5 text-xs font-bold transition hover:opacity-90 disabled:opacity-50"
                style={{
                  borderColor: 'var(--border)',
                  background: 'var(--surface-2)',
                  color: 'var(--ink)',
                }}
              >
                <FilePlus2 className="h-4 w-4" />
                {isLoadingFile ? '문서 분석 중...' : '파일 열기 (PDF·DOCX·HWPX·EPUB·MD·TXT)'}
              </button>
            </div>
          </aside>
        )}

        {/* Center Reading Area */}
        <main className="flex min-w-0 flex-1 overflow-hidden">
          {(viewMode === 'REFLOW' || viewMode === 'SPLIT') && (
            <section
              ref={reflowScrollRef}
              className={`geulsum-scroll overflow-y-auto px-6 py-8 md:px-10 ${
                viewMode === 'SPLIT' ? 'w-1/2 border-r' : 'w-full'
              }`}
              style={{ borderColor: 'var(--border)' }}
            >
              <div className="mx-auto max-w-2xl">
                {errorMessage && (
                  <div className="mb-4 flex items-center justify-between rounded-xl border border-red-300 bg-red-50 px-4 py-2.5 text-xs font-medium text-red-700">
                    <span>{errorMessage}</span>
                    <button type="button" onClick={clearError}>
                      <X className="h-4 w-4" />
                    </button>
                  </div>
                )}
                {statusMessage && !errorMessage && (
                  <div
                    className="mb-4 rounded-xl border px-4 py-2 text-xs font-medium"
                    style={{ borderColor: 'var(--border)', background: 'var(--footnote-bg)', color: 'var(--footnote-ink)' }}
                  >
                    {statusMessage}
                  </div>
                )}

                <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-1.5">
                    {(['YELLOW', 'GREEN', 'BLUE', 'PINK'] as HighlightColor[]).map((c) => (
                      <button
                        key={c}
                        type="button"
                        onClick={() => {
                          addAnnotation(c, noteInput);
                          setNoteInput('');
                        }}
                        className="h-6 w-6 rounded-full border border-black/15 transition hover:scale-110"
                        style={{ background: HIGHLIGHT_HEX[c] }}
                        title={`현재 문장에 ${HIGHLIGHT_LABELS[c]} 형광펜 추가`}
                        aria-label={`${HIGHLIGHT_LABELS[c]} 형광펜`}
                      />
                    ))}
                    <input
                      type="text"
                      value={noteInput}
                      onChange={(e) => setNoteInput(e.target.value)}
                      placeholder="현재 문장 메모 (선택)"
                      className="ml-1 w-36 rounded-lg border px-2 py-1 text-[11px] sm:w-44"
                      style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                    />
                  </div>
                  <div className="flex items-center gap-1.5">
                    <button
                      type="button"
                      onClick={() => setFontSizePx(fontSizePx - 1)}
                      className="rounded-lg border px-2 py-1 text-xs font-bold hover:opacity-80"
                      style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                      title="글자 작게"
                    >
                      A-
                    </button>
                    <span className="min-w-[38px] text-center text-[11px] font-semibold" style={{ color: 'var(--muted)' }}>
                      {fontSizePx}px
                    </span>
                    <button
                      type="button"
                      onClick={() => setFontSizePx(fontSizePx + 1)}
                      className="rounded-lg border px-2 py-1 text-xs font-bold hover:opacity-80"
                      style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                      title="글자 크게"
                    >
                      A+
                    </button>
                  </div>
                </div>
                <article
                  className="space-y-5 rounded-2xl border p-7 shadow-sm sm:p-9"
                  style={{ background: 'var(--surface)', borderColor: 'var(--border)' }}
                >
                  {activeDoc.paragraphs.map((para) => {
                    const segEntries = segmentsByParagraph.get(para.index);
                    if (!segEntries || segEntries.length === 0) {
                      return (
                        <p key={para.index} className="text-sm leading-relaxed opacity-55">
                          {para.text}
                        </p>
                      );
                    }

                    if (para.isHeading) {
                      const entry = segEntries[0];
                      const active = entry.index === currentIndex;
                      return (
                        <h2
                          key={para.index}
                          onClick={() => playAt(entry.index)}
                          className={`cursor-pointer border-b pb-2 font-extrabold leading-snug transition ${
                            (para.headingLevel ?? 1) === 1 ? 'text-xl' : 'text-lg'
                          }`}
                          style={{
                            borderColor: 'var(--border)',
                            background: active ? 'var(--highlight-bg)' : 'transparent',
                            borderRadius: active ? '6px' : '0',
                            paddingLeft: active ? '6px' : '0',
                          }}
                        >
                          <span ref={active ? activeSegRef : null}>{para.text}</span>
                        </h2>
                      );
                    }

                    return (
                      <p key={para.index} className="leading-[1.85]" style={{ fontSize: `${fontSizePx}px` }}>
                        {segEntries.map(({ index, seg }) => {
                          const active = index === currentIndex;
                          if (seg.isFootnote) {
                            return (
                              <span
                                key={seg.id}
                                ref={active ? activeSegRef : null}
                                onClick={() => playAt(index)}
                                className="my-1.5 block cursor-pointer rounded-xl border px-3.5 py-2 text-xs leading-relaxed transition"
                                style={{
                                  borderColor: active ? 'var(--accent)' : 'var(--border)',
                                  background: active ? 'var(--highlight-bg)' : 'var(--footnote-bg)',
                                  color: active ? 'var(--ink)' : 'var(--footnote-ink)',
                                }}
                              >
                                {seg.displayText}
                              </span>
                            );
                          }

                          return (
                            <React.Fragment key={seg.id}>
                              <span
                                ref={active ? activeSegRef : null}
                                onClick={() => playAt(index)}
                                className="cursor-pointer rounded-sm px-0.5 transition"
                                style={{
                                  background: active ? 'var(--highlight-bg)' : 'transparent',
                                  boxShadow: active ? '0 0 0 2px var(--highlight-ring)' : 'none',
                                }}
                              >
                                {seg.displayText}
                              </span>{' '}
                              {seg.footnoteRefs.map((fnNum) => (
                                <button
                                  key={`${seg.id}_fn_${fnNum}`}
                                  type="button"
                                  onClick={(e) => {
                                    e.stopPropagation();
                                    playFootnoteOnce(fnNum);
                                  }}
                                  className="mr-1 inline-flex items-center rounded px-1.5 py-0.5 align-baseline text-[11px] font-bold transition hover:opacity-80"
                                  style={{ background: 'var(--footnote-bg)', color: 'var(--footnote-ink)' }}
                                >
                                  각주 {fnNum}
                                </button>
                              ))}
                            </React.Fragment>
                          );
                        })}
                      </p>
                    );
                  })}
                </article>
              </div>
            </section>
          )}

          {(viewMode === 'ORIGINAL' || viewMode === 'SPLIT') && (
            <section className={viewMode === 'SPLIT' ? 'w-1/2' : 'w-full'}>
              <PdfOriginalPane
                rawFileData={activeDoc.rawFileData}
                activePageIndex={currentSegment?.pageIndex ?? 0}
                highlightRects={currentSegment?.rects ?? []}
                totalPages={activeDoc.pageCount}
              />
            </section>
          )}
        </main>
      </div>

      {/* Footnote quick popup */}
      {activeFootnotePopup && (
        <div
          className="fixed bottom-24 right-6 z-40 max-w-sm rounded-2xl border p-4 shadow-xl"
          style={{ background: 'var(--surface)', borderColor: 'var(--border)' }}
        >
          <div className="mb-1.5 flex items-center justify-between">
            <span className="text-xs font-bold" style={{ color: 'var(--accent)' }}>
              각주 {activeFootnotePopup.number}
            </span>
            <button
              type="button"
              onClick={() => setActiveFootnotePopup(null)}
              className="rounded p-0.5 hover:opacity-70"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
          <p className="text-xs leading-relaxed" style={{ color: 'var(--ink)' }}>
            {activeFootnotePopup.text}
          </p>
        </div>
      )}

      {/* Bottom Fixed Player Bar */}
      <footer
        className="relative flex min-h-18 shrink-0 items-center justify-between gap-2 border-t px-3 py-2 sm:h-20 sm:gap-4 sm:px-5"
        style={{ background: 'var(--surface)', borderColor: 'var(--border)', paddingBottom: 'max(0.5rem, env(safe-area-inset-bottom))' }}
      >
        {segments.length > 0 && (
          <input
            type="range"
            min={0}
            max={Math.max(0, segments.length - 1)}
            value={currentIndex}
            onChange={(e) => playAt(Number(e.target.value))}
            className="absolute left-0 right-0 -top-2 h-3 w-full cursor-pointer accent-indigo-700"
            aria-label="문장 진행률 이동"
          />
        )}
        <div className="flex min-w-0 shrink-0 items-center gap-2 sm:flex-1 sm:gap-3">
          <button
            type="button"
            onClick={() => setSettingsOpen(true)}
            className="hidden items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-bold transition hover:opacity-80 md:inline-flex"
            style={{ borderColor: 'var(--border)', background: 'var(--surface-2)' }}
            title="클릭하여 성우 변경"
          >
            <FileText className="h-3.5 w-3.5" style={{ color: 'var(--accent)' }} />
            <span className="max-w-[160px] truncate">
              {ttsSettings.engineId === 'supertonic'
                ? `Supertonic 3 · ${ttsSettings.supertonicKoVoice}`
                : ttsSettings.engineId === 'supertonic-2'
                  ? `Supertonic 2 · ${ttsSettings.supertonicKoVoice}`
                  : ttsSettings.engineId === 'google-cloud'
                  ? 'Google Cloud TTS'
                  : ttsSettings.engineId === 'azure-speech'
                    ? 'Azure AI Speech'
                    : ttsSettings.engineId === 'custom-openai'
                      ? '커스텀 OpenAI TTS'
                      : webSpeechClient.getResolvedVoiceName(currentSegment?.language ?? 'ko-KR', ttsSettings) ?? 'Web Speech TTS'}
            </span>
          </button>
          <span className="whitespace-nowrap text-[11px] font-semibold tabular-nums sm:text-xs" style={{ color: 'var(--muted)' }}>
            {segments.length > 0 ? `${currentIndex + 1}/${segments.length}` : '0/0'}
            <span className="hidden sm:inline">{currentSegment?.language === 'en-US' ? ' · EN' : ' · KO'}</span>
          </span>
        </div>

        {/* Transport buttons */}
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={prevParagraph}
            className="rounded-lg p-2 hover:opacity-75"
            aria-label="이전 문단"
            title="이전 문단 (↑)"
          >
            <SkipBack className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={prevSentence}
            className="rounded-lg p-2 hover:opacity-75"
            aria-label="이전 문장"
            title="이전 문장 (←)"
          >
            <ChevronLeft className="h-5 w-5" />
          </button>
          <button
            type="button"
            onClick={togglePlay}
            className="flex h-11 w-11 items-center justify-center rounded-full text-white shadow-md transition hover:scale-105"
            style={{ background: 'var(--accent)' }}
            aria-label={isPlaying ? '일시정지' : '재생'}
            title="재생/일시정지 (Space)"
          >
            {isSynthesizing ? (
              <Loader2 className="h-5 w-5 animate-spin" />
            ) : isPlaying ? (
              <Pause className="h-5 w-5" />
            ) : (
              <Play className="ml-0.5 h-5 w-5" />
            )}
          </button>
          <button
            type="button"
            onClick={nextSentence}
            className="rounded-lg p-2 hover:opacity-75"
            aria-label="다음 문장"
            title="다음 문장 (→)"
          >
            <ChevronRight className="h-5 w-5" />
          </button>
          <button
            type="button"
            onClick={nextParagraph}
            className="rounded-lg p-2 hover:opacity-75"
            aria-label="다음 문단"
            title="다음 문단 (↓)"
          >
            <SkipForward className="h-4 w-4" />
          </button>
        </div>

        {/* Speed & Volume */}
        <div className="flex flex-1 items-center justify-end gap-3">
          <button
            type="button"
            onClick={() => {
              const order: SleepTimerMode[] = ['OFF', 'MIN_15', 'MIN_30', 'END_OF_PARAGRAPH', 'END_OF_CHAPTER'];
              const next = order[(order.indexOf(sleepTimerMode) + 1) % order.length];
              setSleepTimerMode(next);
            }}
            className="hidden items-center gap-1 rounded-full border px-2.5 py-1 text-xs font-bold transition hover:opacity-85 md:inline-flex"
            style={{
              borderColor: sleepTimerMode !== 'OFF' ? 'var(--accent)' : 'var(--border)',
              background: sleepTimerMode !== 'OFF' ? 'var(--footnote-bg)' : 'var(--surface-2)',
              color: sleepTimerMode !== 'OFF' ? 'var(--accent)' : 'var(--muted)',
            }}
            title="수면 타이머 전환"
          >
            <Timer className="h-3.5 w-3.5" />
            <span>
              {sleepTimerMode === 'OFF'
                ? '타이머'
                : sleepTimerMode === 'MIN_15'
                  ? '15분'
                  : sleepTimerMode === 'MIN_30'
                    ? '30분'
                    : sleepTimerMode === 'END_OF_PARAGRAPH'
                      ? '문단 끝'
                      : '챕터 끝'}
            </span>
          </button>
          <button
            type="button"
            onClick={() => {
              const steps = [0.8, 1.0, 1.2, 1.5, 1.8];
              const next = steps.find((s) => s > ttsSettings.speechRate + 0.05) ?? steps[0];
              setSpeechRate(next);
            }}
            className="rounded-full border px-3 py-1 text-xs font-bold transition hover:opacity-85"
            style={{ borderColor: 'var(--border)', background: 'var(--surface-2)' }}
            title="클릭하여 배속 변경"
          >
            {ttsSettings.speechRate.toFixed(1)}x
          </button>
          <div className="hidden items-center gap-1.5 sm:flex">
            <Volume2 className="h-4 w-4" style={{ color: 'var(--muted)' }} />
            <input
              type="range"
              min={0}
              max={1}
              step={0.05}
              value={ttsSettings.volume}
              onChange={(e) => updateTtsSettings({ volume: parseFloat(e.target.value) })}
              className="w-20 accent-indigo-700"
              aria-label="볼륨"
            />
          </div>
        </div>
      </footer>

      <SettingsModal />
    </div>
  );
}
