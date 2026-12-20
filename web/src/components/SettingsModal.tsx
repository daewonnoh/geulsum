import React, { useEffect, useRef, useState } from 'react';
import { Download, FolderOpen, Loader2, Trash2, X } from 'lucide-react';
import { useReaderStore } from '../store/useReaderStore';
import {
  FOOTNOTE_MODE_LABELS,
  SUPERTONIC_VOICES,
  TABLE_MATH_MODE_LABELS,
  TTS_ENGINE_LABELS,
  type FootnoteMode,
  type TableMathMode,
  type TtsEngineId,
} from '../types/document';
import { webSpeechClient, type WebVoiceOption } from '../tts/webSpeechClient';

export const SettingsModal: React.FC = () => {
  const {
    settingsOpen,
    setSettingsOpen,
    ttsSettings,
    filterConfig,
    supertonicStatus,
    setFootnoteMode,
    toggleFilterOption,
    setTableMathMode,
    addPronunciationRule,
    deletePronunciationRule,
    previewVoice,
    updateTtsSettings,
    refreshSupertonicStatus,
    downloadSupertonicModel,
    importSupertonicFiles,
    cancelSupertonicDownload,
    deleteSupertonicModel,
  } = useReaderStore();

  const modelFileInputRef = useRef<HTMLInputElement | null>(null);
  const isAndroidBrowser = typeof navigator !== 'undefined' && /android/i.test(navigator.userAgent);

  const [voices, setVoices] = useState<WebVoiceOption[]>([]);
  const [rulePattern, setRulePattern] = useState('');
  const [ruleReplacement, setRuleReplacement] = useState('');
  const [ruleIsRegex, setRuleIsRegex] = useState(false);

  useEffect(() => {
    if (!settingsOpen) return;
    void refreshSupertonicStatus();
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
  }, [settingsOpen, refreshSupertonicStatus]);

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
          <h2 className="text-lg font-extrabold">낭독 · 음성 엔진 · 필터 설정</h2>
          <button
            type="button"
            onClick={() => setSettingsOpen(false)}
            className="rounded-lg p-1.5 hover:opacity-75"
            aria-label="설정 닫기"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {/* TTS Engine Selector */}
        <section className="mb-6 space-y-2">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-bold uppercase tracking-wider" style={{ color: 'var(--muted)' }}>
              음성 합성 엔진
            </h3>
            <button
              type="button"
              onClick={previewVoice}
              className="rounded-full border px-2.5 py-1 text-[11px] font-bold transition hover:opacity-80"
              style={{ borderColor: 'var(--accent)', color: 'var(--accent)', background: 'var(--footnote-bg)' }}
            >
              미리 듣기 ▶
            </button>
          </div>
          <select
            value={ttsSettings.engineId}
            onChange={(e) => {
              updateTtsSettings({ engineId: e.target.value as TtsEngineId });
              void refreshSupertonicStatus();
            }}
            className="w-full rounded-xl border px-3 py-2.5 text-sm font-semibold"
            style={{ borderColor: 'var(--border)', background: 'var(--bg)', color: 'var(--ink)' }}
          >
            {(Object.keys(TTS_ENGINE_LABELS) as TtsEngineId[]).map((id) => (
              <option key={id} value={id}>
                {TTS_ENGINE_LABELS[id].label} — {TTS_ENGINE_LABELS[id].desc}
              </option>
            ))}
          </select>

          {/* Engine-specific controls */}
          {ttsSettings.engineId === 'web-speech' && (
            <div className="mt-3 grid grid-cols-1 gap-2.5 sm:grid-cols-2">
              <div>
                <label className="mb-1 block text-xs font-semibold">한국어 성우</label>
                <select
                  value={ttsSettings.koreanVoiceName ?? ''}
                  onChange={(e) => updateTtsSettings({ koreanVoiceName: e.target.value || null })}
                  className="w-full rounded-xl border px-2.5 py-2 text-xs"
                  style={{ borderColor: 'var(--border)', background: 'var(--bg)', color: 'var(--ink)' }}
                >
                  <option value="">자동 선택 (최적 성우)</option>
                  {koVoices.map((v) => (
                    <option key={v.name} value={v.name}>
                      {v.name}
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold">영어 성우</label>
                <select
                  value={ttsSettings.englishVoiceName ?? ''}
                  onChange={(e) => updateTtsSettings({ englishVoiceName: e.target.value || null })}
                  className="w-full rounded-xl border px-2.5 py-2 text-xs"
                  style={{ borderColor: 'var(--border)', background: 'var(--bg)', color: 'var(--ink)' }}
                >
                  <option value="">자동 선택 (최적 성우)</option>
                  {enVoices.map((v) => (
                    <option key={v.name} value={v.name}>
                      {v.name}
                    </option>
                  ))}
                </select>
              </div>
            </div>
          )}

          {(ttsSettings.engineId === 'supertonic' || ttsSettings.engineId === 'supertonic-2') && (
            <div
              className="mt-3 space-y-3 rounded-xl border p-3.5"
              style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}
            >
              <div className="flex items-center justify-between gap-2">
                <div className="min-w-0">
                  <div className="text-xs font-bold">
                    {ttsSettings.engineId === 'supertonic-2' ? 'Supertonic 2 경량 오프라인 모델' : 'Supertonic 3 오프라인 모델'}
                  </div>
                  <div className="truncate text-[11px]" style={{ color: 'var(--muted)' }}>
                    {supertonicStatus.statusText}
                  </div>
                </div>
                {supertonicStatus.isDownloading ? (
                  <button
                    type="button"
                    onClick={cancelSupertonicDownload}
                    className="shrink-0 rounded-lg border px-2.5 py-1.5 text-xs font-bold"
                    style={{ borderColor: 'var(--border)', background: 'var(--surface)' }}
                  >
                    취소
                  </button>
                ) : supertonicStatus.isInstalled ? (
                  <button
                    type="button"
                    onClick={() => void deleteSupertonicModel()}
                    className="inline-flex shrink-0 items-center gap-1 rounded-lg border px-2.5 py-1.5 text-xs font-bold text-red-600"
                    style={{ borderColor: 'var(--border)', background: 'var(--surface)' }}
                  >
                    <Trash2 className="h-3.5 w-3.5" /> 삭제
                  </button>
                ) : (
                  <div className="flex shrink-0 items-center gap-1.5">
                    <input
                      ref={modelFileInputRef}
                      type="file"
                      multiple
                      accept=".onnx,.json"
                      className="hidden"
                      onChange={(e) => {
                        if (e.target.files && e.target.files.length > 0) {
                          void importSupertonicFiles(e.target.files);
                        }
                        e.target.value = '';
                      }}
                    />
                    <button
                      type="button"
                      onClick={() => modelFileInputRef.current?.click()}
                      className="inline-flex shrink-0 items-center gap-1 rounded-lg border px-2.5 py-1.5 text-xs font-bold"
                      style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                      title="기기에 저장된 모델 파일(.onnx, .json) 16개를 선택해 재다운로드 없이 등록합니다."
                    >
                      <FolderOpen className="h-3.5 w-3.5" /> 파일 가져오기
                    </button>
                    <button
                      type="button"
                      onClick={() => void downloadSupertonicModel()}
                      className="inline-flex shrink-0 items-center gap-1 rounded-lg px-3 py-1.5 text-xs font-bold text-white"
                      style={{ background: 'var(--accent)' }}
                    >
                      <Download className="h-3.5 w-3.5" /> 다운로드
                    </button>
                  </div>
                )}
              </div>

              {isAndroidBrowser && !supertonicStatus.isInstalled && (
                <div
                  className="rounded-lg border px-2.5 py-2 text-[11px] leading-relaxed"
                  style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--muted)' }}
                >
                  안내: Android 앱 내부 모델은 보안상 브라우저에 보이지 않습니다. 웹에서 가져오려면 먼저 글숨 앱 설정의 <b>「Download로 내보내기」</b>를 누른 뒤, 위 <b>「파일 가져오기」</b>에서 <code>Download/Geulsum/{ttsSettings.engineId === 'supertonic-2' ? 'supertonic_v2' : 'supertonic_v3'}</code> 폴더의 파일 16개를 선택해 주세요.
                </div>
              )}

              {supertonicStatus.isDownloading && (
                <div className="space-y-1">
                  <div className="h-2 w-full overflow-hidden rounded-full" style={{ background: 'var(--surface-2)' }}>
                    <div
                      className="h-full transition-all duration-150"
                      style={{ width: `${Math.round(supertonicStatus.progress * 100)}%`, background: 'var(--accent)' }}
                    />
                  </div>
                  <div className="flex items-center gap-1.5 text-[11px]" style={{ color: 'var(--muted)' }}>
                    <Loader2 className="h-3 w-3 animate-spin" />
                    <span>{Math.round(supertonicStatus.progress * 100)}% 완료</span>
                  </div>
                </div>
              )}

              {supertonicStatus.errorMessage && (
                <div className="text-xs text-red-600">{supertonicStatus.errorMessage}</div>
              )}

              <div className="grid grid-cols-2 gap-2.5">
                <div>
                  <label className="mb-1 block text-xs font-semibold">한국어 성우</label>
                  <select
                    value={ttsSettings.supertonicKoVoice}
                    onChange={(e) => updateTtsSettings({ supertonicKoVoice: e.target.value })}
                    className="w-full rounded-lg border px-2 py-1.5 text-xs"
                    style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                  >
                    {SUPERTONIC_VOICES.map((v) => (
                      <option key={v.id} value={v.id}>{v.label}</option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="mb-1 block text-xs font-semibold">영어 성우</label>
                  <select
                    value={ttsSettings.supertonicEnVoice}
                    onChange={(e) => updateTtsSettings({ supertonicEnVoice: e.target.value })}
                    className="w-full rounded-lg border px-2 py-1.5 text-xs"
                    style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                  >
                    {SUPERTONIC_VOICES.map((v) => (
                      <option key={v.id} value={v.id}>{v.label}</option>
                    ))}
                  </select>
                </div>
              </div>
            </div>
          )}

          {ttsSettings.engineId === 'google-cloud' && (
            <div className="mt-3 space-y-2 rounded-xl border p-3.5" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
              <label className="block text-xs font-semibold">Google Cloud TTS API Key</label>
              <input
                type="password"
                value={ttsSettings.googleCloudApiKey}
                onChange={(e) => updateTtsSettings({ googleCloudApiKey: e.target.value })}
                placeholder="AIza..."
                className="w-full rounded-lg border px-3 py-2 text-xs"
                style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
              />
              <p className="text-[11px]" style={{ color: 'var(--muted)' }}>
                API 키는 현재 브라우저 로컬 저장소에만 보관되며 외부 서버로 전송되지 않습니다.
              </p>
            </div>
          )}

          {ttsSettings.engineId === 'azure-speech' && (
            <div className="mt-3 space-y-2 rounded-xl border p-3.5" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
              <div className="grid grid-cols-3 gap-2">
                <div className="col-span-2">
                  <label className="mb-1 block text-xs font-semibold">Azure Speech Key</label>
                  <input
                    type="password"
                    value={ttsSettings.azureSpeechKey}
                    onChange={(e) => updateTtsSettings({ azureSpeechKey: e.target.value })}
                    placeholder="구독 키 입력"
                    className="w-full rounded-lg border px-3 py-2 text-xs"
                    style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                  />
                </div>
                <div>
                  <label className="mb-1 block text-xs font-semibold">리전</label>
                  <input
                    type="text"
                    value={ttsSettings.azureSpeechRegion}
                    onChange={(e) => updateTtsSettings({ azureSpeechRegion: e.target.value })}
                    placeholder="koreacentral"
                    className="w-full rounded-lg border px-2.5 py-2 text-xs"
                    style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                  />
                </div>
              </div>
            </div>
          )}

          {ttsSettings.engineId === 'custom-openai' && (
            <div className="mt-3 space-y-2 rounded-xl border p-3.5" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
              <input
                type="text"
                value={ttsSettings.customTtsBaseUrl}
                onChange={(e) => updateTtsSettings({ customTtsBaseUrl: e.target.value })}
                placeholder="서버 URL (예: http://localhost:8880/v1)"
                className="w-full rounded-lg border px-3 py-2 text-xs"
                style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
              />
              <div className="grid grid-cols-2 gap-2">
                <input
                  type="text"
                  value={ttsSettings.customTtsModel}
                  onChange={(e) => updateTtsSettings({ customTtsModel: e.target.value })}
                  placeholder="모델 (tts-1)"
                  className="w-full rounded-lg border px-3 py-2 text-xs"
                  style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                />
                <input
                  type="text"
                  value={ttsSettings.customTtsVoice}
                  onChange={(e) => updateTtsSettings({ customTtsVoice: e.target.value })}
                  placeholder="음성 (alloy)"
                  className="w-full rounded-lg border px-3 py-2 text-xs"
                  style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
                />
              </div>
              <input
                type="password"
                value={ttsSettings.customTtsApiKey}
                onChange={(e) => updateTtsSettings({ customTtsApiKey: e.target.value })}
                placeholder="API Key (선택)"
                className="w-full rounded-lg border px-3 py-2 text-xs"
                style={{ borderColor: 'var(--border)', background: 'var(--surface)', color: 'var(--ink)' }}
              />
            </div>
          )}
        </section>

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

        <section>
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
        <section className="mt-6 space-y-2.5">
          <h3 className="text-xs font-bold uppercase tracking-wider" style={{ color: 'var(--muted)' }}>
            사용자 발음 사전
          </h3>
          <div className="flex flex-wrap gap-2">
            <input
              type="text"
              value={rulePattern}
              onChange={(e) => setRulePattern(e.target.value)}
              placeholder="원본 단어 (예: LLM)"
              className="min-w-[120px] flex-1 rounded-lg border px-2.5 py-1.5 text-xs"
              style={{ borderColor: 'var(--border)', background: 'var(--bg)', color: 'var(--ink)' }}
            />
            <input
              type="text"
              value={ruleReplacement}
              onChange={(e) => setRuleReplacement(e.target.value)}
              placeholder="읽을 발음 (예: 엘엘엠)"
              className="min-w-[120px] flex-1 rounded-lg border px-2.5 py-1.5 text-xs"
              style={{ borderColor: 'var(--border)', background: 'var(--bg)', color: 'var(--ink)' }}
            />
            <button
              type="button"
              onClick={() => {
                if (!rulePattern.trim()) return;
                addPronunciationRule(rulePattern, ruleReplacement, ruleIsRegex);
                setRulePattern('');
                setRuleReplacement('');
              }}
              className="rounded-lg px-3 py-1.5 text-xs font-bold text-white"
              style={{ background: 'var(--accent)' }}
            >
              추가
            </button>
          </div>
          <label className="inline-flex cursor-pointer items-center gap-1.5 text-[11px]" style={{ color: 'var(--muted)' }}>
            <input
              type="checkbox"
              checked={ruleIsRegex}
              onChange={(e) => setRuleIsRegex(e.target.checked)}
              className="h-3.5 w-3.5 accent-indigo-700"
            />
            정규식(Regex)으로 등록
          </label>
          {filterConfig.pronunciationRules.length > 0 && (
            <ul className="space-y-1.5 pt-1">
              {filterConfig.pronunciationRules.map((rule) => (
                <li
                  key={rule.id}
                  className="flex items-center justify-between rounded-lg border px-3 py-1.5 text-xs"
                  style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}
                >
                  <span>
                    <strong>{rule.pattern}</strong> → {rule.replacement || '(생략)'}
                    {rule.isRegex && <span className="ml-1.5 opacity-60">[Regex]</span>}
                  </span>
                  <button
                    type="button"
                    onClick={() => deletePronunciationRule(rule.id)}
                    className="text-red-500 hover:opacity-75"
                    aria-label="규칙 삭제"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                </li>
              ))}
            </ul>
          )}
        </section>
        <div className="mt-6 border-t pt-3 text-center text-[11px]" style={{ borderColor: 'var(--border)', color: 'var(--muted)' }}>
          글숨 Web v{__APP_VERSION__}
        </div>
      </div>
    </div>
  );
};
