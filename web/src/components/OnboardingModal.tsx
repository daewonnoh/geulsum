import React from 'react';
import { BookOpen, Headphones, Keyboard, Sparkles, X } from 'lucide-react';
import { useReaderStore } from '../store/useReaderStore';

export const OnboardingModal: React.FC = () => {
  const { onboardingOpen, completeOnboarding } = useReaderStore();

  if (!onboardingOpen) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-[2px]"
      onClick={completeOnboarding}
    >
      <div
        className="w-full max-w-md rounded-2xl border p-6 shadow-2xl"
        style={{ background: 'var(--surface)', borderColor: 'var(--border)', color: 'var(--ink)' }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-4 flex items-center justify-between">
          <div className="flex items-center gap-2">
            <img src="./icon.png" alt="글숨" className="h-8 w-8 rounded-lg border" style={{ borderColor: 'var(--border)' }} />
            <div>
              <h2 className="text-base font-extrabold">글숨 Web에 오신 것을 환영합니다</h2>
              <p className="text-[11px]" style={{ color: 'var(--muted)' }}>
                논문과 책을 소리 내어 읽습니다
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={completeOnboarding}
            className="rounded-lg p-1 hover:opacity-75"
            aria-label="닫기"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="space-y-2.5 text-xs">
          <div className="flex gap-3 rounded-xl border p-3" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
            <BookOpen className="mt-0.5 h-4 w-4 shrink-0" style={{ color: 'var(--accent)' }} />
            <div>
              <div className="font-bold">6종 문서 드래그 앤 드롭</div>
              <div className="mt-0.5" style={{ color: 'var(--muted)' }}>
                PDF, DOCX, HWPX, EPUB, Markdown, TXT 파일을 화면에 끌어다 놓으면 2단 논문도 순서대로 읽습니다.
              </div>
            </div>
          </div>

          <div className="flex gap-3 rounded-xl border p-3" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
            <Sparkles className="mt-0.5 h-4 w-4 shrink-0" style={{ color: 'var(--accent)' }} />
            <div>
              <div className="font-bold">문장 우클릭 · 형광펜 · 음성 메모 · AI 질문</div>
              <div className="mt-0.5" style={{ color: 'var(--muted)' }}>
                원하는 문장을 우클릭하면 4색 형광펜, 메모, AI 질문 팝업이 열리며, 하단 마이크 버튼으로 음성 메모도 남길 수 있습니다.
              </div>
            </div>
          </div>

          <div className="flex gap-3 rounded-xl border p-3" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
            <Headphones className="mt-0.5 h-4 w-4 shrink-0" style={{ color: 'var(--accent)' }} />
            <div>
              <div className="font-bold">오프라인 고음질 Supertonic 3 / 2</div>
              <div className="mt-0.5" style={{ color: 'var(--muted)' }}>
                설정에서 Supertonic 오프라인 모델을 받으면 인터넷 없이도 자연스러운 10명 성우로 낭독하고 WAV 파일로 저장할 수 있습니다.
              </div>
            </div>
          </div>

          <div className="flex gap-3 rounded-xl border p-3" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
            <Keyboard className="mt-0.5 h-4 w-4 shrink-0" style={{ color: 'var(--accent)' }} />
            <div>
              <div className="font-bold">키보드 단축키</div>
              <div className="mt-0.5" style={{ color: 'var(--muted)' }}>
                <code>Space</code> 재생/일시정지 · <code>←/→</code> 이전/다음 문장 · <code>↑/↓</code> 이전/다음 문단 · <code>Ctrl+K</code> 본문 검색
              </div>
            </div>
          </div>
        </div>

        <button
          type="button"
          onClick={completeOnboarding}
          className="mt-5 w-full rounded-xl py-2.5 text-sm font-bold text-white transition hover:opacity-90"
          style={{ background: 'var(--accent)' }}
        >
          바로 시작하기
        </button>
      </div>
    </div>
  );
};
