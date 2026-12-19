import type { SpeechLanguage, TtsSettings } from '../types/document';

export interface WebVoiceOption {
  name: string;
  lang: string;
  localService: boolean;
}

class WebSpeechTtsClient {
  private currentUtterance: SpeechSynthesisUtterance | null = null;
  private sessionId = 0;

  isSupported(): boolean {
    return typeof window !== 'undefined' && 'speechSynthesis' in window;
  }

  getVoices(): WebVoiceOption[] {
    if (!this.isSupported()) return [];
    return window.speechSynthesis.getVoices().map((v) => ({
      name: v.name,
      lang: v.lang,
      localService: v.localService,
    }));
  }

  private pickVoice(language: SpeechLanguage, settings: TtsSettings): SpeechSynthesisVoice | null {
    if (!this.isSupported()) return null;
    const voices = window.speechSynthesis.getVoices();
    if (voices.length === 0) return null;

    const targetLang = settings.autoSwitchLanguage ? language : 'ko-KR';
    const preferredName = targetLang === 'en-US' ? settings.englishVoiceName : settings.koreanVoiceName;
    if (preferredName) {
      const exact = voices.find((v) => v.name === preferredName);
      if (exact) return exact;
    }

    const prefix = targetLang.slice(0, 2).toLowerCase();
    const byLang = voices.filter((v) => v.lang.toLowerCase().startsWith(prefix));
    if (byLang.length === 0) return null;

    // Prefer Google / Microsoft / Apple enhanced natural voices if present
    const preferred =
      byLang.find((v) => /natural|neural|google|yuna|sunhi|injoon|samantha|aria/i.test(v.name)) ||
      byLang[0];
    return preferred;
  }

  stop(): void {
    this.sessionId++;
    this.currentUtterance = null;
    if (this.isSupported()) {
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
    this.stop();
    const mySession = this.sessionId;
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.lang = settings.autoSwitchLanguage ? language : 'ko-KR';
    utterance.rate = Math.max(0.5, Math.min(2.5, settings.speechRate));
    utterance.volume = Math.max(0, Math.min(1, settings.volume));
    utterance.pitch = isFootnote && settings.distinctFootnoteTone
      ? Math.max(0.6, Math.min(1.5, settings.pitch * 0.92))
      : Math.max(0.6, Math.min(1.5, settings.pitch));

    const voice = this.pickVoice(language, settings);
    if (voice) utterance.voice = voice;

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
    window.speechSynthesis.speak(utterance);
  }
}

export const webSpeechClient = new WebSpeechTtsClient();
