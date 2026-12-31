export interface RecordedVoiceMemo {
  blob: Blob;
  mimeType: string;
  durationMs: number;
}

class VoiceMemoRecorder {
  private recorder: MediaRecorder | null = null;
  private stream: MediaStream | null = null;
  private chunks: Blob[] = [];
  private startMs = 0;
  private mimeType = 'audio/webm';

  isSupported(): boolean {
    return (
      typeof navigator !== 'undefined' &&
      typeof navigator.mediaDevices?.getUserMedia === 'function' &&
      typeof MediaRecorder !== 'undefined'
    );
  }

  async start(): Promise<void> {
    if (!this.isSupported()) {
      throw new Error('이 브라우저는 마이크 음성 메모 녹음을 지원하지 않습니다.');
    }
    this.cleanup();
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    this.stream = stream;

    const preferredTypes = [
      'audio/webm;codecs=opus',
      'audio/webm',
      'audio/mp4',
      'audio/ogg;codecs=opus',
    ];
    const picked = preferredTypes.find((t) => MediaRecorder.isTypeSupported(t)) ?? '';
    this.mimeType = picked || 'audio/webm';
    this.chunks = [];

    const rec = picked ? new MediaRecorder(stream, { mimeType: picked }) : new MediaRecorder(stream);
    rec.ondataavailable = (ev) => {
      if (ev.data && ev.data.size > 0) this.chunks.push(ev.data);
    };
    this.recorder = rec;
    this.startMs = Date.now();
    rec.start();
  }

  async stop(): Promise<RecordedVoiceMemo | null> {
    const rec = this.recorder;
    if (!rec) return null;

    return new Promise((resolve) => {
      rec.onstop = () => {
        const durationMs = Math.max(300, Date.now() - this.startMs);
        const type = rec.mimeType || this.mimeType || 'audio/webm';
        const blob = new Blob(this.chunks, { type });
        this.cleanup();
        if (blob.size > 0) {
          resolve({ blob, mimeType: type, durationMs });
        } else {
          resolve(null);
        }
      };
      try {
        rec.stop();
      } catch {
        this.cleanup();
        resolve(null);
      }
    });
  }

  cleanup(): void {
    if (this.stream) {
      for (const track of this.stream.getTracks()) track.stop();
      this.stream = null;
    }
    this.recorder = null;
    this.chunks = [];
  }
}

export const voiceMemoRecorder = new VoiceMemoRecorder();
