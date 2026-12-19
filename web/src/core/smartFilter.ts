import type { SmartFilterConfig, SpeechLanguage, TableMathMode } from '../types/document';

const referencePatterns = [
  /^\s*(참고\s*문헌|참\s*고\s*문\s*헌|references|bibliography|works\s+cited)\s*$/i,
  /^\s*[ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩIVX0-9]+\.?\s*(참고\s*문헌|references|bibliography)\s*$/i,
];

const level1Patterns = [
  /^\s*[ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩ]+\.\s+.{2,60}$/,
  /^\s*[IVX]+\.\s+.{2,60}$/,
  /^\s*제\s*\d+\s*[장절]\s+.{2,60}$/,
  /^\s*\d+\.\s+[가-힣A-Za-z].{1,55}$/,
  /^\s*(초록|국문\s*초록|영문\s*초록|요약|abstract|introduction|methods?|methodology|results?|discussion|conclusion|acknowledgements?|references|참고\s*문헌)\s*$/i,
];

const level2Patterns = [
  /^\s*\d+\.\d+\.?\s+.{2,60}$/,
  /^\s*[가나다라마바사아자차카타파하]\.\s+.{2,60}$/,
];

export function isReferenceHeading(text: string): boolean {
  const trimmed = text.trim();
  if (trimmed.length > 40) return false;
  return referencePatterns.some((re) => re.test(trimmed));
}

export function detectHeadingLevel(text: string): number {
  const trimmed = text.trim();
  if (trimmed.length < 2 || trimmed.length > 75) return 0;
  if (trimmed.endsWith('다.') || trimmed.endsWith('요.')) return 0;
  if (level2Patterns.some((re) => re.test(trimmed))) return 2;
  if (level1Patterns.some((re) => re.test(trimmed))) return 1;
  return 0;
}

const pureHanjaParenRegex = /[(\uFF08]\s*[\u4E00-\u9FFF\u3400-\u4DBF\uF900-\uFAFF\s·,，、;；\-]+\s*[)\uFF09]/g;
const pureEnglishParenRegex = /\s*[(\uFF08]\s*[A-Za-z][A-Za-z0-9\s,，·\-.:;/'’&+]{0,90}\s*[)\uFF09]/g;
const bracketCitationRegex = /\s*\[\s*\d+(?:\s*[-–~,]\s*\d+)*\s*\]/g;
const authorYearCitationRegex =
  /\s*\([^()]{2,90}?(?:19|20)\d{2}[a-z]?(?:\s*[:,]\s*(?:pp?\.\s*)?\d+(?:\s*[-–~]\s*\d+)?)?(?:\s*;\s*[^()]{2,80}?(?:19|20)\d{2}[a-z]?)*\)/g;

const urlRegex = /https?:\/\/\S+|www\.\S+/gi;
const pageRangeRegex = /\bpp\.\s*(\d+)\s*[-–~]\s*(\d+)/gi;
const singlePageRegex = /\bp\.\s*(\d+)/gi;
const etAlRegex = /\bet\s+al\./gi;
const cfRegex = /\bcf\./gi;
const ibidRegex = /\bibid\./gi;
const opCitRegex = /\bop\.\s*cit\./gi;
const egRegex = /\be\.g\.,?/gi;
const ieRegex = /\bi\.e\.,?/gi;
const captionRegex = /^\s*(?:Table|Tab\.|Fig\.|Figure|표|그림|도표)\s*[\dⅠⅡⅢⅣⅤIVX]+(?:[\-.:)]|\s)/i;

const mathUnicodeSymbols = new Set([
  '∑', '∫', '√', '≈', '≠', '≤', '≥', '∈', '∉', '∀', '∃', '∂',
  'λ', 'θ', 'σ', 'α', 'β', 'γ', 'μ', 'Δ', '∞', '×', '÷', '±', '∏', '∇',
]);

export function isTableOrFigureCaption(text: string): boolean {
  return captionRegex.test(text.trim());
}

export function isLikelyTableDataOrMath(text: string): boolean {
  const trimmed = text.trim();
  if (trimmed.length < 4) return false;
  let nonSpace = 0;
  let numericOrOp = 0;
  let mathSymCount = 0;
  for (const ch of trimmed) {
    if (/\s/.test(ch)) continue;
    nonSpace++;
    if (mathUnicodeSymbols.has(ch)) mathSymCount++;
    if (/\d/.test(ch) || '.%±|=<>^_/*+()[]-–—,'.includes(ch)) numericOrOp++;
  }
  if (nonSpace === 0) return false;
  if (mathSymCount >= 3) return true;
  const ratio = numericOrOp / nonSpace;
  const hasSentenceEnding =
    trimmed.endsWith('다.') ||
    trimmed.endsWith('요.') ||
    (trimmed.length > 45 && trimmed.endsWith('.') && ratio < 0.35);
  return ratio >= 0.45 && !hasSentenceEnding;
}

export function shouldSkipForTableMath(
  text: string,
  isTableContent: boolean,
  mode: TableMathMode,
): boolean {
  if (mode === 'READ_ALL') return false;
  const isCaption = isTableOrFigureCaption(text);
  if (mode === 'CAPTION_ONLY' && isCaption) return false;
  if (mode === 'SKIP_ALL' && isCaption) return true;
  return isTableContent || isLikelyTableDataOrMath(text);
}

export function detectLanguage(text: string): SpeechLanguage {
  let hangulCount = 0;
  let latinCount = 0;
  for (const ch of text) {
    const code = ch.charCodeAt(0);
    if ((code >= 0xac00 && code <= 0xd7a3) || (code >= 0x3130 && code <= 0x318f)) {
      hangulCount++;
    } else if ((code >= 0x41 && code <= 0x5a) || (code >= 0x61 && code <= 0x7a)) {
      latinCount++;
    }
  }
  const total = hangulCount + latinCount;
  if (total === 0) return 'ko-KR';
  if (hangulCount === 0 && latinCount >= 2) return 'en-US';
  return latinCount / total >= 0.72 ? 'en-US' : 'ko-KR';
}

export function processForSpeech(
  text: string,
  config: SmartFilterConfig,
  language: SpeechLanguage = detectLanguage(text),
): string {
  let result = text;

  if (config.stripHanjaInParentheses) {
    result = result.replace(pureHanjaParenRegex, '');
    if (language === 'ko-KR') {
      result = result.replace(pureEnglishParenRegex, '');
    }
  }

  if (config.skipInlineCitations) {
    result = result.replace(bracketCitationRegex, '');
    result = result.replace(authorYearCitationRegex, '');
  }

  if (config.normalizeAcademicAbbr) {
    const isKo = language === 'ko-KR';
    result = result.replace(urlRegex, isKo ? '웹 링크' : 'web link');
    result = result.replace(pageRangeRegex, (_, p1: string, p2: string) =>
      isKo ? `${p1}에서 ${p2}쪽` : `pages ${p1} to ${p2}`,
    );
    result = result.replace(singlePageRegex, (_, p1: string) =>
      isKo ? `${p1}쪽` : `page ${p1}`,
    );
    result = result.replace(etAlRegex, isKo ? '등' : 'et al');
    result = result.replace(cfRegex, isKo ? '참고' : 'compare');
    result = result.replace(ibidRegex, isKo ? '같은 책' : 'ibid');
    result = result.replace(opCitRegex, isKo ? '앞의 책' : 'op cit');
    result = result.replace(egRegex, isKo ? '예를 들어' : 'for example');
    result = result.replace(ieRegex, isKo ? '즉' : 'that is');
  }

  for (const rule of config.pronunciationRules) {
    if (!rule.enabled || !rule.pattern.trim()) continue;
    if (rule.isRegex) {
      try {
        result = result.replace(new RegExp(rule.pattern, 'g'), rule.replacement);
      } catch {
        // ignore invalid user regex
      }
    } else {
      result = result.split(rule.pattern).join(rule.replacement);
    }
  }

  return result
    .replace(/\s+([.,!?;:])/g, '$1')
    .replace(/\s{2,}/g, ' ')
    .trim();
}
