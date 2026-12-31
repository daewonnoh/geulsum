import type { SpeechLanguage, TtsSettings } from '../types/document';

function escapeXml(str: string): string {
  return str
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');
}

function base64ToBlob(base64: string, mimeType: string): Blob {
  const bin = atob(base64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return new Blob([bytes], { type: mimeType });
}

class CloudByokTtsClient {
  private cache = new Map<string, Blob>();

  async synthesize(
    text: string,
    language: SpeechLanguage,
    isFootnote: boolean,
    settings: TtsSettings,
  ): Promise<Blob> {
    const cleanText = text.trim();
    const rate = Math.max(0.5, Math.min(2.5, settings.speechRate));
    const pitch = isFootnote && settings.distinctFootnoteTone
      ? Math.max(0.6, Math.min(1.5, settings.pitch * 0.92))
      : Math.max(0.6, Math.min(1.5, settings.pitch));

    const voiceName =
      settings.engineId === 'google-cloud'
        ? (language === 'en-US' ? settings.googleCloudEnVoice : settings.googleCloudKoVoice)
        : settings.engineId === 'azure-speech'
          ? (language === 'en-US' ? settings.azureEnVoice : settings.azureKoVoice)
          : settings.customTtsVoice;
    const cacheKey = `${settings.engineId}|${voiceName}|${language}|${rate.toFixed(2)}|${pitch.toFixed(2)}|${cleanText}`;
    const cached = this.cache.get(cacheKey);
    if (cached) return cached;

    let blob: Blob;
    if (settings.engineId === 'google-cloud') {
      blob = await this.synthesizeGoogleCloud(
        cleanText,
        language,
        voiceName || (language === 'en-US' ? 'en-US-Neural2-F' : 'ko-KR-Neural2-A'),
        rate,
        pitch,
        settings.googleCloudApiKey.trim(),
      );
    } else if (settings.engineId === 'azure-speech') {
      blob = await this.synthesizeAzureSpeech(
        cleanText,
        language,
        voiceName || (language === 'en-US' ? 'en-US-AriaNeural' : 'ko-KR-SunHiNeural'),
        rate,
        pitch,
        settings.azureSpeechKey.trim(),
        settings.azureSpeechRegion.trim() || 'koreacentral',
      );
    } else if (settings.engineId === 'custom-openai') {
      blob = await this.synthesizeCustomOpenAi(cleanText, rate, settings);
    } else {
      throw new Error(`지원하지 않는 클라우드 엔진입니다: ${settings.engineId}`);
    }

    if (this.cache.size >= 80) {
      const oldest = this.cache.keys().next().value;
      if (oldest) this.cache.delete(oldest);
    }
    this.cache.set(cacheKey, blob);
    return blob;
  }

  private async synthesizeGoogleCloud(
    text: string,
    language: SpeechLanguage,
    voiceName: string,
    rate: number,
    pitch: number,
    apiKey: string,
  ): Promise<Blob> {
    if (!apiKey) throw new Error('설정에서 Google Cloud TTS API 키를 입력해 주세요.');
    const semitones = (pitch - 1.0) * 12;
    const resp = await fetch(
      `https://texttospeech.googleapis.com/v1/text:synthesize?key=${encodeURIComponent(apiKey)}`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          input: { text },
          voice: { languageCode: language, name: voiceName },
          audioConfig: { audioEncoding: 'MP3', speakingRate: rate, pitch: semitones },
        }),
      },
    );
    if (!resp.ok) throw new Error(`Google Cloud TTS 오류 (${resp.status})`);
    const json = await resp.json();
    if (!json.audioContent) throw new Error('Google Cloud TTS 응답에 오디오가 없습니다.');
    return base64ToBlob(json.audioContent, 'audio/mpeg');
  }

  private async synthesizeAzureSpeech(
    text: string,
    language: SpeechLanguage,
    voiceName: string,
    rate: number,
    pitch: number,
    apiKey: string,
    region: string,
  ): Promise<Blob> {
    if (!apiKey) throw new Error('설정에서 Azure AI Speech 키를 입력해 주세요.');
    const ratePct = `${rate >= 1 ? '+' : ''}${Math.round((rate - 1) * 100)}%`;
    const pitchPct = `${pitch >= 1 ? '+' : ''}${Math.round((pitch - 1) * 50)}%`;
    const ssml = `<speak version="1.0" xml:lang="${language}"><voice name="${voiceName}"><prosody rate="${ratePct}" pitch="${pitchPct}">${escapeXml(text)}</prosody></voice></speak>`;
    const resp = await fetch(`https://${region}.tts.speech.microsoft.com/cognitiveservices/v1`, {
      method: 'POST',
      headers: {
        'Ocp-Apim-Subscription-Key': apiKey,
        'Content-Type': 'application/ssml+xml',
        'X-Microsoft-OutputFormat': 'audio-24khz-48kbitrate-mono-mp3',
      },
      body: ssml,
    });
    if (!resp.ok) throw new Error(`Azure AI Speech 오류 (${resp.status})`);
    return resp.blob();
  }

  private async synthesizeCustomOpenAi(text: string, rate: number, settings: TtsSettings): Promise<Blob> {
    const baseUrl = settings.customTtsBaseUrl.trim().replace(/\/+$/, '');
    if (!baseUrl) throw new Error('설정에서 커스텀 TTS 서버 URL을 입력해 주세요.');
    const endpoint = baseUrl.endsWith('/audio/speech') ? baseUrl : `${baseUrl}/audio/speech`;
    const headers: Record<string, string> = { 'Content-Type': 'application/json' };
    if (settings.customTtsApiKey.trim()) {
      headers.Authorization = `Bearer ${settings.customTtsApiKey.trim()}`;
    }
    const resp = await fetch(endpoint, {
      method: 'POST',
      headers,
      body: JSON.stringify({
        model: settings.customTtsModel.trim() || 'tts-1',
        voice: settings.customTtsVoice.trim() || 'alloy',
        input: text,
        speed: rate,
        response_format: 'mp3',
      }),
    });
    if (!resp.ok) throw new Error(`커스텀 TTS 서버 오류 (${resp.status})`);
    return resp.blob();
  }
}

export const cloudByokClient = new CloudByokTtsClient();
