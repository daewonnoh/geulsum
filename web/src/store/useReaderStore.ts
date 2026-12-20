import { create } from 'zustand';
import type {
  AnnotationItem,
  FootnoteMode,
  HighlightColor,
  ParsedDocument,
  ReaderThemeMode,
  ReaderViewMode,
  SleepTimerMode,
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
import { supertonicClient, supertonic2Client } from '../tts/supertonicClient';
import { cloudByokClient } from '../tts/cloudByokClient';
import { supertonicModelStore, supertonic2ModelStore, type SupertonicModelStatus } from '../tts/supertonicModelStore';
import { detectLanguage, processForSpeech } from '../core/smartFilter';
import { buildAnnotationsMarkdown, downloadMarkdownFile } from '../core/markdownExport';
import {
  deleteAnnotationFromDb,
  deleteDocumentFromDb,
  loadAllDocumentsFromDb,
  loadAnnotationsForDoc,
  loadReadingPosition,
  saveAnnotationToDb,
  saveDocumentToDb,
  saveReadingPosition,
} from '../storage/libraryDb';

const SETTINGS_STORAGE_KEY = 'geulsum_web_tts_settings_v1';

function loadSavedSettings(): TtsSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_STORAGE_KEY);
    if (!raw) return { ...DEFAULT_TTS_SETTINGS };
    return { ...DEFAULT_TTS_SETTINGS, ...JSON.parse(raw) };
  } catch {
    return { ...DEFAULT_TTS_SETTINGS };
  }
}

function saveSettings(settings: TtsSettings): void {
  try {
    localStorage.setItem(SETTINGS_STORAGE_KEY, JSON.stringify(settings));
  } catch {
    // ignore storage quota errors
  }
}

interface ReaderState {
  documents: ParsedDocument[];
  activeDocId: string;
  segments: SpeechSegment[];
  annotations: AnnotationItem[];
  currentIndex: number;
  isPlaying: boolean;
  isSynthesizing: boolean;
  isLoadingFile: boolean;
  errorMessage: string | null;
  statusMessage: string | null;

  viewMode: ReaderViewMode;
  themeMode: ReaderThemeMode;
  fontSizePx: number;
  sidebarTab: 'LIBRARY' | 'TOC' | 'NOTES';
  sidebarOpen: boolean;
  settingsOpen: boolean;
  activeFootnotePopup: { number: string; text: string } | null;

  filterConfig: SmartFilterConfig;
  ttsSettings: TtsSettings;
  sleepTimerMode: SleepTimerMode;
  supertonicStatus: SupertonicModelStatus;

  // Actions
  hydrateFromDb: () => Promise<void>;
  loadFile: (file: File) => Promise<void>;
  selectDocument: (docId: string) => void;
  deleteDocument: (docId: string) => void;
  addAnnotation: (color: HighlightColor, noteText?: string) => void;
  deleteAnnotation: (id: string) => void;
  exportAnnotationsMarkdown: () => void;
  setViewMode: (mode: ReaderViewMode) => void;
  setThemeMode: (mode: ReaderThemeMode) => void;
  setFontSizePx: (size: number) => void;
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
  setSleepTimerMode: (mode: SleepTimerMode) => void;
  toggleFilterOption: (
    key: 'stripHanjaInParentheses' | 'skipInlineCitations' | 'normalizeAcademicAbbr' | 'stopAtReferences',
  ) => void;
  setTableMathMode: (mode: TableMathMode) => void;
  addPronunciationRule: (pattern: string, replacement: string, isRegex: boolean) => void;
  deletePronunciationRule: (id: number) => void;
  previewVoice: () => void;
  updateTtsSettings: (patch: Partial<TtsSettings>) => void;
  refreshSupertonicStatus: () => Promise<void>;
  downloadSupertonicModel: () => Promise<void>;
  importSupertonicFiles: (files: FileList) => Promise<void>;
  cancelSupertonicDownload: () => void;
  deleteSupertonicModel: () => Promise<void>;
  clearError: () => void;
}

const initialSample = createSamplePaper();
const initialSettings = loadSavedSettings();
const initialQueue = buildSpeechQueue(
  initialSample,
  initialSettings.footnoteMode,
  DEFAULT_SMART_FILTER,
  initialSettings.announceFootnoteCue,
);

let activeAudioEl: HTMLAudioElement | null = null;
let activeAudioUrl: string | null = null;
let playbackToken = 0;
let sleepTimerHandle: ReturnType<typeof setTimeout> | null = null;

function stopAllAudio() {
  playbackToken++;
  webSpeechClient.stop();
  if (activeAudioEl) {
    activeAudioEl.onended = null;
    activeAudioEl.onerror = null;
    activeAudioEl.pause();
    activeAudioEl.src = '';
    activeAudioEl = null;
  }
  if (activeAudioUrl) {
    URL.revokeObjectURL(activeAudioUrl);
    activeAudioUrl = null;
  }
}

function getActiveDoc(docs: ParsedDocument[], id: string): ParsedDocument {
  return docs.find((d) => d.id === id) ?? docs[0];
}

export const useReaderStore = create<ReaderState>((set, get) => {
  const updateMediaSession = (doc: ParsedDocument, seg: SpeechSegment | undefined, isPlaying: boolean) => {
    if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return;
    try {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: doc.title,
        artist: seg?.isFootnote ? `각주 ${seg.footnoteNumber}` : '글숨 Web',
        album: seg ? `${seg.paragraphIndex + 1}문단` : '',
      });
      navigator.mediaSession.playbackState = isPlaying ? 'playing' : 'paused';
      navigator.mediaSession.setActionHandler('play', () => {
        if (!get().isPlaying) get().togglePlay();
      });
      navigator.mediaSession.setActionHandler('pause', () => {
        if (get().isPlaying) get().pause();
      });
      navigator.mediaSession.setActionHandler('nexttrack', () => get().nextSentence());
      navigator.mediaSession.setActionHandler('previoustrack', () => get().prevSentence());
    } catch {
      // ignore unsupported browsers
    }
  };

  const synthesizeBlobForSegment = async (seg: SpeechSegment, settings: TtsSettings): Promise<Blob> => {
    if (settings.engineId === 'supertonic' || settings.engineId === 'supertonic-2') {
      const voiceId =
        settings.autoSwitchLanguage && seg.language === 'en-US'
          ? settings.supertonicEnVoice
          : settings.supertonicKoVoice;
      const client = settings.engineId === 'supertonic-2' ? supertonic2Client : supertonicClient;
      return client.synthesize(seg.spokenText, voiceId, seg.language, 1.0);
    }
    return cloudByokClient.synthesize(seg.spokenText, seg.language, seg.isFootnote, settings);
  };

  const prefetchNext = (startIdx: number, settings: TtsSettings) => {
    if (settings.engineId === 'web-speech') return;
    const state = get();
    const nextSeg = state.segments[startIdx + 1];
    if (!nextSeg) return;
    if (state.filterConfig.stopAtReferences && nextSeg.isReferenceSection) return;
    void synthesizeBlobForSegment(nextSeg, settings).catch(() => {});
  };

  const advanceAfterSegment = () => {
    const latest = get();
    if (!latest.isPlaying) return;
    const curSeg = latest.segments[latest.currentIndex];
    const nextSeg = latest.segments[latest.currentIndex + 1];

    // Check paragraph / chapter sleep timer
    if (latest.sleepTimerMode === 'END_OF_PARAGRAPH' && (!nextSeg || nextSeg.paragraphIndex !== curSeg?.paragraphIndex)) {
      stopAllAudio();
      set({ isPlaying: false, sleepTimerMode: 'OFF', statusMessage: '수면 타이머(현재 문단 끝)로 정지했습니다.' });
      return;
    }
    if (latest.sleepTimerMode === 'END_OF_CHAPTER' && nextSeg?.isHeading && nextSeg.headingLevel === 1) {
      stopAllAudio();
      set({ isPlaying: false, sleepTimerMode: 'OFF', statusMessage: '수면 타이머(현재 챕터 끝)로 정지했습니다.' });
      return;
    }

    if (latest.currentIndex + 1 < latest.segments.length) {
      set({ currentIndex: latest.currentIndex + 1 });
      void speakCurrent();
    } else {
      set({ isPlaying: false, isSynthesizing: false, statusMessage: '문서 끝까지 낭독을 마쳤습니다.' });
    }
  };

  const speakCurrent = async () => {
    const state = get();
    const seg = state.segments[state.currentIndex];
    if (!seg) {
      set({ isPlaying: false, isSynthesizing: false });
      return;
    }
    const doc = getActiveDoc(state.documents, state.activeDocId);
    if (state.filterConfig.stopAtReferences && seg.isReferenceSection) {
      stopAllAudio();
      set({ isPlaying: false, isSynthesizing: false, statusMessage: '참고문헌 구간에 도달하여 자동 정지했습니다.' });
      updateMediaSession(doc, seg, false);
      return;
    }

    updateMediaSession(doc, seg, true);

    // 1. Web Speech API (default zero-install)
    if (state.ttsSettings.engineId === 'web-speech') {
      set({ isSynthesizing: false });
      webSpeechClient.speak(
        seg.spokenText,
        seg.language,
        seg.isFootnote,
        state.ttsSettings,
        () => advanceAfterSegment(),
        (err) => set({ isPlaying: false, errorMessage: err }),
      );
      return;
    }

    // 2. Blob-based engines (Supertonic 2 ONNX Web / BYOK Cloud / Custom OpenAI)
    stopAllAudio();
    const myToken = playbackToken;
    set({ isSynthesizing: true, errorMessage: null });

    try {
      const blob = await synthesizeBlobForSegment(seg, state.ttsSettings);
      if (myToken !== playbackToken || !get().isPlaying) {
        set({ isSynthesizing: false });
        return;
      }

      const url = URL.createObjectURL(blob);
      activeAudioUrl = url;
      const audio = new Audio(url);
      audio.volume = Math.max(0, Math.min(1, get().ttsSettings.volume));
      audio.playbackRate = Math.max(0.5, Math.min(2.5, get().ttsSettings.speechRate));
      audio.preservesPitch = true;
      activeAudioEl = audio;

      audio.onended = () => {
        if (myToken !== playbackToken) return;
        advanceAfterSegment();
      };
      audio.onerror = () => {
        if (myToken !== playbackToken) return;
        set({ isPlaying: false, isSynthesizing: false, errorMessage: '오디오 재생 중 오류가 발생했습니다.' });
      };

      set({ isSynthesizing: false });
      await audio.play();
      prefetchNext(get().currentIndex, get().ttsSettings);
    } catch (e) {
      if (myToken !== playbackToken) return;
      set({
        isPlaying: false,
        isSynthesizing: false,
        errorMessage: e instanceof Error ? e.message : '음성 합성 중 오류가 발생했습니다.',
      });
    }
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
    annotations: [],
    currentIndex: 0,
    isPlaying: false,
    isSynthesizing: false,
    isLoadingFile: false,
    errorMessage: null,
    statusMessage: null,

    viewMode: 'REFLOW',
    themeMode: 'SEPIA',
    fontSizePx: 16,
    sidebarTab: 'TOC',
    sidebarOpen: typeof window !== 'undefined' ? window.innerWidth >= 1024 : true,
    settingsOpen: false,
    activeFootnotePopup: null,

    filterConfig: { ...DEFAULT_SMART_FILTER },
    ttsSettings: initialSettings,
    sleepTimerMode: 'OFF',
    supertonicStatus: {
      isInstalled: false,
      isDownloading: false,
      progress: 0,
      statusText: '상태 확인 중...',
      installedSizeMb: 0,
      errorMessage: null,
    },

    hydrateFromDb: async () => {
      const savedDocs = await loadAllDocumentsFromDb();
      const allDocs = savedDocs.length > 0 ? [...savedDocs, initialSample] : [initialSample];
      const activeId = allDocs[0].id;
      const [pos, annots] = await Promise.all([
        loadReadingPosition(activeId),
        loadAnnotationsForDoc(activeId),
      ]);
      const state = get();
      const { nextQueue } = rebuildQueue(
        allDocs[0],
        state.ttsSettings.footnoteMode,
        state.filterConfig,
        state.ttsSettings.announceFootnoteCue,
      );
      set({
        documents: allDocs,
        activeDocId: activeId,
        segments: nextQueue,
        annotations: annots,
        currentIndex: Math.min(pos, Math.max(0, nextQueue.length - 1)),
      });
    },

    loadFile: async (file: File) => {
      stopAllAudio();
      set({ isLoadingFile: true, errorMessage: null, isPlaying: false, isSynthesizing: false, statusMessage: '문서를 분석하고 있습니다...' });
      try {
        const doc = await parseDocumentFile(file);
        void saveDocumentToDb(doc);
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
          annotations: [],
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
      stopAllAudio();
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
        annotations: [],
        currentIndex: 0,
        isPlaying: false,
        isSynthesizing: false,
        viewMode: doc.format === 'PDF' ? state.viewMode : 'REFLOW',
        statusMessage: null,
      });
      void Promise.all([loadReadingPosition(doc.id), loadAnnotationsForDoc(doc.id)]).then(([pos, annots]) => {
        if (get().activeDocId !== doc.id) return;
        set({
          currentIndex: Math.min(pos, Math.max(0, nextQueue.length - 1)),
          annotations: annots,
        });
      });
    },

    deleteDocument: (docId) => {
      if (docId === initialSample.id) return;
      void deleteDocumentFromDb(docId);
      const state = get();
      const remaining = state.documents.filter((d) => d.id !== docId);
      const nextActive = remaining.find((d) => d.id === state.activeDocId) ?? remaining[0] ?? initialSample;
      set({ documents: remaining.length > 0 ? remaining : [initialSample] });
      if (state.activeDocId === docId) {
        get().selectDocument(nextActive.id);
      }
    },

    addAnnotation: (color, noteText) => {
      const state = get();
      const seg = state.segments[state.currentIndex];
      if (!seg) return;
      const item: AnnotationItem = {
        id: `ann_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
        documentId: state.activeDocId,
        paragraphIndex: seg.paragraphIndex,
        segmentIndex: state.currentIndex,
        quoteText: seg.displayText,
        color,
        noteText: noteText?.trim() || undefined,
        createdAtEpochMs: Date.now(),
      };
      void saveAnnotationToDb(item);
      set({
        annotations: [...state.annotations, item],
        statusMessage: '형광펜·메모가 저장되었습니다.',
      });
    },

    deleteAnnotation: (id) => {
      void deleteAnnotationFromDb(id);
      set({ annotations: get().annotations.filter((a) => a.id !== id) });
    },

    exportAnnotationsMarkdown: () => {
      const state = get();
      const doc = getActiveDoc(state.documents, state.activeDocId);
      if (state.annotations.length === 0) {
        set({ statusMessage: '내보낼 형광펜·메모가 없습니다.' });
        return;
      }
      const md = buildAnnotationsMarkdown(doc, state.annotations);
      downloadMarkdownFile(`${doc.title}_notes.md`, md);
      set({ statusMessage: 'Markdown 노트를 다운로드했습니다.' });
    },

    setViewMode: (viewMode) => set({ viewMode }),
    setThemeMode: (themeMode) => set({ themeMode }),
    setFontSizePx: (size) => set({ fontSizePx: Math.max(13, Math.min(24, size)) }),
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
      stopAllAudio();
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
        stopAllAudio();
        set({ isPlaying: false, isSynthesizing: false });
        updateMediaSession(getActiveDoc(state.documents, state.activeDocId), state.segments[state.currentIndex], false);
      } else {
        set({ isPlaying: true, errorMessage: null, statusMessage: null });
        void speakCurrent();
      }
    },

    pause: () => {
      stopAllAudio();
      set({ isPlaying: false, isSynthesizing: false });
    },

    playAt: (index) => {
      const state = get();
      if (index < 0 || index >= state.segments.length) return;
      void saveReadingPosition(state.activeDocId, index);
      set({ currentIndex: index, isPlaying: true, errorMessage: null, statusMessage: null });
      void speakCurrent();
    },

    nextSentence: () => {
      const state = get();
      if (state.currentIndex + 1 >= state.segments.length) return;
      set({ currentIndex: state.currentIndex + 1 });
      if (state.isPlaying) void speakCurrent();
    },

    prevSentence: () => {
      const state = get();
      if (state.currentIndex - 1 < 0) return;
      set({ currentIndex: state.currentIndex - 1 });
      if (state.isPlaying) void speakCurrent();
    },

    nextParagraph: () => {
      const state = get();
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      const next = state.segments.findIndex((s) => s.paragraphIndex > curPara);
      if (next < 0) return;
      set({ currentIndex: next });
      if (state.isPlaying) void speakCurrent();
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
      if (state.isPlaying) void speakCurrent();
    },

    jumpToParagraph: (paraIndex) => {
      const state = get();
      const target = state.segments.findIndex((s) => s.paragraphIndex >= paraIndex);
      if (target < 0) return;
      set({ currentIndex: target });
      if (state.isPlaying) void speakCurrent();
    },

    setSpeechRate: (rate) => {
      const state = get();
      const clamped = Math.max(0.6, Math.min(2.2, Math.round(rate * 10) / 10));
      const nextSettings = { ...state.ttsSettings, speechRate: clamped };
      saveSettings(nextSettings);
      set({ ttsSettings: nextSettings });
      if (activeAudioEl) {
        activeAudioEl.playbackRate = clamped;
      } else if (state.isPlaying && nextSettings.engineId === 'web-speech') {
        void speakCurrent();
      }
    },

    setFootnoteMode: (mode) => {
      const state = get();
      const doc = getActiveDoc(state.documents, state.activeDocId);
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      const nextSettings = { ...state.ttsSettings, footnoteMode: mode };
      saveSettings(nextSettings);
      const { nextQueue, nextIdx } = rebuildQueue(
        doc,
        mode,
        state.filterConfig,
        nextSettings.announceFootnoteCue,
        curPara,
      );
      set({ ttsSettings: nextSettings, segments: nextQueue, currentIndex: nextIdx });
      if (state.isPlaying) void speakCurrent();
    },

    setSleepTimerMode: (mode) => {
      if (sleepTimerHandle) {
        clearTimeout(sleepTimerHandle);
        sleepTimerHandle = null;
      }
      const minutesMap: Partial<Record<SleepTimerMode, number>> = {
        MIN_15: 15,
        MIN_30: 30,
        MIN_45: 45,
        MIN_60: 60,
      };
      const mins = minutesMap[mode];
      if (mins) {
        sleepTimerHandle = setTimeout(() => {
          stopAllAudio();
          set({ isPlaying: false, sleepTimerMode: 'OFF', statusMessage: `수면 타이머(${mins}분)가 종료되어 재생을 멈췄습니다.` });
        }, mins * 60 * 1000);
      }
      set({ sleepTimerMode: mode });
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

    addPronunciationRule: (pattern, replacement, isRegex) => {
      const p = pattern.trim();
      if (!p) return;
      const state = get();
      const nextRule = { id: Date.now(), pattern: p, replacement, isRegex, enabled: true };
      const nextFilter = { ...state.filterConfig, pronunciationRules: [...state.filterConfig.pronunciationRules, nextRule] };
      const doc = getActiveDoc(state.documents, state.activeDocId);
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      const { nextQueue, nextIdx } = rebuildQueue(doc, state.ttsSettings.footnoteMode, nextFilter, state.ttsSettings.announceFootnoteCue, curPara);
      set({ filterConfig: nextFilter, segments: nextQueue, currentIndex: nextIdx });
    },

    deletePronunciationRule: (id) => {
      const state = get();
      const nextFilter = { ...state.filterConfig, pronunciationRules: state.filterConfig.pronunciationRules.filter((r) => r.id !== id) };
      const doc = getActiveDoc(state.documents, state.activeDocId);
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      const { nextQueue, nextIdx } = rebuildQueue(doc, state.ttsSettings.footnoteMode, nextFilter, state.ttsSettings.announceFootnoteCue, curPara);
      set({ filterConfig: nextFilter, segments: nextQueue, currentIndex: nextIdx });
    },

    previewVoice: () => {
      const state = get();
      const sample = '안녕하세요, 글숨 웹 버전 미리 듣기 음성입니다.';
      stopAllAudio();
      set({ isPlaying: false });
      if (state.ttsSettings.engineId === 'web-speech') {
        webSpeechClient.speak(sample, 'ko-KR', false, state.ttsSettings, () => {}, (err) => set({ errorMessage: err }));
        return;
      }
      const myToken = playbackToken;
      set({ isSynthesizing: true, errorMessage: null });
      const run = async () => {
        try {
          const blob =
            state.ttsSettings.engineId === 'supertonic'
              ? await supertonicClient.synthesize(sample, state.ttsSettings.supertonicKoVoice, 'ko-KR', 1.0)
              : state.ttsSettings.engineId === 'supertonic-2'
                ? await supertonic2Client.synthesize(sample, state.ttsSettings.supertonicKoVoice, 'ko-KR', 1.0)
                : await cloudByokClient.synthesize(sample, 'ko-KR', false, state.ttsSettings);
          if (myToken !== playbackToken) return;
          const url = URL.createObjectURL(blob);
          activeAudioUrl = url;
          const audio = new Audio(url);
          audio.volume = state.ttsSettings.volume;
          audio.playbackRate = state.ttsSettings.speechRate;
          activeAudioEl = audio;
          set({ isSynthesizing: false });
          await audio.play();
        } catch (e) {
          if (myToken !== playbackToken) return;
          set({ isSynthesizing: false, errorMessage: e instanceof Error ? e.message : '미리 듣기 실패' });
        }
      };
      void run();
    },

    updateTtsSettings: (patch) => {
      const state = get();
      const nextSettings = { ...state.ttsSettings, ...patch };
      saveSettings(nextSettings);
      if (activeAudioEl && patch.volume !== undefined) {
        activeAudioEl.volume = Math.max(0, Math.min(1, patch.volume));
      }
      set({ ttsSettings: nextSettings });
    },

    refreshSupertonicStatus: async () => {
      const isV2 = get().ttsSettings.engineId === 'supertonic-2';
      const store = isV2 ? supertonic2ModelStore : supertonicModelStore;
      const status = await store.checkStatus();
      set({ supertonicStatus: status });
    },

    downloadSupertonicModel: async () => {
      const isV2 = get().ttsSettings.engineId === 'supertonic-2';
      const store = isV2 ? supertonic2ModelStore : supertonicModelStore;
      try {
        await store.downloadAll((status) => {
          set({ supertonicStatus: status });
        });
      } catch (e) {
        const cur = await store.checkStatus();
        set({
          supertonicStatus: {
            ...cur,
            errorMessage: e instanceof Error ? e.message : '다운로드 중 오류가 발생했습니다.',
          },
        });
      }
    },

    importSupertonicFiles: async (files: FileList) => {
      const isV2 = get().ttsSettings.engineId === 'supertonic-2';
      const store = isV2 ? supertonic2ModelStore : supertonicModelStore;
      try {
        await store.importFromFiles(files, (status) => {
          set({ supertonicStatus: status });
        });
      } catch (e) {
        const cur = await store.checkStatus();
        set({
          supertonicStatus: {
            ...cur,
            errorMessage: e instanceof Error ? e.message : '파일 가져오기 중 오류가 발생했습니다.',
          },
        });
      }
    },

    cancelSupertonicDownload: () => {
      supertonicModelStore.cancelDownload();
      supertonic2ModelStore.cancelDownload();
    },

    deleteSupertonicModel: async () => {
      const isV2 = get().ttsSettings.engineId === 'supertonic-2';
      const store = isV2 ? supertonic2ModelStore : supertonicModelStore;
      const client = isV2 ? supertonic2Client : supertonicClient;
      client.release();
      const status = await store.deleteAll();
      set({ supertonicStatus: status });
    },

    clearError: () => set({ errorMessage: null }),
  };
});
