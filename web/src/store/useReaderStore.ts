import { create } from 'zustand';
import type {
  FootnoteMode,
  ParsedDocument,
  ReaderThemeMode,
  ReaderViewMode,
  SmartFilterConfig,
  SpeechSegment,
  TableMathMode,
  TtsSettings,
} from '../types/document';
import { DEFAULT_SMART_FILTER, DEFAULT_TTS_SETTINGS } from '../types/document';
import { createSamplePaper } from '../core/samplePaper';
import { buildSpeechQueue } from '../core/speechQueue';
import { parseDocumentFile } from '../parsers';
import { webSpeechClient } from '../tts/webSpeechClient';
import { detectLanguage, processForSpeech } from '../core/smartFilter';

interface ReaderState {
  documents: ParsedDocument[];
  activeDocId: string;
  segments: SpeechSegment[];
  currentIndex: number;
  isPlaying: boolean;
  isLoadingFile: boolean;
  errorMessage: string | null;
  statusMessage: string | null;

  viewMode: ReaderViewMode;
  themeMode: ReaderThemeMode;
  sidebarTab: 'LIBRARY' | 'TOC' | 'NOTES';
  sidebarOpen: boolean;
  settingsOpen: boolean;
  activeFootnotePopup: { number: string; text: string } | null;

  filterConfig: SmartFilterConfig;
  ttsSettings: TtsSettings;

  // Actions
  loadFile: (file: File) => Promise<void>;
  selectDocument: (docId: string) => void;
  setViewMode: (mode: ReaderViewMode) => void;
  setThemeMode: (mode: ReaderThemeMode) => void;
  setSidebarTab: (tab: 'LIBRARY' | 'TOC' | 'NOTES') => void;
  setSidebarOpen: (open: boolean) => void;
  setSettingsOpen: (open: boolean) => void;
  setActiveFootnotePopup: (popup: { number: string; text: string } | null) => void;
  playFootnoteOnce: (fnNum: string) => void;

  togglePlay: () => void;
  pause: () => void;
  playAt: (index: number) => void;
  nextSentence: () => void;
  prevSentence: () => void;
  nextParagraph: () => void;
  prevParagraph: () => void;
  jumpToParagraph: (paraIndex: number) => void;

  setSpeechRate: (rate: number) => void;
  setFootnoteMode: (mode: FootnoteMode) => void;
  toggleFilterOption: (key: 'stripHanjaInParentheses' | 'skipInlineCitations' | 'normalizeAcademicAbbr' | 'stopAtReferences') => void;
  setTableMathMode: (mode: TableMathMode) => void;
  updateTtsSettings: (patch: Partial<TtsSettings>) => void;
  clearError: () => void;
}

const initialSample = createSamplePaper();
const initialQueue = buildSpeechQueue(
  initialSample,
  DEFAULT_TTS_SETTINGS.footnoteMode,
  DEFAULT_SMART_FILTER,
  DEFAULT_TTS_SETTINGS.announceFootnoteCue,
);

function getActiveDoc(docs: ParsedDocument[], id: string): ParsedDocument {
  return docs.find((d) => d.id === id) ?? docs[0];
}

function updateMediaSession(doc: ParsedDocument, seg: SpeechSegment | undefined, isPlaying: boolean) {
  if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return;
  try {
    navigator.mediaSession.metadata = new MediaMetadata({
      title: doc.title,
      artist: seg?.isFootnote ? `각주 ${seg.footnoteNumber}` : '글숨 Web',
      album: seg ? `${seg.paragraphIndex + 1}문단` : '',
    });
    navigator.mediaSession.playbackState = isPlaying ? 'playing' : 'paused';
  } catch {
    // ignore unsupported environments
  }
}

export const useReaderStore = create<ReaderState>((set, get) => {
  const speakCurrent = () => {
    const state = get();
    const seg = state.segments[state.currentIndex];
    if (!seg) {
      set({ isPlaying: false });
      return;
    }
    const doc = getActiveDoc(state.documents, state.activeDocId);
    if (state.filterConfig.stopAtReferences && seg.isReferenceSection) {
      webSpeechClient.stop();
      set({ isPlaying: false, statusMessage: '참고문헌 구간에 도달하여 자동 정지했습니다.' });
      updateMediaSession(doc, seg, false);
      return;
    }

    updateMediaSession(doc, seg, true);
    webSpeechClient.speak(
      seg.spokenText,
      seg.language,
      seg.isFootnote,
      state.ttsSettings,
      () => {
        const latest = get();
        if (!latest.isPlaying) return;
        if (latest.currentIndex + 1 < latest.segments.length) {
          set({ currentIndex: latest.currentIndex + 1 });
          speakCurrent();
        } else {
          set({ isPlaying: false, statusMessage: '문서 끝까지 낭독을 마쳤습니다.' });
        }
      },
      (err) => {
        set({ isPlaying: false, errorMessage: err });
      },
    );
  };

  const rebuildQueue = (
    doc: ParsedDocument,
    footnoteMode: FootnoteMode,
    filterConfig: SmartFilterConfig,
    announceFootnoteCue: boolean,
    preserveParaIndex?: number,
  ) => {
    const nextQueue = buildSpeechQueue(doc, footnoteMode, filterConfig, announceFootnoteCue);
    let nextIdx = 0;
    if (preserveParaIndex !== undefined) {
      const found = nextQueue.findIndex((s) => s.paragraphIndex >= preserveParaIndex);
      if (found >= 0) nextIdx = found;
    }
    return { nextQueue, nextIdx };
  };

  return {
    documents: [initialSample],
    activeDocId: initialSample.id,
    segments: initialQueue,
    currentIndex: 0,
    isPlaying: false,
    isLoadingFile: false,
    errorMessage: null,
    statusMessage: null,

    viewMode: 'REFLOW',
    themeMode: 'SEPIA',
    sidebarTab: 'TOC',
    sidebarOpen: true,
    settingsOpen: false,
    activeFootnotePopup: null,

    filterConfig: { ...DEFAULT_SMART_FILTER },
    ttsSettings: { ...DEFAULT_TTS_SETTINGS },

    loadFile: async (file: File) => {
      webSpeechClient.stop();
      set({ isLoadingFile: true, errorMessage: null, isPlaying: false, statusMessage: '문서를 분석하고 있습니다...' });
      try {
        const doc = await parseDocumentFile(file);
        const state = get();
        const { nextQueue } = rebuildQueue(
          doc,
          state.ttsSettings.footnoteMode,
          state.filterConfig,
          state.ttsSettings.announceFootnoteCue,
        );
        set({
          documents: [doc, ...state.documents],
          activeDocId: doc.id,
          segments: nextQueue,
          currentIndex: 0,
          isLoadingFile: false,
          viewMode: doc.format === 'PDF' ? 'SPLIT' : 'REFLOW',
          statusMessage: `${doc.title} (${doc.paragraphs.length}개 문단, 각주 ${Object.keys(doc.footnotes).length}개)`,
        });
      } catch (e) {
        set({
          isLoadingFile: false,
          errorMessage: e instanceof Error ? e.message : '문서 파싱 중 오류가 발생했습니다.',
          statusMessage: null,
        });
      }
    },

    selectDocument: (docId) => {
      webSpeechClient.stop();
      const state = get();
      const doc = getActiveDoc(state.documents, docId);
      const { nextQueue } = rebuildQueue(
        doc,
        state.ttsSettings.footnoteMode,
        state.filterConfig,
        state.ttsSettings.announceFootnoteCue,
      );
      set({
        activeDocId: doc.id,
        segments: nextQueue,
        currentIndex: 0,
        isPlaying: false,
        viewMode: doc.format === 'PDF' ? state.viewMode : 'REFLOW',
        statusMessage: null,
      });
    },

    setViewMode: (viewMode) => set({ viewMode }),
    setThemeMode: (themeMode) => set({ themeMode }),
    setSidebarTab: (sidebarTab) => set({ sidebarTab }),
    setSidebarOpen: (sidebarOpen) => set({ sidebarOpen }),
    setSettingsOpen: (settingsOpen) => set({ settingsOpen }),
    setActiveFootnotePopup: (activeFootnotePopup) => set({ activeFootnotePopup }),

    playFootnoteOnce: (fnNum) => {
      const state = get();
      const doc = getActiveDoc(state.documents, state.activeDocId);
      const fn = doc.footnotes[fnNum];
      if (!fn) return;
      const lang = detectLanguage(fn.text);
      const spoken = processForSpeech(fn.text, state.filterConfig, lang);
      set({ isPlaying: false, activeFootnotePopup: { number: fnNum, text: fn.text } });
      webSpeechClient.speak(
        spoken,
        lang,
        true,
        state.ttsSettings,
        () => {},
        (err) => set({ errorMessage: err }),
      );
    },

    togglePlay: () => {
      const state = get();
      if (state.isPlaying) {
        webSpeechClient.stop();
        set({ isPlaying: false });
        updateMediaSession(getActiveDoc(state.documents, state.activeDocId), state.segments[state.currentIndex], false);
      } else {
        set({ isPlaying: true, errorMessage: null, statusMessage: null });
        speakCurrent();
      }
    },

    pause: () => {
      webSpeechClient.stop();
      set({ isPlaying: false });
    },

    playAt: (index) => {
      const state = get();
      if (index < 0 || index >= state.segments.length) return;
      set({ currentIndex: index, isPlaying: true, errorMessage: null, statusMessage: null });
      speakCurrent();
    },

    nextSentence: () => {
      const state = get();
      if (state.currentIndex + 1 >= state.segments.length) return;
      const next = state.currentIndex + 1;
      set({ currentIndex: next });
      if (state.isPlaying) speakCurrent();
    },

    prevSentence: () => {
      const state = get();
      if (state.currentIndex - 1 < 0) return;
      const prev = state.currentIndex - 1;
      set({ currentIndex: prev });
      if (state.isPlaying) speakCurrent();
    },

    nextParagraph: () => {
      const state = get();
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      const next = state.segments.findIndex((s) => s.paragraphIndex > curPara);
      if (next < 0) return;
      set({ currentIndex: next });
      if (state.isPlaying) speakCurrent();
    },

    prevParagraph: () => {
      const state = get();
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      let prev = -1;
      for (let i = state.currentIndex - 1; i >= 0; i--) {
        if (state.segments[i].paragraphIndex < curPara) {
          const targetPara = state.segments[i].paragraphIndex;
          prev = state.segments.findIndex((s) => s.paragraphIndex === targetPara);
          break;
        }
      }
      if (prev < 0) prev = 0;
      set({ currentIndex: prev });
      if (state.isPlaying) speakCurrent();
    },

    jumpToParagraph: (paraIndex) => {
      const state = get();
      const target = state.segments.findIndex((s) => s.paragraphIndex >= paraIndex);
      if (target < 0) return;
      set({ currentIndex: target });
      if (state.isPlaying) speakCurrent();
    },

    setSpeechRate: (rate) => {
      const state = get();
      const clamped = Math.max(0.6, Math.min(2.2, Math.round(rate * 10) / 10));
      set({ ttsSettings: { ...state.ttsSettings, speechRate: clamped } });
      if (state.isPlaying) speakCurrent();
    },

    setFootnoteMode: (mode) => {
      const state = get();
      const doc = getActiveDoc(state.documents, state.activeDocId);
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      const nextSettings = { ...state.ttsSettings, footnoteMode: mode };
      const { nextQueue, nextIdx } = rebuildQueue(
        doc,
        mode,
        state.filterConfig,
        nextSettings.announceFootnoteCue,
        curPara,
      );
      set({ ttsSettings: nextSettings, segments: nextQueue, currentIndex: nextIdx });
      if (state.isPlaying) speakCurrent();
    },

    toggleFilterOption: (key) => {
      const state = get();
      const nextFilter = { ...state.filterConfig, [key]: !state.filterConfig[key] };
      const doc = getActiveDoc(state.documents, state.activeDocId);
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      const { nextQueue, nextIdx } = rebuildQueue(
        doc,
        state.ttsSettings.footnoteMode,
        nextFilter,
        state.ttsSettings.announceFootnoteCue,
        curPara,
      );
      set({ filterConfig: nextFilter, segments: nextQueue, currentIndex: nextIdx });
    },

    setTableMathMode: (tableMathMode) => {
      const state = get();
      const nextFilter = { ...state.filterConfig, tableMathMode };
      const doc = getActiveDoc(state.documents, state.activeDocId);
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      const { nextQueue, nextIdx } = rebuildQueue(
        doc,
        state.ttsSettings.footnoteMode,
        nextFilter,
        state.ttsSettings.announceFootnoteCue,
        curPara,
      );
      set({ filterConfig: nextFilter, segments: nextQueue, currentIndex: nextIdx });
    },

    updateTtsSettings: (patch) => {
      const state = get();
      const nextSettings = { ...state.ttsSettings, ...patch };
      set({ ttsSettings: nextSettings });
    },

    clearError: () => set({ errorMessage: null }),
  };
});
