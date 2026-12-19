import React, { useEffect, useState } from 'react';
import { X } from 'lucide-react';
import { useReaderStore } from '../store/useReaderStore';
import {
  FOOTNOTE_MODE_LABELS,
  TABLE_MATH_MODE_LABELS,
  type FootnoteMode,
  type TableMathMode,
} from '../types/document';
import { webSpeechClient, type WebVoiceOption } from '../tts/webSpeechClient';

export const SettingsModal: React.FC = () => {
  const {
    settingsOpen,
    setSettingsOpen,
    ttsSettings,
    filterConfig,
    setFootnoteMode,
    toggleFilterOption,
    setTableMathMode,
    updateTtsSettings,
  } = useReaderStore();

  const [voices, setVoices] = useState<WebVoiceOption[]>([]);

  useEffect(() => {
    if (!settingsOpen) return;
    const load = () => setVoices(webSpeechClient.getVoices());
    load();
    if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
      window.speechSynthesis.onvoiceschanged = load;
    }
    return () => {
      if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
        window.speechSynthesis.onvoiceschanged = null;
      }
    };
  }, [settingsOpen]);

  if (!settingsOpen) return null;

  const koVoices = voices.filter((v) => v.lang.toLowerCase().startsWith('ko'));
  const enVoices = voices.filter((v) => v.lang.toLowerCase().startsWith('en'));

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4 backdrop-blur-[2px]"
      onClick={() => setSettingsOpen(false)}
    >
      <div
        className="geulsum-scroll max-h-[88vh] w-full max-w-lg overflow-y-auto rounded-2xl border p-6 shadow-2xl"
        style={{ background: 'var(--surface)', borderColor: 'var(--border)', color: 'var(--ink)' }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-5 flex items-center justify-between">
          <h2 className="text-lg font-extrabold">낭독 · 스마트 필터 설정</h2>
          <button
            type="button"
            onClick={() => setSettingsOpen(false)}
            className="rounded-lg p-1.5 hover:opacity-75"
            aria-label="설정 닫기"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <section className="mb-6">
          <h3 className="mb-2 text-xs font-bold uppercase tracking-wider" style={{ color: 'var(--muted)' }}>
            각주 읽기 모드
          </h3>
          <div className="grid grid-cols-3 gap-2">
            {(['INLINE_READ', 'TAP_ONLY', 'SKIP'] as FootnoteMode[]).map((mode) => {
              const active = ttsSettings.footnoteMode === mode;
              return (
                <button
                  key={mode}
                  type="button"
                  onClick={() => setFootnoteMode(mode)}
                  className="rounded-xl border px-3 py-2 text-xs font-bold transition"
                  style={{
                    background: active ? 'var(--accent)' : 'var(--surface-2)',
                    color: active ? '#fff' : 'var(--ink)',
                    borderColor: active ? 'var(--accent)' : 'var(--border)',
                  }}
                >
                  {FOOTNOTE_MODE_LABELS[mode].short}
                </button>
              );
            })}
          </div>
        </section>

        <section className="mb-6 space-y-2.5">
          <h3 className="mb-2 text-xs font-bold uppercase tracking-wider" style={{ color: 'var(--muted)' }}>
            스마트 학술 필터
          </h3>
          {[
            { key: 'stripHanjaInParentheses' as const, label: '괄호 속 한자·영문 병기 생략', desc: '예: 청취 학습(聽取學習) → 청취 학습' },
            { key: 'skipInlineCitations' as const, label: '내주 인용 자동 생략', desc: '예: (김민수, 2024: 12-15), [1, 2]' },
            { key: 'normalizeAcademicAbbr' as const, label: '학술 약어·URL 자연 발음', desc: '예: p. 42 → 42쪽, et al. → 등' },
            { key: 'stopAtReferences' as const, label: '참고문헌 구간 자동 정지', desc: '참고문헌/References 제목에서 멈춤' },
          ].map((item) => (
            <label
              key={item.key}
              className="flex cursor-pointer items-center justify-between gap-3 rounded-xl border px-3.5 py-2.5"
              style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}
            >
              <div>
                <div className="text-sm font-semibold">{item.label}</div>
                <div className="text-xs" style={{ color: 'var(--muted)' }}>{item.desc}</div>
              </div>
              <input
                type="checkbox"
                checked={filterConfig[item.key]}
                onChange={() => toggleFilterOption(item.key)}
                className="h-4 w-4 accent-indigo-700"
              />
            </label>
          ))}
        </section>

        <section className="mb-6">
          <h3 className="mb-2 text-xs font-bold uppercase tracking-wider" style={{ color: 'var(--muted)' }}>
            표 · 수식 처리
          </h3>
          <div className="grid grid-cols-3 gap-2">
            {(['READ_ALL', 'CAPTION_ONLY', 'SKIP_ALL'] as TableMathMode[]).map((mode) => {
              const active = filterConfig.tableMathMode === mode;
              return (
                <button
                  key={mode}
                  type="button"
                  onClick={() => setTableMathMode(mode)}
                  className="rounded-xl border px-3 py-2 text-xs font-bold transition"
                  style={{
                    background: active ? 'var(--accent)' : 'var(--surface-2)',
                    color: active ? '#fff' : 'var(--ink)',
                    borderColor: active ? 'var(--accent)' : 'var(--border)',
                  }}
                >
                  {TABLE_MATH_MODE_LABELS[mode]}
                </button>
              );
            })}
          </div>
        </section>

        <section className="space-y-3">
          <h3 className="text-xs font-bold uppercase tracking-wider" style={{ color: 'var(--muted)' }}>
            음성 (Web Speech API)
          </h3>
          <div>
            <label className="mb-1 block text-xs font-semibold">한국어 성우</label>
            <select
              value={ttsSettings.koreanVoiceName ?? ''}
              onChange={(e) => updateTtsSettings({ koreanVoiceName: e.target.value || null })}
              className="w-full rounded-xl border px-3 py-2 text-sm"
              style={{ borderColor: 'var(--border)', background: 'var(--bg)', color: 'var(--ink)' }}
            >
              <option value="">자동 선택 (권장)</option>
              {koVoices.map((v) => (
                <option key={v.name} value={v.name}>
                  {v.name} ({v.lang})
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="mb-1 block text-xs font-semibold">영어 성우</label>
            <select
              value={ttsSettings.englishVoiceName ?? ''}
              onChange={(e) => updateTtsSettings({ englishVoiceName: e.target.value || null })}
              className="w-full rounded-xl border px-3 py-2 text-sm"
              style={{ borderColor: 'var(--border)', background: 'var(--bg)', color: 'var(--ink)' }}
            >
              <option value="">자동 선택 (권장)</option>
              {enVoices.map((v) => (
                <option key={v.name} value={v.name}>
                  {v.name} ({v.lang})
                </option>
              ))}
            </select>
          </div>
          <p className="rounded-xl border px-3 py-2 text-xs leading-relaxed" style={{ borderColor: 'var(--border)', background: 'var(--surface-2)', color: 'var(--muted)' }}>
            <strong>Phase 1 안내:</strong> 현재는 설치 없이 바로 실행되는 브라우저 기본 음성(Web Speech API)으로 동작합니다. 다음 단계에서 Supertonic 2 (ONNX WebGPU/WASM 10성우 오프라인) 엔진이 추가됩니다.
          </p>
        </section>
      </div>
    </div>
  );
};
