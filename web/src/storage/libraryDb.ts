import type { AnnotationItem, CropMargins, ParsedDocument, ReadingLogEntry } from '../types/document';
import { DEFAULT_CROP_MARGINS } from '../types/document';

const DB_NAME = 'geulsum_web_db';
const DB_VERSION = 3;
const STORE_DOCS = 'documents';
const STORE_POS = 'positions';
const STORE_ANNOTS = 'annotations';
const STORE_CROPS = 'crops';
const STORE_LOGS = 'reading_logs';

export interface ReadingPositionRecord {
  docId: string;
  segmentIndex: number;
  totalSegments: number;
  updatedAt: number;
}

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error('IndexedDB not available'));
      return;
    }
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_DOCS)) {
        db.createObjectStore(STORE_DOCS, { keyPath: 'id' });
      }
      if (!db.objectStoreNames.contains(STORE_POS)) {
        db.createObjectStore(STORE_POS, { keyPath: 'docId' });
      }
      if (!db.objectStoreNames.contains(STORE_ANNOTS)) {
        const s = db.createObjectStore(STORE_ANNOTS, { keyPath: 'id' });
        s.createIndex('by_doc', 'documentId', { unique: false });
      }
      if (!db.objectStoreNames.contains(STORE_CROPS)) {
        db.createObjectStore(STORE_CROPS, { keyPath: 'docId' });
      }
      if (!db.objectStoreNames.contains(STORE_LOGS)) {
        const logs = db.createObjectStore(STORE_LOGS, { keyPath: 'id' });
        logs.createIndex('by_date', 'dateKey', { unique: false });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function saveDocumentToDb(doc: ParsedDocument): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_DOCS, 'readwrite');
      tx.objectStore(STORE_DOCS).put(doc);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch {
    // ignore storage errors
  }
}

export async function loadAllDocumentsFromDb(): Promise<ParsedDocument[]> {
  try {
    const db = await openDb();
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_DOCS, 'readonly');
      const req = tx.objectStore(STORE_DOCS).getAll();
      req.onsuccess = () => resolve((req.result as ParsedDocument[]) ?? []);
      req.onerror = () => reject(req.error);
    });
  } catch {
    return [];
  }
}

export async function deleteDocumentFromDb(docId: string): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction([STORE_DOCS, STORE_POS], 'readwrite');
      tx.objectStore(STORE_DOCS).delete(docId);
      tx.objectStore(STORE_POS).delete(docId);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch {
    // ignore
  }
}

export async function saveReadingPosition(
  docId: string,
  segmentIndex: number,
  totalSegments = 0,
): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_POS, 'readwrite');
      tx.objectStore(STORE_POS).put({ docId, segmentIndex, totalSegments, updatedAt: Date.now() });
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch {
    // ignore
  }
}

export async function loadReadingPosition(docId: string): Promise<number> {
  try {
    const db = await openDb();
    return await new Promise((resolve) => {
      const tx = db.transaction(STORE_POS, 'readonly');
      const req = tx.objectStore(STORE_POS).get(docId);
      req.onsuccess = () => resolve(typeof req.result?.segmentIndex === 'number' ? req.result.segmentIndex : 0);
      req.onerror = () => resolve(0);
    });
  } catch {
    return 0;
  }
}

export async function loadAllReadingPositions(): Promise<Record<string, ReadingPositionRecord>> {
  try {
    const db = await openDb();
    const list = await new Promise<ReadingPositionRecord[]>((resolve) => {
      const tx = db.transaction(STORE_POS, 'readonly');
      const req = tx.objectStore(STORE_POS).getAll();
      req.onsuccess = () => resolve((req.result as ReadingPositionRecord[]) ?? []);
      req.onerror = () => resolve([]);
    });
    const map: Record<string, ReadingPositionRecord> = {};
    for (const rec of list) {
      if (rec?.docId) map[rec.docId] = rec;
    }
    return map;
  } catch {
    return {};
  }
}

export async function saveCropMargins(docId: string, margins: CropMargins): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_CROPS, 'readwrite');
      tx.objectStore(STORE_CROPS).put({ docId, ...margins });
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch {
    // ignore
  }
}

export async function loadCropMargins(docId: string): Promise<CropMargins> {
  try {
    const db = await openDb();
    return await new Promise((resolve) => {
      const tx = db.transaction(STORE_CROPS, 'readonly');
      const req = tx.objectStore(STORE_CROPS).get(docId);
      req.onsuccess = () => {
        const r = req.result;
        if (r && typeof r.left === 'number') {
          resolve({ left: r.left, top: r.top, right: r.right, bottom: r.bottom });
        } else {
          resolve({ ...DEFAULT_CROP_MARGINS });
        }
      };
      req.onerror = () => resolve({ ...DEFAULT_CROP_MARGINS });
    });
  } catch {
    return { ...DEFAULT_CROP_MARGINS };
  }
}

export async function saveAnnotationToDb(item: AnnotationItem): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_ANNOTS, 'readwrite');
      tx.objectStore(STORE_ANNOTS).put(item);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch {
    // ignore
  }
}

export async function deleteAnnotationFromDb(id: string): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_ANNOTS, 'readwrite');
      tx.objectStore(STORE_ANNOTS).delete(id);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch {
    // ignore
  }
}

export async function loadAnnotationsForDoc(docId: string): Promise<AnnotationItem[]> {
  try {
    const db = await openDb();
    return await new Promise((resolve) => {
      const tx = db.transaction(STORE_ANNOTS, 'readonly');
      const req = tx.objectStore(STORE_ANNOTS).index('by_doc').getAll(docId);
      req.onsuccess = () => resolve((req.result as AnnotationItem[]) ?? []);
      req.onerror = () => resolve([]);
    });
  } catch {
    return [];
  }
}

export async function saveReadingLogEntry(entry: ReadingLogEntry): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_LOGS, 'readwrite');
      tx.objectStore(STORE_LOGS).put(entry);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch {
    // ignore
  }
}

export async function loadAllReadingLogs(): Promise<ReadingLogEntry[]> {
  try {
    const db = await openDb();
    return await new Promise((resolve) => {
      const tx = db.transaction(STORE_LOGS, 'readonly');
      const req = tx.objectStore(STORE_LOGS).getAll();
      req.onsuccess = () => resolve((req.result as ReadingLogEntry[]) ?? []);
      req.onerror = () => resolve([]);
    });
  } catch {
    return [];
  }
}
