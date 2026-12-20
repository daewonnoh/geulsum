import type { SpeechLanguage, TtsSettings } from '../types/document';

export interface WebVoiceOption {
  name: string;
  lang: string;
  localService: boolean;
}

const isAndroid = typeof navigator !== 'undefined' && /android/i.test(navigator.userAgent);

function scoreVoice(voice: SpeechSynthesisVoice, targetLang: SpeechLanguage, preferLocal = false): number {
  const name = voice.name.toLowerCase();
  const lang = voice.lang.toLowerCase();
  const targetPrefix = targetLang.slice(0, 2).toLowerCase();

  if (!lang.startsWith(targetPrefix)) return -1;

  let score = 0;

  // Exact locale match bonus (e.g., ko-KR over ko, en-US over en-GB)
  if (lang === targetLang.toLowerCase()) score += 20;

  // On Android Chrome, avoid auto-picking network voices that frequently fail
  if (isAndroid && !voice.localService) return -1;

  // On Android Chrome, local built-in voices are far less prone to synthesis-failed
  if ((isAndroid || preferLocal) && voice.localService) score += 15;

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

function splitLongText(text: string, maxLen = 180): string[] {
  const clean = text.trim();
  if (clean.length <= maxLen) return [clean];
  const chunks: string[] = [];
  let rest = clean;
  while (rest.length > maxLen) {
    let splitAt = -1;
    for (const sep of ['. ', '! ', '? ', ', ', '; ', ' ']) {
      const idx = rest.lastIndexOf(sep, maxLen);
      if (idx >= Math.floor(maxLen * 0.4)) {
        splitAt = idx + sep.length;
        break;
      }
    }
    if (splitAt <= 0) splitAt = maxLen;
    const part = rest.slice(0, splitAt).trim();
    if (part) chunks.push(part);
    rest = rest.slice(splitAt).trim();
  }
  if (rest) chunks.push(rest);
  return chunks;
}

class WebSpeechTtsClient {
  private currentUtterance: SpeechSynthesisUtterance | null = null;
  private sessionId = 0;
  private voicesPromise: Promise<SpeechSynthesisVoice[]> | null = null;
  private startTimer: ReturnType<typeof setTimeout> | null = null;
  private lastLang: SpeechLanguage | null = null;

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
    preferLocal = false,
  ): SpeechSynthesisVoice | null {
    if (voices.length === 0) return null;

    const targetLang = settings.autoSwitchLanguage ? language : 'ko-KR';
    const preferredName = targetLang === 'en-US' ? settings.englishVoiceName : settings.koreanVoiceName;
    if (preferredName && !preferLocal) {
      const exact = voices.find((v) => v.name === preferredName);
      if (exact) return exact;
    }

    let best: SpeechSynthesisVoice | null = null;
    let bestScore = -1;
    for (const v of voices) {
      const s = scoreVoice(v, targetLang, preferLocal);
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
    const langChanged = this.lastLang !== null && this.lastLang !== language;
    this.lastLang = language;

    this.stop();
    const mySession = this.sessionId;
    const chunks = splitLongText(text, 180);

    const speakChunkAt = (chunkIdx: number, attempt: number) => {
      if (this.sessionId !== mySession) return;
      const chunkText = chunks[chunkIdx];
      if (!chunkText) {
        onEnd();
        return;
      }

      // Synchronous voice lookup preserves Chrome mobile user-gesture activation
      const voices = window.speechSynthesis.getVoices();

      const utterance = new SpeechSynthesisUtterance(chunkText);
      const targetLang: SpeechLanguage = settings.autoSwitchLanguage ? language : 'ko-KR';
      utterance.lang = attempt >= 2 ? 'ko-KR' : targetLang;
      utterance.rate = Math.max(0.5, Math.min(2.5, settings.speechRate));
      utterance.volume = Math.max(0, Math.min(1, settings.volume));
      utterance.pitch =
        !isAndroid && attempt === 0 && isFootnote && settings.distinctFootnoteTone
          ? Math.max(0.6, Math.min(1.5, settings.pitch * 0.92))
          : 1.0;

      if (attempt === 0) {
        const preferredName = targetLang === 'en-US' ? settings.englishVoiceName : settings.koreanVoiceName;
        // On Android Chrome, leave voice unset by default so the OS uses its reliable native TTS
        if (!isAndroid || preferredName) {
          const voice = this.pickVoice(voices, language, settings, isAndroid);
          if (voice) {
            utterance.voice = voice;
            utterance.lang = voice.lang || targetLang;
          }
        }
      } else if (attempt === 1) {
        // Fallback: explicitly bind a local built-in voice (works on Android devices where voice=null fails)
        const localVoice = this.pickVoice(voices, language, settings, true);
        if (localVoice && localVoice.localService) {
          utterance.voice = localVoice;
          utterance.lang = localVoice.lang || targetLang;
        }
      } else {
        // attempt === 2: minimal safe options with system default engine
        utterance.lang = 'ko-KR';
        utterance.rate = 1.0;
        utterance.pitch = 1.0;
      }

      utterance.onend = () => {
        if (this.sessionId !== mySession) return;
        this.currentUtterance = null;
        if (chunkIdx + 1 < chunks.length) {
          speakChunkAt(chunkIdx + 1, 0);
        } else {
          onEnd();
        }
      };

      utterance.onerror = (e) => {
        if (this.sessionId !== mySession) return;
        this.currentUtterance = null;
        if (e.error === 'interrupted' || e.error === 'canceled') return;

        // Automatic fallback retries on synthesis-failed / voice errors
        if (attempt < 2) {
          if (attempt === 1) {
            window.speechSynthesis.cancel();
          }
          this.startTimer = setTimeout(() => {
            this.startTimer = null;
            speakChunkAt(chunkIdx, attempt + 1);
          }, attempt === 1 ? 200 : 120);
          return;
        }

        const code = e.error ? ` (${e.error})` : '';
        const hint = isAndroid
          ? ' 기기 설정 → 일반 → 글자 읽어주기(TTS)에서 기본 엔진(삼성 TTS 또는 Google)을 확인하거나,'
          : ' 설정에서 다른 성우를 선택하거나';
        onError(
          `브라우저 기본 음성 합성에 실패했습니다${code}.${hint} Supertonic 3·2(오프라인)를 이용해 주세요.`,
        );
      };

      this.currentUtterance = utterance;
      if (window.speechSynthesis.paused) {
        window.speechSynthesis.resume();
      }
      window.speechSynthesis.speak(utterance);
    };

    const delayMs = langChanged ? 150 : wasBusy ? 50 : 0;
    if (delayMs > 0) {
      this.startTimer = setTimeout(() => {
        this.startTimer = null;
        speakChunkAt(0, 0);
      }, delayMs);
    } else {
      speakChunkAt(0, 0);
    }
  }
}

export const webSpeechClient = new WebSpeechTtsClient();
