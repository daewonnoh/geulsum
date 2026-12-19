import { describe, expect, it } from 'vitest';
import { detectLanguage, processForSpeech, isTableOrFigureCaption } from '../smartFilter';
import { buildSpeechQueue, splitSentences } from '../speechQueue';
import { createSamplePaper } from '../samplePaper';
import { DEFAULT_SMART_FILTER } from '../../types/document';

describe('smartFilter', () => {
  it('strips hanja and English parentheticals in Korean text', () => {
    const out = processForSpeech(
      '멀티모달 청취 학습(聽取學習)과 이중 부호화 이론(Dual Coding Theory)을 살펴본다.',
      DEFAULT_SMART_FILTER,
    );
    expect(out).not.toContain('聽取學習');
    expect(out).not.toContain('Dual Coding Theory');
  });

  it('strips inline author-year and bracket citations', () => {
    const out = processForSpeech(
      '이 연구는 효과가 있다 (김민수, 2024: 12-15) [1, 2].',
      DEFAULT_SMART_FILTER,
    );
    expect(out).not.toContain('김민수');
    expect(out).not.toContain('[1, 2]');
  });

  it('normalizes academic abbreviations', () => {
    const out = processForSpeech('자세한 내용은 p. 42 및 et al. 참고.', DEFAULT_SMART_FILTER);
    expect(out).toContain('42쪽');
    expect(out).toContain('등');
  });

  it('detects Korean vs English language accurately', () => {
    expect(detectLanguage('현대 학술 연구 환경에서 연구자들은')).toBe('ko-KR');
    expect(detectLanguage('Academic researchers face an ever-growing volume of literature.')).toBe('en-US');
  });

  it('recognizes table/figure captions', () => {
    expect(isTableOrFigureCaption('표 1. 실험 결과 요약')).toBe(true);
    expect(isTableOrFigureCaption('Table 2: Model performance')).toBe(true);
    expect(isTableOrFigureCaption('일반 본문 문장입니다.')).toBe(false);
  });
});

describe('speechQueue', () => {
  it('does not split on decimals or academic abbreviations', () => {
    const spans = splitSentences('Smith et al. (2021) found p. 12 improved by 3.14 percent. Next sentence.');
    expect(spans.length).toBe(2);
  });

  it('inserts inline footnote segments in INLINE_READ mode', () => {
    const doc = createSamplePaper();
    const inlineQ = buildSpeechQueue(doc, 'INLINE_READ', DEFAULT_SMART_FILTER, true);
    const skipQ = buildSpeechQueue(doc, 'SKIP', DEFAULT_SMART_FILTER, true);
    expect(inlineQ.some((s) => s.isFootnote)).toBe(true);
    expect(skipQ.some((s) => s.isFootnote)).toBe(false);
    expect(inlineQ.length).toBeGreaterThan(skipQ.length);
  });
});
