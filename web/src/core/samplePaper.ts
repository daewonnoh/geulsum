import type { ParsedDocument } from '../types/document';

export const SAMPLE_DOC_ID = 'sample_korean_academic_paper';

export function createSamplePaper(): ParsedDocument {
  const p1 = '인공지능 시대 학술 논문 청취 학습의 인지적 효과 연구';
  const p2 = 'Abstract';
  const p3 =
    'Academic researchers face an ever-growing volume of scholarly literature. This study examines how audio-assisted reading with synchronized visual highlighting and inline footnote narration improves comprehension and retention.';
  const p4 = 'Ⅰ. 서론';
  const p5 =
    '현대 학술 연구 환경에서 연구자들은 매주 수십 편의 PDF 및 DOCX 논문을 검토해야 한다. 이에 따라 이동 중에도 논문을 귀로 듣는 멀티모달 청취 학습(聽取學習)이 주목받고 있다 (김민수, 2024: 12-15).';
  const p6 =
    '그러나 일반적인 음성 합성(TTS) 도구는 학술 논문의 특수한 구조를 고려하지 않아, 한자 병기(漢字倂記)나 괄호 인용을 기계적으로 읽어 흐름을 방해한다 (Smith et al., 2021). 특히 각주 처리 문제는 국내 연구자들에게 가장 큰 불편 요소로 지적된다.';
  const p7 = 'Ⅱ. 이론적 배경 및 설계 원칙';
  const p8 =
    '이중 부호화 이론(Dual Coding Theory)에 따르면 시각적 하이라이트와 청각적 낭독을 결합할 때 학습자의 집중력과 이해도가 유의미하게 향상된다 (p. 42). 본 앱은 한국어 성우와 영어 성우를 자동으로 전환하고, 각주를 바로 이어서 읽거나 터치 시 읽도록 자유롭게 전환할 수 있게 설계되었다.';
  const p9 = 'Ⅲ. 결론';
  const p10 =
    '무료 온디바이스 TTS 엔진과 논문 특화 스마트 필터를 결합하면, 별도의 구독 비용 없이도 높은 몰입감의 학술 독서 환경을 구축할 수 있다. 향후 원본 페이지 형광펜 뷰와 원터치 음성 메모가 결합되면 연구 생산성이 더욱 향상될 것이다.';
  const p11 = '참고문헌';
  const p12 = '김민수 (2024). 디지털 시대의 학술 독서 전략. 한국교육공학연구, 40(2), 1-28.';
  const p13 =
    'Smith, J., & Lee, H. (2021). Audio-first scholarly reading systems. Journal of Academic Computing, 18(4), 101-119.';

  return {
    id: SAMPLE_DOC_ID,
    title: '샘플 논문: 학술 논문 청취 학습 연구 (한·영/각주 체험)',
    format: 'SAMPLE',
    pageCount: 1,
    footnotes: {
      '1': {
        number: '1',
        text: '본 연구에서 멀티모달 청취 학습은 시각적 텍스트 추적과 청각적 음성 낭독을 동시에 결합하는 읽기 전략을 의미한다.',
      },
      '2': {
        number: '2',
        text: '기존 영어권 상용 음성 낭독 앱들은 각주를 일괄 생략하는 경향이 있으나, 한국어 인문·사회과학 논문에서는 각주에 핵심 논거와 원문 인용이 포함되는 경우가 많다.',
      },
      '3': {
        number: '3',
        text: 'Cf. Mayer, R. E. (2020), Multimedia Learning, 3rd ed., p. 42. 이중 부호화 이론에 따르면 시각과 청각 채널의 적절한 결합은 인지 부하를 줄이고 기억 정착을 돕는다.',
      },
    },
    paragraphs: [
      { index: 0, text: p1, isHeading: true, headingLevel: 1 },
      { index: 1, text: p2, isHeading: true, headingLevel: 1 },
      { index: 2, text: p3 },
      { index: 3, text: p4, isHeading: true, headingLevel: 1 },
      {
        index: 4,
        text: p5,
        footnoteRefs: [{ number: '1', charOffset: p5.indexOf('주목받고 있다') + 7 }],
      },
      {
        index: 5,
        text: p6,
        footnoteRefs: [{ number: '2', charOffset: p6.length }],
      },
      { index: 6, text: p7, isHeading: true, headingLevel: 1 },
      {
        index: 7,
        text: p8,
        footnoteRefs: [{ number: '3', charOffset: p8.indexOf('향상된다') + 4 }],
      },
      { index: 8, text: p9, isHeading: true, headingLevel: 1 },
      { index: 9, text: p10 },
      { index: 10, text: p11, isHeading: true, headingLevel: 1, isReferenceSection: true },
      { index: 11, text: p12, isReferenceSection: true },
      { index: 12, text: p13, isReferenceSection: true },
    ],
    toc: [
      { title: p1, level: 1, paragraphIndex: 0 },
      { title: p2, level: 1, paragraphIndex: 1 },
      { title: p4, level: 1, paragraphIndex: 3 },
      { title: p7, level: 1, paragraphIndex: 6 },
      { title: p9, level: 1, paragraphIndex: 8 },
      { title: p11, level: 1, paragraphIndex: 10 },
    ],
  };
}
