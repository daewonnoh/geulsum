import type { SpeechLanguage, TtsSettings } from '../types/document';

export interface WebVoiceOption {
  name: string;
  lang: string;
  localService: boolean;
}

function scoreVoice(voice: SpeechSynthesisVoice, targetLang: SpeechLanguage): number {
  const name = voice.name.toLowerCase();
  const lang = voice.lang.toLowerCase();
  const targetPrefix = targetLang.slice(0, 2).toLowerCase();

  if (!lang.startsWith(targetPrefix)) return -1;

  let score = 0;

  // Exact locale match bonus (e.g., ko-KR over ko, en-US over en-GB)
  if (lang === targetLang.toLowerCase()) score += 20;

  // Highest quality: Natural / Neural online voices (Edge/Chrome)
  if (/natural|neural|online/.test(name)) score += 100;
  // Google voices in Chrome (generally much smoother than legacy OS voices)
  if (/google/.test(name)) score += 85;
  // Well-known high-quality named voices
  if (/sunhi|injoon|hyunsu|aria|andrew|jenny|guy|ava|allison|samantha|enhanced|premium/.test(name)) {
    score += 45;
  }
  // macOS Yuna / Sora are acceptable fallback compared to unknown voices
  if (/yuna|sora|nara/.test(name)) score += 25;

  // Avoid obviously novelty / robotic voices on macOS
  if (/compact|whisper|zarvox|trinoids|boing|bells|cellos|deranged|hysterical|organ|bad news|good news|albert|fred|ralph|kathy|junior|bubbles|wobble|jester/.test(name)) {
    score -= 200;
  }

  return score;
}

class WebSpeechTtsClient {
  private currentUtterance: SpeechSynthesisUtterance | null = null;
  private sessionId = 0;
  private voicesPromise: Promise<SpeechSynthesisVoice[]> | null = null;
  private startTimer: ReturnType<typeof setTimeout> | null = null;

  isSupported(): boolean {
    return typeof window !== 'undefined' && 'speechSynthesis' in window;
  }

  /** Eagerly trigger async voice loading in Chrome/Safari on page load. */
  warmup(): void {
    if (!this.isSupported()) return;
    void this.ensureVoicesLoaded(600);
  }

  private ensureVoicesLoaded(timeoutMs = 500): Promise<SpeechSynthesisVoice[]> {
    if (!this.isSupported()) return Promise.resolve([]);
    const existing = window.speechSynthesis.getVoices();
    if (existing.length > 0) return Promise.resolve(existing);

    if (this.voicesPromise) return this.voicesPromise;

    this.voicesPromise = new Promise((resolve) => {
      let settled = false;
      const finish = () => {
        if (settled) return;
        settled = true;
        window.speechSynthesis.removeEventListener('voiceschanged', onChanged);
        clearTimeout(timer);
        this.voicesPromise = null;
        resolve(window.speechSynthesis.getVoices());
      };
      const onChanged = () => {
        if (window.speechSynthesis.getVoices().length > 0) {
          finish();
        }
      };
      const timer = setTimeout(finish, timeoutMs);
      window.speechSynthesis.addEventListener('voiceschanged', onChanged);
      // Trigger lazy load
      window.speechSynthesis.getVoices();
    });

    return this.voicesPromise;
  }

  getVoices(): WebVoiceOption[] {
    if (!this.isSupported()) return [];
    return window.speechSynthesis.getVoices().map((v) => ({
      name: v.name,
      lang: v.lang,
      localService: v.localService,
    }));
  }

  getResolvedVoiceName(language: SpeechLanguage, settings: TtsSettings): string | null {
    const voice = this.pickVoice(window.speechSynthesis?.getVoices?.() ?? [], language, settings);
    return voice ? voice.name : null;
  }

  private pickVoice(
    voices: SpeechSynthesisVoice[],
    language: SpeechLanguage,
    settings: TtsSettings,
  ): SpeechSynthesisVoice | null {
    if (voices.length === 0) return null;

    const targetLang = settings.autoSwitchLanguage ? language : 'ko-KR';
    const preferredName = targetLang === 'en-US' ? settings.englishVoiceName : settings.koreanVoiceName;
    if (preferredName) {
      const exact = voices.find((v) => v.name === preferredName);
      if (exact) return exact;
    }

    let best: SpeechSynthesisVoice | null = null;
    let bestScore = -1;
    for (const v of voices) {
      const s = scoreVoice(v, targetLang);
      if (s > bestScore) {
        bestScore = s;
        best = v;
      }
    }
    return best;
  }

  stop(): void {
    this.sessionId++;
    if (this.startTimer) {
      clearTimeout(this.startTimer);
      this.startTimer = null;
    }
    this.currentUtterance = null;
    if (this.isSupported() && (window.speechSynthesis.speaking || window.speechSynthesis.pending)) {
      window.speechSynthesis.cancel();
    }
  }

  speak(
    text: string,
    language: SpeechLanguage,
    isFootnote: boolean,
    settings: TtsSettings,
    onEnd: () => void,
    onError: (err: string) => void,
  ): void {
    if (!this.isSupported()) {
      onError('이 브라우저는 Web Speech API 음성 합성을 지원하지 않습니다.');
      return;
    }

    const wasBusy = window.speechSynthesis.speaking || window.speechSynthesis.pending;
    this.stop();
    const mySession = this.sessionId;

    const run = async () => {
      const voices = await this.ensureVoicesLoaded(550);
      if (this.sessionId !== mySession) return;

      const utterance = new SpeechSynthesisUtterance(text);
      const targetLang = settings.autoSwitchLanguage ? language : 'ko-KR';
      utterance.lang = targetLang;
      utterance.rate = Math.max(0.5, Math.min(2.5, settings.speechRate));
      utterance.volume = Math.max(0, Math.min(1, settings.volume));
      utterance.pitch =
        isFootnote && settings.distinctFootnoteTone
          ? Math.max(0.6, Math.min(1.5, settings.pitch * 0.92))
          : Math.max(0.6, Math.min(1.5, settings.pitch));

      const voice = this.pickVoice(voices, language, settings);
      if (voice) {
        utterance.voice = voice;
        // Align lang with the selected voice to prevent Chrome fallback glitches
        utterance.lang = voice.lang || targetLang;
      }

      utterance.onend = () => {
        if (this.sessionId !== mySession) return;
        this.currentUtterance = null;
        onEnd();
      };
      utterance.onerror = (e) => {
        if (this.sessionId !== mySession) return;
        this.currentUtterance = null;
        if (e.error === 'interrupted' || e.error === 'canceled') return;
        onError(`음성 재생 오류: ${e.error}`);
      };

      this.currentUtterance = utterance;
      if (window.speechSynthesis.paused) {
        window.speechSynthesis.resume();
      }
      window.speechSynthesis.speak(utterance);
    };

    // Chrome bug workaround: avoid calling speak() on the exact same tick as cancel()
    if (wasBusy) {
      this.startTimer = setTimeout(() => {
        this.startTimer = null;
        void run();
      }, 40);
    } else {
      void run();
    }
  }
}

export const webSpeechClient = new WebSpeechTtsClient();
