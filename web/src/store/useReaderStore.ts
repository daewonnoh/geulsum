import { create } from 'zustand';
import type {
  AnnotationItem,
  CropMargins,
  FootnoteMode,
  HighlightColor,
  NoteExportFormat,
  ParsedDocument,
  ReaderThemeMode,
  ReaderViewMode,
  ReadingLogEntry,
  SleepTimerMode,
  SmartFilterConfig,
  SpeechSegment,
  TableMathMode,
  TtsSettings,
} from '../types/document';
import { DEFAULT_CROP_MARGINS, DEFAULT_SMART_FILTER, DEFAULT_TTS_SETTINGS } from '../types/document';
import { createSamplePaper } from '../core/samplePaper';
import { buildSpeechQueue } from '../core/speechQueue';
import { parseDocumentFile } from '../parsers';
import { webSpeechClient } from '../tts/webSpeechClient';
import { supertonicClient, supertonic2Client } from '../tts/supertonicClient';
import { cloudByokClient } from '../tts/cloudByokClient';
import { supertonicModelStore, supertonic2ModelStore, type SupertonicModelStatus } from '../tts/supertonicModelStore';
import { exportDocumentAudio } from '../tts/audioExporter';
import { voiceMemoRecorder } from '../audio/voiceMemoRecorder';
import { detectLanguage, processForSpeech } from '../core/smartFilter';
import { buildAnnotationsExport, downloadAnnotationsFile } from '../core/markdownExport';
import {
  deleteAnnotationFromDb,
  deleteDocumentFromDb,
  loadAllDocumentsFromDb,
  loadAllReadingLogs,
  loadAllReadingPositions,
  loadAnnotationsForDoc,
  loadCropMargins,
  loadReadingPosition,
  saveAnnotationToDb,
  saveCropMargins as saveCropMarginsToDb,
  saveDocumentToDb,
  saveReadingLogEntry,
  saveReadingPosition,
  type ReadingPositionRecord,
} from '../storage/libraryDb';

function getTodayDateKey(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

const SETTINGS_STORAGE_KEY = 'geulsum_web_tts_settings_v1';
const FILTER_STORAGE_KEY = 'geulsum_web_filter_config_v1';
const UI_PREFS_STORAGE_KEY = 'geulsum_web_ui_prefs_v1';

interface UiPrefs {
  themeMode: ReaderThemeMode;
  fontSizePx: number;
  hasSeenOnboarding: boolean;
}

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

function loadSavedFilter(): SmartFilterConfig {
  try {
    const raw = localStorage.getItem(FILTER_STORAGE_KEY);
    if (!raw) return { ...DEFAULT_SMART_FILTER };
    return { ...DEFAULT_SMART_FILTER, ...JSON.parse(raw) };
  } catch {
    return { ...DEFAULT_SMART_FILTER };
  }
}

function saveFilter(filter: SmartFilterConfig): void {
  try {
    localStorage.setItem(FILTER_STORAGE_KEY, JSON.stringify(filter));
  } catch {
    // ignore
  }
}

function loadUiPrefs(): UiPrefs {
  try {
    const raw = localStorage.getItem(UI_PREFS_STORAGE_KEY);
    if (!raw) return { themeMode: 'SEPIA', fontSizePx: 16, hasSeenOnboarding: false };
    return { themeMode: 'SEPIA', fontSizePx: 16, hasSeenOnboarding: false, ...JSON.parse(raw) };
  } catch {
    return { themeMode: 'SEPIA', fontSizePx: 16, hasSeenOnboarding: false };
  }
}

function saveUiPrefs(prefs: UiPrefs): void {
  try {
    localStorage.setItem(UI_PREFS_STORAGE_KEY, JSON.stringify(prefs));
  } catch {
    // ignore
  }
}

interface ReaderState {
  documents: ParsedDocument[];
  activeDocId: string;
  segments: SpeechSegment[];
  annotations: AnnotationItem[];
  readingPositions: Record<string, ReadingPositionRecord>;
  readingLogs: ReadingLogEntry[];
  cropMargins: CropMargins;
  isCropEditMode: boolean;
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
  statsOpen: boolean;
  onboardingOpen: boolean;
  activeFootnotePopup: { number: string; text: string } | null;

  filterConfig: SmartFilterConfig;
  ttsSettings: TtsSettings;
  sleepTimerMode: SleepTimerMode;
  sleepTimerRemainingSec: number | null;
  supertonicStatus: SupertonicModelStatus;
  supertonic2Status: SupertonicModelStatus;

  isRecordingVoiceMemo: boolean;
  playingVoiceMemoId: string | null;
  isExportingAudio: boolean;
  audioExportStatus: string | null;

  // Actions
  hydrateFromDb: () => Promise<void>;
  loadFile: (file: File) => Promise<void>;
  selectDocument: (docId: string) => void;
  deleteDocument: (docId: string) => void;
  addAnnotation: (color: HighlightColor, noteText?: string) => void;
  addAnnotationForSegment: (segmentIndex: number, color: HighlightColor, noteText?: string) => void;
  deleteAnnotation: (id: string) => void;
  exportAnnotationsMarkdown: () => void;
  exportAnnotations: (format: NoteExportFormat) => void;
  copyAnnotations: (format: NoteExportFormat) => Promise<void>;
  setViewMode: (mode: ReaderViewMode) => void;
  setThemeMode: (mode: ReaderThemeMode) => void;
  setFontSizePx: (size: number) => void;
  setSidebarTab: (tab: 'LIBRARY' | 'TOC' | 'NOTES') => void;
  setSidebarOpen: (open: boolean) => void;
  setSettingsOpen: (open: boolean) => void;
  setStatsOpen: (open: boolean) => void;
  setOnboardingOpen: (open: boolean) => void;
  completeOnboarding: () => void;
  setCropEditMode: (enabled: boolean) => void;
  saveCropMargins: (margins: CropMargins) => void;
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
  deleteSupertonicModel: (targetEngine?: 'supertonic' | 'supertonic-2') => Promise<void>;
  toggleVoiceMemoRecording: () => Promise<void>;
  togglePlayVoiceMemo: (item: AnnotationItem) => void;
  exportCurrentDocumentAudio: () => Promise<void>;
  cancelAudioExport: () => void;
  clearError: () => void;
}

const initialSample = createSamplePaper();
const initialSettings = loadSavedSettings();
const initialFilter = loadSavedFilter();
const initialUiPrefs = loadUiPrefs();
const initialQueue = buildSpeechQueue(
  initialSample,
  initialSettings.footnoteMode,
  initialFilter,
  initialSettings.announceFootnoteCue,
);

let activeAudioEl: HTMLAudioElement | null = null;
let activeAudioUrl: string | null = null;
let voiceMemoAudioEl: HTMLAudioElement | null = null;
let voiceMemoAudioUrl: string | null = null;
let voiceMemoAnchorIndex: number | null = null;
let resumeTtsAfterVoiceMemo = false;
let audioExportAbort: AbortController | null = null;
let playbackToken = 0;
let sleepTimerHandle: ReturnType<typeof setInterval> | null = null;
let segmentSpeakStartMs = 0;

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

  const recordCompletedSegment = (doc: ParsedDocument) => {
    const now = Date.now();
    const elapsedSec =
      segmentSpeakStartMs > 0
        ? Math.max(1, Math.min(180, Math.round((now - segmentSpeakStartMs) / 1000)))
        : 3;
    segmentSpeakStartMs = 0;
    const dateKey = getTodayDateKey();
    const id = `${dateKey}::${doc.id}`;
    const prevLogs = get().readingLogs;
    const existing = prevLogs.find((l) => l.id === id);
    const updated: ReadingLogEntry = existing
      ? {
          ...existing,
          documentTitle: doc.title,
          durationSec: existing.durationSec + elapsedSec,
          sentencesCount: existing.sentencesCount + 1,
          updatedAt: now,
        }
      : {
          id,
          dateKey,
          documentId: doc.id,
          documentTitle: doc.title,
          durationSec: elapsedSec,
          sentencesCount: 1,
          updatedAt: now,
        };
    void saveReadingLogEntry(updated);
    const nextLogs = existing
      ? prevLogs.map((l) => (l.id === id ? updated : l))
      : [...prevLogs, updated];
    set({ readingLogs: nextLogs });
  };

  const advanceAfterSegment = () => {
    const latest = get();
    if (!latest.isPlaying) return;
    const doc = getActiveDoc(latest.documents, latest.activeDocId);
    recordCompletedSegment(doc);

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
      const nextIdx = latest.currentIndex + 1;
      void saveReadingPosition(doc.id, nextIdx, latest.segments.length);
      set({
        currentIndex: nextIdx,
        readingPositions: {
          ...latest.readingPositions,
          [doc.id]: {
            docId: doc.id,
            segmentIndex: nextIdx,
            totalSegments: latest.segments.length,
            updatedAt: Date.now(),
          },
        },
      });
      void speakCurrent();
    } else {
      void saveReadingPosition(doc.id, latest.currentIndex, latest.segments.length);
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
    segmentSpeakStartMs = Date.now();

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
    readingPositions: {},
    readingLogs: [],
    cropMargins: { ...DEFAULT_CROP_MARGINS },
    isCropEditMode: false,
    currentIndex: 0,
    isPlaying: false,
    isSynthesizing: false,
    isLoadingFile: false,
    errorMessage: null,
    statusMessage: null,

    viewMode: 'REFLOW',
    themeMode: initialUiPrefs.themeMode,
    fontSizePx: initialUiPrefs.fontSizePx,
    sidebarTab: 'TOC',
    sidebarOpen: typeof window !== 'undefined' ? window.innerWidth >= 1024 : true,
    settingsOpen: false,
    statsOpen: false,
    onboardingOpen: !initialUiPrefs.hasSeenOnboarding,
    activeFootnotePopup: null,

    filterConfig: initialFilter,
    ttsSettings: initialSettings,
    sleepTimerMode: 'OFF',
    sleepTimerRemainingSec: null,
    supertonicStatus: {
      isInstalled: false,
      isDownloading: false,
      progress: 0,
      statusText: '상태 확인 중...',
      installedSizeMb: 0,
      errorMessage: null,
    },
    supertonic2Status: {
      isInstalled: false,
      isDownloading: false,
      progress: 0,
      statusText: '상태 확인 중...',
      installedSizeMb: 0,
      errorMessage: null,
    },
    isRecordingVoiceMemo: false,
    playingVoiceMemoId: null,
    isExportingAudio: false,
    audioExportStatus: null,

    hydrateFromDb: async () => {
      const [savedDocs, allPositions, allLogs] = await Promise.all([
        loadAllDocumentsFromDb(),
        loadAllReadingPositions(),
        loadAllReadingLogs(),
      ]);
      const allDocs = savedDocs.length > 0 ? [...savedDocs, initialSample] : [initialSample];
      const activeId = allDocs[0].id;
      const [pos, annots, crop] = await Promise.all([
        loadReadingPosition(activeId),
        loadAnnotationsForDoc(activeId),
        loadCropMargins(activeId),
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
        readingPositions: allPositions,
        readingLogs: allLogs,
        cropMargins: crop,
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
          cropMargins: { ...DEFAULT_CROP_MARGINS },
          isCropEditMode: false,
          currentIndex: 0,
          isLoadingFile: false,
          viewMode: doc.format === 'PDF' ? 'SPLIT' : 'REFLOW',
          statusMessage: `${doc.title} (${doc.paragraphs.length}개 문단, 각주 ${Object.keys(doc.footnotes).length}개)`,
        });
        void saveReadingPosition(doc.id, 0, nextQueue.length);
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
        cropMargins: { ...DEFAULT_CROP_MARGINS },
        isCropEditMode: false,
        currentIndex: 0,
        isPlaying: false,
        isSynthesizing: false,
        viewMode: doc.format === 'PDF' ? state.viewMode : state.viewMode === 'ORIGINAL' ? 'ORIGINAL' : 'REFLOW',
        statusMessage: null,
      });
      void Promise.all([
        loadReadingPosition(doc.id),
        loadAnnotationsForDoc(doc.id),
        loadCropMargins(doc.id),
      ]).then(([pos, annots, crop]) => {
        if (get().activeDocId !== doc.id) return;
        set({
          currentIndex: Math.min(pos, Math.max(0, nextQueue.length - 1)),
          annotations: annots,
          cropMargins: crop,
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
      get().addAnnotationForSegment(get().currentIndex, color, noteText);
    },

    addAnnotationForSegment: (segmentIndex, color, noteText) => {
      const state = get();
      const seg = state.segments[segmentIndex];
      if (!seg) return;
      const item: AnnotationItem = {
        id: `ann_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
        documentId: state.activeDocId,
        paragraphIndex: seg.paragraphIndex,
        segmentIndex,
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
      if (get().playingVoiceMemoId === id && voiceMemoAudioEl) {
        voiceMemoAudioEl.pause();
        voiceMemoAudioEl = null;
        if (voiceMemoAudioUrl) {
          URL.revokeObjectURL(voiceMemoAudioUrl);
          voiceMemoAudioUrl = null;
        }
        set({ playingVoiceMemoId: null });
      }
      void deleteAnnotationFromDb(id);
      set({ annotations: get().annotations.filter((a) => a.id !== id) });
    },

    exportAnnotationsMarkdown: () => {
      get().exportAnnotations('MARKDOWN');
    },

    exportAnnotations: (format) => {
      const state = get();
      const doc = getActiveDoc(state.documents, state.activeDocId);
      if (state.annotations.length === 0) {
        set({ statusMessage: '내보낼 형광펜·메모가 없습니다.' });
        return;
      }
      const content = buildAnnotationsExport(doc, state.annotations, format);
      const ext = format === 'TXT' ? 'txt' : 'md';
      downloadAnnotationsFile(`${doc.title}_글숨노트.${ext}`, content, format);
      set({ statusMessage: `${format === 'TXT' ? 'TXT' : 'Markdown(.md)'} 노트를 다운로드했습니다.` });
    },

    copyAnnotations: async (format) => {
      const state = get();
      const doc = getActiveDoc(state.documents, state.activeDocId);
      if (state.annotations.length === 0) {
        set({ statusMessage: '복사할 형광펜·메모가 없습니다.' });
        return;
      }
      const content = buildAnnotationsExport(doc, state.annotations, format);
      try {
        await navigator.clipboard.writeText(content);
        set({ statusMessage: '노트 내용을 클립보드에 복사했습니다.' });
      } catch {
        set({ errorMessage: '클립보드 복사에 실패했습니다. 파일 다운로드 버튼을 이용해 주세요.' });
      }
    },

    setViewMode: (viewMode) => set({ viewMode, isCropEditMode: false }),
    setThemeMode: (themeMode) => {
      const state = get();
      saveUiPrefs({
        themeMode,
        fontSizePx: state.fontSizePx,
        hasSeenOnboarding: !state.onboardingOpen,
      });
      set({ themeMode });
    },
    setFontSizePx: (size) => {
      const clamped = Math.max(13, Math.min(26, size));
      const state = get();
      saveUiPrefs({
        themeMode: state.themeMode,
        fontSizePx: clamped,
        hasSeenOnboarding: !state.onboardingOpen,
      });
      set({ fontSizePx: clamped });
    },
    setSidebarTab: (sidebarTab) => set({ sidebarTab }),
    setSidebarOpen: (sidebarOpen) => set({ sidebarOpen }),
    setSettingsOpen: (settingsOpen) => set({ settingsOpen }),
    setStatsOpen: (statsOpen) => set({ statsOpen }),
    setOnboardingOpen: (onboardingOpen) => set({ onboardingOpen }),
    completeOnboarding: () => {
      const state = get();
      saveUiPrefs({
        themeMode: state.themeMode,
        fontSizePx: state.fontSizePx,
        hasSeenOnboarding: true,
      });
      set({ onboardingOpen: false });
    },
    setCropEditMode: (isCropEditMode) => set({ isCropEditMode }),
    saveCropMargins: (cropMargins) => {
      const docId = get().activeDocId;
      void saveCropMarginsToDb(docId, cropMargins);
      set({ cropMargins, isCropEditMode: false, statusMessage: 'PDF 여백 설정이 저장되었습니다.' });
    },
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
      void saveReadingPosition(state.activeDocId, index, state.segments.length);
      set({
        currentIndex: index,
        isPlaying: true,
        errorMessage: null,
        statusMessage: null,
        readingPositions: {
          ...state.readingPositions,
          [state.activeDocId]: {
            docId: state.activeDocId,
            segmentIndex: index,
            totalSegments: state.segments.length,
            updatedAt: Date.now(),
          },
        },
      });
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
      const clamped = Math.max(0.5, Math.min(3.0, Math.round(rate * 20) / 20));
      const nextSettings = { ...state.ttsSettings, speechRate: clamped };
      saveSettings(nextSettings);
      set({ ttsSettings: nextSettings });
      if (activeAudioEl) {
        activeAudioEl.playbackRate = Math.max(0.5, Math.min(2.5, clamped));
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
        clearInterval(sleepTimerHandle);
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
        const endAt = Date.now() + mins * 60 * 1000;
        set({ sleepTimerMode: mode, sleepTimerRemainingSec: mins * 60 });
        sleepTimerHandle = setInterval(() => {
          const rem = Math.max(0, Math.ceil((endAt - Date.now()) / 1000));
          if (rem <= 0) {
            if (sleepTimerHandle) {
              clearInterval(sleepTimerHandle);
              sleepTimerHandle = null;
            }
            stopAllAudio();
            set({
              isPlaying: false,
              sleepTimerMode: 'OFF',
              sleepTimerRemainingSec: null,
              statusMessage: `수면 타이머(${mins}분)가 종료되어 재생을 멈췄습니다.`,
            });
          } else {
            set({ sleepTimerRemainingSec: rem });
          }
        }, 1000);
      } else {
        set({ sleepTimerMode: mode, sleepTimerRemainingSec: null });
      }
    },

    toggleFilterOption: (key) => {
      const state = get();
      const nextFilter = { ...state.filterConfig, [key]: !state.filterConfig[key] };
      saveFilter(nextFilter);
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
      saveFilter(nextFilter);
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
      saveFilter(nextFilter);
      const doc = getActiveDoc(state.documents, state.activeDocId);
      const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
      const { nextQueue, nextIdx } = rebuildQueue(doc, state.ttsSettings.footnoteMode, nextFilter, state.ttsSettings.announceFootnoteCue, curPara);
      set({ filterConfig: nextFilter, segments: nextQueue, currentIndex: nextIdx });
    },

    deletePronunciationRule: (id) => {
      const state = get();
      const nextFilter = { ...state.filterConfig, pronunciationRules: state.filterConfig.pronunciationRules.filter((r) => r.id !== id) };
      saveFilter(nextFilter);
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
      if (patch.announceFootnoteCue !== undefined && patch.announceFootnoteCue !== state.ttsSettings.announceFootnoteCue) {
        const doc = getActiveDoc(state.documents, state.activeDocId);
        const curPara = state.segments[state.currentIndex]?.paragraphIndex ?? 0;
        const { nextQueue, nextIdx } = rebuildQueue(
          doc,
          nextSettings.footnoteMode,
          state.filterConfig,
          nextSettings.announceFootnoteCue,
          curPara,
        );
        set({ ttsSettings: nextSettings, segments: nextQueue, currentIndex: nextIdx });
        return;
      }
      set({ ttsSettings: nextSettings });
    },

    refreshSupertonicStatus: async () => {
      const [s3, s2] = await Promise.all([
        supertonicModelStore.checkStatus(),
        supertonic2ModelStore.checkStatus(),
      ]);
      set({ supertonicStatus: s3, supertonic2Status: s2 });
    },

    downloadSupertonicModel: async () => {
      const isV2 = get().ttsSettings.engineId === 'supertonic-2';
      const store = isV2 ? supertonic2ModelStore : supertonicModelStore;
      try {
        await store.downloadAll((status) => {
          set(isV2 ? { supertonic2Status: status } : { supertonicStatus: status });
        });
      } catch (e) {
        const cur = await store.checkStatus();
        const errStatus = {
          ...cur,
          errorMessage: e instanceof Error ? e.message : '다운로드 중 오류가 발생했습니다.',
        };
        set(isV2 ? { supertonic2Status: errStatus } : { supertonicStatus: errStatus });
      }
    },

    importSupertonicFiles: async (files: FileList) => {
      const isV2 = get().ttsSettings.engineId === 'supertonic-2';
      const store = isV2 ? supertonic2ModelStore : supertonicModelStore;
      try {
        await store.importFromFiles(files, (status) => {
          set(isV2 ? { supertonic2Status: status } : { supertonicStatus: status });
        });
      } catch (e) {
        const cur = await store.checkStatus();
        const errStatus = {
          ...cur,
          errorMessage: e instanceof Error ? e.message : '파일 가져오기 중 오류가 발생했습니다.',
        };
        set(isV2 ? { supertonic2Status: errStatus } : { supertonicStatus: errStatus });
      }
    },

    cancelSupertonicDownload: () => {
      supertonicModelStore.cancelDownload();
      supertonic2ModelStore.cancelDownload();
    },

    deleteSupertonicModel: async (targetEngine) => {
      const target = targetEngine ?? (get().ttsSettings.engineId === 'supertonic-2' ? 'supertonic-2' : 'supertonic');
      const isV2 = target === 'supertonic-2';
      const store = isV2 ? supertonic2ModelStore : supertonicModelStore;
      const client = isV2 ? supertonic2Client : supertonicClient;
      client.release();
      const status = await store.deleteAll();
      const state = get();
      const patch: Partial<ReaderState> = isV2 ? { supertonic2Status: status } : { supertonicStatus: status };
      if (state.ttsSettings.engineId === target) {
        const fallback = isV2
          ? state.supertonicStatus.isInstalled ? 'supertonic' : 'web-speech'
          : state.supertonic2Status.isInstalled ? 'supertonic-2' : 'web-speech';
        const nextSettings = { ...state.ttsSettings, engineId: fallback as TtsSettings['engineId'] };
        saveSettings(nextSettings);
        patch.ttsSettings = nextSettings;
      }
      set(patch);
    },

    toggleVoiceMemoRecording: async () => {
      const state = get();
      if (state.isRecordingVoiceMemo) {
        const recorded = await voiceMemoRecorder.stop();
        const anchorIdx = voiceMemoAnchorIndex ?? state.currentIndex;
        const anchorSeg = state.segments[anchorIdx];
        if (recorded && anchorSeg) {
          const item: AnnotationItem = {
            id: `vm_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
            documentId: state.activeDocId,
            paragraphIndex: anchorSeg.paragraphIndex,
            segmentIndex: anchorIdx,
            quoteText: anchorSeg.displayText,
            color: 'BLUE',
            voiceMemoBlob: recorded.blob,
            voiceMemoMimeType: recorded.mimeType,
            voiceDurationMs: recorded.durationMs,
            createdAtEpochMs: Date.now(),
          };
          void saveAnnotationToDb(item);
          set({
            isRecordingVoiceMemo: false,
            annotations: [...get().annotations, item],
            statusMessage: `음성 메모가 저장되었습니다. (${(recorded.durationMs / 1000).toFixed(1)}초)`,
          });
        } else {
          set({ isRecordingVoiceMemo: false });
        }
        const shouldResume = resumeTtsAfterVoiceMemo;
        voiceMemoAnchorIndex = null;
        resumeTtsAfterVoiceMemo = false;
        if (shouldResume) {
          get().togglePlay();
        }
        return;
      }

      try {
        resumeTtsAfterVoiceMemo = state.isPlaying;
        if (resumeTtsAfterVoiceMemo) {
          get().pause();
        }
        voiceMemoAnchorIndex = state.currentIndex;
        await voiceMemoRecorder.start();
        set({ isRecordingVoiceMemo: true, errorMessage: null, statusMessage: '음성 메모 녹음 중... 다시 누르면 저장됩니다.' });
      } catch (e) {
        resumeTtsAfterVoiceMemo = false;
        voiceMemoAnchorIndex = null;
        set({
          isRecordingVoiceMemo: false,
          errorMessage: e instanceof Error ? e.message : '마이크 권한을 허용해 주세요.',
        });
      }
    },

    togglePlayVoiceMemo: (item) => {
      if (!item.voiceMemoBlob) return;
      const state = get();
      if (state.playingVoiceMemoId === item.id) {
        if (voiceMemoAudioEl) {
          voiceMemoAudioEl.pause();
          voiceMemoAudioEl = null;
        }
        if (voiceMemoAudioUrl) {
          URL.revokeObjectURL(voiceMemoAudioUrl);
          voiceMemoAudioUrl = null;
        }
        set({ playingVoiceMemoId: null });
        return;
      }

      if (state.isPlaying) get().pause();
      if (voiceMemoAudioEl) {
        voiceMemoAudioEl.pause();
        voiceMemoAudioEl = null;
      }
      if (voiceMemoAudioUrl) {
        URL.revokeObjectURL(voiceMemoAudioUrl);
        voiceMemoAudioUrl = null;
      }

      const url = URL.createObjectURL(item.voiceMemoBlob);
      voiceMemoAudioUrl = url;
      const audio = new Audio(url);
      voiceMemoAudioEl = audio;
      audio.onended = () => {
        if (voiceMemoAudioUrl === url) {
          URL.revokeObjectURL(url);
          voiceMemoAudioUrl = null;
        }
        voiceMemoAudioEl = null;
        set({ playingVoiceMemoId: null });
      };
      audio.onerror = () => {
        set({ playingVoiceMemoId: null, errorMessage: '음성 메모를 재생할 수 없습니다.' });
      };
      set({ playingVoiceMemoId: item.id });
      void audio.play();
    },

    exportCurrentDocumentAudio: async () => {
      const state = get();
      if (state.isExportingAudio) return;
      const doc = getActiveDoc(state.documents, state.activeDocId);
      if (state.segments.length === 0) return;

      audioExportAbort = new AbortController();
      set({
        isExportingAudio: true,
        errorMessage: null,
        audioExportStatus: `오디오 파일 생성 중... (0/${state.segments.length})`,
      });

      try {
        const res = await exportDocumentAudio(
          doc.title,
          state.segments,
          state.ttsSettings.engineId,
          (seg) => synthesizeBlobForSegment(seg, get().ttsSettings),
          (done, total) => {
            set({ audioExportStatus: `오디오 파일 생성 중... (${done}/${total} 문장)` });
          },
          audioExportAbort.signal,
        );
        set({
          isExportingAudio: false,
          audioExportStatus: null,
          statusMessage: `오디오 내보내기 완료: ${res.filename} (${res.count}문장)`,
        });
      } catch (e) {
        set({
          isExportingAudio: false,
          audioExportStatus: null,
          errorMessage: e instanceof Error ? e.message : '오디오 내보내기 중 오류가 발생했습니다.',
        });
      } finally {
        audioExportAbort = null;
      }
    },

    cancelAudioExport: () => {
      audioExportAbort?.abort();
    },

    clearError: () => set({ errorMessage: null }),
  };
});
