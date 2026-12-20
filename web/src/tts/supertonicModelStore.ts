const HF_BASE_URL = 'https://huggingface.co/Supertone/supertonic-3/resolve/main';
const OPFS_ROOT_DIR = 'supertonic_v3';

export const REQUIRED_MODEL_FILES = [
  'onnx/tts.json',
  'onnx/unicode_indexer.json',
  'onnx/duration_predictor.onnx',
  'onnx/text_encoder.onnx',
  'onnx/vector_estimator.onnx',
  'onnx/vocoder.onnx',
  'voice_styles/F1.json',
  'voice_styles/F2.json',
  'voice_styles/F3.json',
  'voice_styles/F4.json',
  'voice_styles/F5.json',
  'voice_styles/M1.json',
  'voice_styles/M2.json',
  'voice_styles/M3.json',
  'voice_styles/M4.json',
  'voice_styles/M5.json',
] as const;

export interface SupertonicModelStatus {
  isInstalled: boolean;
  isDownloading: boolean;
  progress: number;
  statusText: string;
  installedSizeMb: number;
  errorMessage: string | null;
}

const TOTAL_ESTIMATED_BYTES = 380 * 1024 * 1024;

function isOpfsSupported(): boolean {
  return typeof navigator !== 'undefined' && typeof navigator.storage?.getDirectory === 'function';
}

async function getSubDir(relDir: string, create: boolean): Promise<FileSystemDirectoryHandle> {
  const root = await navigator.storage.getDirectory();
  let cur = await root.getDirectoryHandle(OPFS_ROOT_DIR, { create });
  for (const part of relDir.split('/').filter(Boolean)) {
    cur = await cur.getDirectoryHandle(part, { create });
  }
  return cur;
}

async function getFileHandle(relPath: string, create: boolean): Promise<FileSystemFileHandle> {
  const parts = relPath.split('/');
  const fileName = parts.pop()!;
  const dir = await getSubDir(parts.join('/'), create);
  return dir.getFileHandle(fileName, { create });
}

export class SupertonicModelStore {
  private abortController: AbortController | null = null;
  private readonly hfBaseUrl: string;
  private readonly opfsRootDir: string;
  private readonly estimatedBytes: number;
  private readonly estimatedMb: number;

  constructor(hfBaseUrl: string, opfsRootDir: string, estimatedMb: number) {
    this.hfBaseUrl = hfBaseUrl;
    this.opfsRootDir = opfsRootDir;
    this.estimatedMb = estimatedMb;
    this.estimatedBytes = estimatedMb * 1024 * 1024;
  }

  private async getSubDir(relDir: string, create: boolean): Promise<FileSystemDirectoryHandle> {
    const root = await navigator.storage.getDirectory();
    let cur = await root.getDirectoryHandle(this.opfsRootDir, { create });
    for (const part of relDir.split('/').filter(Boolean)) {
      cur = await cur.getDirectoryHandle(part, { create });
    }
    return cur;
  }

  private async getFileHandle(relPath: string, create: boolean): Promise<FileSystemFileHandle> {
    const parts = relPath.split('/');
    const fileName = parts.pop()!;
    const dir = await this.getSubDir(parts.join('/'), create);
    return dir.getFileHandle(fileName, { create });
  }

  async checkStatus(): Promise<SupertonicModelStatus> {
    if (!isOpfsSupported()) {
      return {
        isInstalled: false,
        isDownloading: false,
        progress: 0,
        statusText: '이 브라우저는 OPFS 오프라인 저장소를 지원하지 않습니다.',
        installedSizeMb: 0,
        errorMessage: null,
      };
    }

    let totalBytes = 0;
    let foundAll = true;
    try {
      for (const rel of REQUIRED_MODEL_FILES) {
        try {
          const handle = await this.getFileHandle(rel, false);
          const file = await handle.getFile();
          if (file.size <= 64) {
            foundAll = false;
          } else {
            totalBytes += file.size;
          }
        } catch {
          foundAll = false;
        }
      }
    } catch {
      foundAll = false;
    }

    const sizeMb = Math.round(totalBytes / (1024 * 1024));
    return {
      isInstalled: foundAll,
      isDownloading: false,
      progress: foundAll ? 1 : 0,
      statusText: foundAll
        ? `설치 완료 (${sizeMb}MB · 오프라인 10성우 사용 가능)`
        : `미설치 (약 ${this.estimatedMb}MB · 1회 다운로드 후 오프라인 사용)`,
      installedSizeMb: sizeMb,
      errorMessage: null,
    };
  }

  async readFileBytes(relPath: string): Promise<Uint8Array> {
    const handle = await this.getFileHandle(relPath, false);
    const file = await handle.getFile();
    return new Uint8Array(await file.arrayBuffer());
  }

  async readFileText(relPath: string): Promise<string> {
    const handle = await this.getFileHandle(relPath, false);
    const file = await handle.getFile();
    return file.text();
  }

  cancelDownload(): void {
    this.abortController?.abort();
    this.abortController = null;
  }

  async downloadAll(onProgress: (status: SupertonicModelStatus) => void): Promise<void> {
    if (!isOpfsSupported()) {
      throw new Error('이 브라우저는 OPFS 오프라인 저장소를 지원하지 않습니다.');
    }

    // Request persistent storage so browser won't auto-evict the 251MB model
    try {
      await navigator.storage.persist?.();
    } catch {
      // ignore if browser denies
    }

    const controller = new AbortController();
    this.abortController = controller;
    let downloadedSoFar = 0;

    onProgress({
      isInstalled: false,
      isDownloading: true,
      progress: 0,
      statusText: '모델 목록 확인 중...',
      installedSizeMb: 0,
      errorMessage: null,
    });

    try {
      for (let i = 0; i < REQUIRED_MODEL_FILES.length; i++) {
        const rel = REQUIRED_MODEL_FILES[i];
        if (controller.signal.aborted) throw new Error('다운로드가 취소되었습니다.');

        // Skip already-downloaded valid files
        try {
          const existingHandle = await this.getFileHandle(rel, false);
          const existingFile = await existingHandle.getFile();
          if (existingFile.size > 64) {
            downloadedSoFar += existingFile.size;
            onProgress({
              isInstalled: false,
              isDownloading: true,
              progress: Math.min(0.99, downloadedSoFar / this.estimatedBytes),
              statusText: `확인 완료 (${i + 1}/${REQUIRED_MODEL_FILES.length}): ${rel.split('/').pop()}`,
              installedSizeMb: Math.round(downloadedSoFar / (1024 * 1024)),
              errorMessage: null,
            });
            continue;
          }
        } catch {
          // proceed to download
        }

        const resp = await fetch(`${this.hfBaseUrl}/${rel}`, { signal: controller.signal });
        if (!resp.ok || !resp.body) {
          throw new Error(`다운로드 실패 (${resp.status}): ${rel}`);
        }

        const handle = await this.getFileHandle(rel, true);
        const writable = await handle.createWritable();
        const reader = resp.body.getReader();
        let lastEmit = 0;

        try {
          while (true) {
            const { done, value } = await reader.read();
            if (done) break;
            await writable.write(value);
            downloadedSoFar += value.byteLength;
            const now = Date.now();
            if (now - lastEmit >= 120) {
              lastEmit = now;
              const mb = (downloadedSoFar / (1024 * 1024)).toFixed(1);
              onProgress({
                isInstalled: false,
                isDownloading: true,
                progress: Math.min(0.99, downloadedSoFar / this.estimatedBytes),
                statusText: `${rel.split('/').pop()} (${mb} MB / ~${this.estimatedMb} MB)`,
                installedSizeMb: Math.round(downloadedSoFar / (1024 * 1024)),
                errorMessage: null,
              });
            }
          }
          await writable.close();
        } catch (err) {
          await writable.abort().catch(() => {});
          throw err;
        }
      }

      const finalStatus = await this.checkStatus();
      onProgress(finalStatus);
    } finally {
      if (this.abortController === controller) {
        this.abortController = null;
      }
    }
  }

  async importFromFiles(
    files: FileList | File[],
    onProgress: (status: SupertonicModelStatus) => void,
  ): Promise<void> {
    if (!isOpfsSupported()) {
      throw new Error('이 브라우저는 OPFS 오프라인 저장소를 지원하지 않습니다.');
    }

    const byName = new Map<string, File>();
    for (const file of Array.from(files)) {
      byName.set(file.name, file);
    }

    const matched: Array<{ rel: string; file: File }> = [];
    for (const rel of REQUIRED_MODEL_FILES) {
      const base = rel.split('/').pop()!;
      const file = byName.get(base);
      if (file && file.size > 64) {
        matched.push({ rel, file });
      }
    }

    if (matched.length === 0) {
      throw new Error('Supertonic 모델 파일(.onnx, .json)을 찾을 수 없습니다.');
    }

    try {
      await navigator.storage.persist?.();
    } catch {
      // ignore if browser denies
    }

    let copiedBytes = 0;
    for (let i = 0; i < matched.length; i++) {
      const { rel, file } = matched[i];
      onProgress({
        isInstalled: false,
        isDownloading: true,
        progress: Math.min(0.99, (i + 0.5) / matched.length),
        statusText: `파일 가져오는 중 (${i + 1}/${matched.length}): ${file.name}`,
        installedSizeMb: Math.round(copiedBytes / (1024 * 1024)),
        errorMessage: null,
      });

      const handle = await this.getFileHandle(rel, true);
      const writable = await handle.createWritable();
      try {
        await writable.write(file);
        await writable.close();
        copiedBytes += file.size;
      } catch (err) {
        await writable.abort().catch(() => {});
        throw err;
      }
    }

    const finalStatus = await this.checkStatus();
    if (!finalStatus.isInstalled) {
      const missingCount = REQUIRED_MODEL_FILES.length - matched.length;
      onProgress({
        ...finalStatus,
        errorMessage: `일부 파일만 가져왔습니다 (${matched.length}/${REQUIRED_MODEL_FILES.length}개). 누락된 ${missingCount}개 파일을 추가로 선택하거나 다운로드를 눌러 주세요.`,
      });
      return;
    }
    onProgress(finalStatus);
  }

  async deleteAll(): Promise<SupertonicModelStatus> {
    if (isOpfsSupported()) {
      try {
        const root = await navigator.storage.getDirectory();
        await root.removeEntry(this.opfsRootDir, { recursive: true });
      } catch {
        // already removed
      }
    }
    return this.checkStatus();
  }
}

export const supertonicModelStore = new SupertonicModelStore(
  'https://huggingface.co/Supertone/supertonic-3/resolve/main',
  'supertonic_v3',
  380,
);

export const supertonic2ModelStore = new SupertonicModelStore(
  'https://huggingface.co/Supertone/supertonic-2/resolve/main',
  'supertonic_v2',
  251,
);
