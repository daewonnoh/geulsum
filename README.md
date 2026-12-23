<div align="center">
  <img src="docs/assets/icon.png" alt="Geulsum app icon" width="96" height="96" />
  <h1>Geulsum (글숨)</h1>
  <p><strong>Listen to academic papers and books aloud.</strong></p>
  <p>A free Android text-to-speech (TTS) reader built specifically for academic papers (PDF · DOCX)</p>

  <p>
    <a href="https://github.com/daewonnoh/geulsum/releases">
      <img src="https://img.shields.io/github/v/release/daewonnoh/geulsum?label=Release&color=4f46e5" alt="Latest Release" />
    </a>
    <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3ddc84?logo=android&logoColor=white" alt="Android 8.0+" />
    <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?logo=kotlin&logoColor=white" alt="Kotlin & Jetpack Compose" />
  </p>

  <p>
    <a href="https://daewonnoh.github.io/geulsum/"><strong>📥 Official Download Page</strong></a> ·
    <a href="https://github.com/daewonnoh/geulsum/releases"><strong>📦 Releases</strong></a> ·
    <a href="https://github.com/daewonnoh/geulsum/issues"><strong>🐛 Bug Reports & Issues</strong></a>
  </p>
  <p>
    <a href="#geulsum-english">English</a> · <a href="#글숨-한국어">한국어</a>
  </p>
</div>

---

# Geulsum (English)

## Overview

**Geulsum** is a free Android voice reader designed so you can listen to and follow along with PDF and DOCX academic papers on the go.

When listening to scholarly papers with general TTS apps, the flow is often broken by footnotes, parenthetical Hanja or original-language glosses, repeated in-text citations such as `(Kim, 2024: 12)`, or scanned PDFs with no text layer. Geulsum addresses these issues with academic document-aware parsing and filtering.

## Key Features

### 1. Academic Document Parsing & OCR
- **PDF & DOCX support**: Text and layout extraction powered by PDFBox-Android and DOCX parsing
- **Automatic OCR for scanned PDFs**: Detects scanned PDFs without a text layer and extracts Korean/English text using Google ML Kit
- **Multi-column layout & TOC analysis**: Reconstructs reading order for two-column journals and parses chapter/section tables of contents

### 2. Smart Reading for Academic Papers
- **3 footnote modes**: Distinguishes numeric and symbol footnotes with **Read Inline**, **Read on Tap**, or **Skip** options (with optional start/end cues and distinct voice tone)
- **Smart filters**:
  - Skips parenthetical Hanja or original-language glosses (e.g., `자유주의(自由主義)` → `자유주의`)
  - Skips in-text citations automatically (e.g., `(Kim, 2024: 12)`)
  - Normalizes academic abbreviations and automatically stops at the References section
  - 3 modes for tables & equations: **Read as-is** / **Captions only** / **Skip all**
- **Custom pronunciation dictionary**: Supports plain text replacements and regular expression (Regex) rules

### 3. High-Quality TTS & Media Controls
- **Multiple TTS engines**: Choose between **Edge Neural TTS** and on-device TTS engines (Samsung TTS, Google TTS, etc.)
- **Automatic Korean/English voice switching**: Switches to the configured English voice when reading English abstracts or quotations
- **Fine-grained playback control**: Adjust speed, pitch, and volume, and navigate by sentence or paragraph
- **Background playback & sleep timer**: Media3 controls for notifications, lock screen, and Bluetooth headsets, plus a sleep timer (15/30/45/60 min, end of paragraph, end of chapter)
- **Offline caching & MP3 export**: Pre-cache full document audio or export it as an MP3 file

### 4. Reading Views & Research Notes
- **Reflow / Original page view**: Switch between comfortable reflowed text and original PDF/DOCX pages
- **PDF margin cropping**: Trim top, bottom, left, and right margins for larger text on mobile screens
- **3 reading themes**: Light, Paper, and Dark
- **Highlights, voice memos & Markdown export**: Add 4-color highlights, text notes, and voice memos, and export all notes to Markdown

## Installation & Updates

Because Geulsum is distributed as an APK outside the Google Play Store, a one-time permission is required for installation.

1. Download the latest `geulsum-v*.apk` from the [**Official Download Page**](https://daewonnoh.github.io/geulsum/) or [GitHub Releases](https://github.com/daewonnoh/geulsum/releases/latest).
2. When prompted, enable **Allow unknown apps** for your browser or file manager.
3. After installation, check for new versions via **Check for Updates** at the bottom of the library screen or in Settings.

> **For Samsung Galaxy users**: If *Auto Blocker* is enabled in One UI, APK installation may be blocked. Temporarily turn off **Settings → Security and privacy → Auto Blocker** before installing.

## Permissions & Privacy

| Permission | Purpose |
| :--- | :--- |
| `INTERNET` | Edge Neural TTS synthesis and update checks via GitHub Releases |
| `RECORD_AUDIO` | Voice memo recording while reading (only active when used) |
| `FOREGROUND_SERVICE` / `MEDIA_PLAYBACK` | Continuous background playback when the screen is off or using other apps |
| `POST_NOTIFICATIONS` | Media playback control notification |

- All document files, parsed data, highlights, and notes are stored locally on your device (Room DB and app storage).
- No ads, user tracking, sign-ups, or account collection.
- Only cookie-free anonymous visit counts (Umami) are used on the website; no clicks or document contents are collected in the app or web app.
- Text of sentences to be read aloud is sent to the synthesis server only when using Edge Neural TTS.

## Author & Copyright

- **Author**: Prof. Daewon Noh, Department of Korean Language and Literature, Sungkyunkwan University ([novum@skku.edu](mailto:novum@skku.edu) · [daewonnoh.github.io](https://daewonnoh.github.io/))
- **App Usage**: The Geulsum APK is **free** for anyone to install and use, including researchers and students.
- **Source Code**: Published for transparency, learning, and research purposes.
- **License**: No open-source license is granted (**All Rights Reserved**). Commercial use, unauthorized redistribution based on copied code, and republishing to app stores without prior written permission from the author are prohibited.
- **Collaboration & Inquiries**: For feature suggestions, research collaboration, or licensing inquiries, please contact [novum@skku.edu](mailto:novum@skku.edu).

---

# 글숨 (한국어)

<p><strong>논문과 책을 소리 내어 읽습니다.</strong></p>
<p>학술 논문(PDF · DOCX) 특화 무료 안드로이드 음성 리더</p>

<p>
  <a href="https://daewonnoh.github.io/geulsum/"><strong>📥 공식 다운로드 페이지</strong></a> ·
  <a href="https://github.com/daewonnoh/geulsum/releases"><strong>📦 릴리스 목록</strong></a> ·
  <a href="https://github.com/daewonnoh/geulsum/issues"><strong>🐛 버그 제보 · 문의</strong></a>
</p>

## 소개

**글숨(Geulsum)**은 PDF·DOCX 학술 논문을 이동 중에도 귀로 듣고 눈으로 따라갈 수 있도록 설계된 무료 안드로이드 음성 리더입니다.

일반 TTS 앱으로 논문을 들을 때 흔히 겪는 불편—각주 때문에 본문 흐름이 끊기거나, 괄호 속 한자·원어 병기를 그대로 읽어 주거나, `(홍길동, 2024: 12)` 같은 내주 인용을 매번 낭독하거나, 스캔된 PDF를 아예 읽지 못하는 문제—을 학술 문서 구조에 맞춰 해결했습니다.

## 주요 기능

### 1. 학술 문서 파싱 & OCR
- **PDF · DOCX 지원**: PDFBox 기반 텍스트·레이아웃 추출 및 DOCX 파싱 지원
- **스캔 PDF 자동 OCR**: 텍스트 레이어가 없는 스캔 PDF를 감지해 Google ML Kit(한글·영문)으로 문자를 인식하여 낭독
- **다단 레이아웃 · 목차(TOC) 분석**: 학술지 2단 편집 흐름과 장·절 목차를 분석해 읽기 순서 구성

### 2. 논문 특화 스마트 낭독
- **각주 3모드 지원**: 숫자형·기호형 각주를 구분해 **바로 이어서 읽기**, **터치 시에만 읽기**, **건너뛰기** 중 선택 가능 (각주 시작/끝 안내 및 음색 구분 지원)
- **스마트 필터**:
  - 괄호 속 한자·원어 병기 생략 (예: `자유주의(自由主義)` → `자유주의`)
  - 내주 인용 자동 생략 (예: `(김민수, 2024: 12)`)
  - 학술 약어 정규화 및 참고문헌(References) 구간 자동 정지
  - 표·수식 3모드: **그대로 읽기** / **캡션만 읽기** / **모두 건너뛰기**
- **사용자 발음 사전**: 일반 치환 및 정규식(Regex) 기반 맞춤 발음 규칙 등록

### 3. 고품질 TTS & 미디어 제어
- **다양한 음성 엔진**: **Edge Neural TTS** 및 기기 내장 TTS(삼성 TTS, Google TTS 등) 선택 가능
- **한·영 자동 성우 전환**: 영문 초록이나 영어 인용 문장이 나오면 설정된 영어 성우로 자동 전환
- **세밀한 재생 제어**: 읽기 속도, 음높이, 볼륨 조절 및 문장·문단 단위 탐색
- **백그라운드 재생 & 수면 타이머**: Media3 기반 알림창·잠금화면·블루투스 이어폰 제어, 수면 타이머(15/30/45/60분, 현재 문단 끝, 현재 챕터 끝)
- **오프라인 캐싱 & MP3 내보내기**: 문서 전체 음성을 미리 캐싱하거나 MP3 파일로 내보내기

### 4. 읽기 뷰 & 연구 메모
- **리플로우 / 원본 페이지 뷰**: 편안한 텍스트 리플로우 보기와 PDF·DOCX 원본 페이지 보기 전환
- **PDF 여백 크롭**: 상하좌우 여백을 잘라내어 모바일 화면에서 본문을 크게 보기
- **3종 읽기 테마**: 라이트 · 페이퍼 · 다크 테마 지원
- **형광펜 · 음성 메모 · Markdown 내보내기**: 4색 형광펜, 텍스트 메모, 음성 메모 녹음을 남기고 전체 노트를 Markdown으로 내보내기

## 설치 및 업데이트 안내

Google Play Store 외부에서 APK로 배포되므로, 최초 설치 시 한 번의 보안 허용이 필요합니다.

1. [**공식 다운로드 페이지**](https://daewonnoh.github.io/geulsum/) 또는 [GitHub Releases](https://github.com/daewonnoh/geulsum/releases/latest)에서 최신 `geulsum-v*.apk` 파일을 내려받습니다.
2. 다운로드한 APK를 실행할 때 **‘출처를 알 수 없는 앱 허용’** 안내가 나오면 현재 브라우저(또는 파일 앱)의 허용 스위치를 켭니다.
3. 설치 후에는 앱 내 서재 하단 또는 설정의 **「업데이트 확인」**을 통해 새 버전 출시 여부를 확인하고 업데이트할 수 있습니다.

> **삼성 갤럭시 사용자 안내**: One UI에서 *‘보안 위험 자동 차단’*이 켜져 있으면 APK 설치가 차단될 수 있습니다. **설정 → 보안 및 개인정보 보호 → 보안 위험 자동 차단**을 일시 해제한 뒤 설치해 주세요.

## 사용 권한 및 개인정보 보호

| 권한 | 사용 목적 |
| :--- | :--- |
| `INTERNET` | Edge Neural TTS 음성 합성 및 GitHub Releases 기반 새 버전 확인 |
| `RECORD_AUDIO` | 읽기 중 음성 메모 녹음 (사용자가 녹음 기능을 사용할 때만 동작) |
| `FOREGROUND_SERVICE` / `MEDIA_PLAYBACK` | 화면이 꺼지거나 다른 앱을 쓰는 중에도 끊김 없는 백그라운드 낭독 유지 |
| `POST_NOTIFICATIONS` | 미디어 재생 컨트롤 알림 표시 |

- 모든 문서 파일, 파싱 결과, 형광펜·메모 데이터는 사용자 기기 내부(로컬 Room DB 및 앱 저장소)에만 저장됩니다.
- 광고, 사용자 추적, 별도의 회원가입/계정 수집을 하지 않습니다.
- 웹사이트 방문자 수 파악을 위해 쿠키 없는 익명 통계(Umami)만 사용하며, 앱·웹 앱 내 클릭이나 문서 내용은 수집하지 않습니다.
- Edge Neural TTS 사용 시에만 낭독할 문장 텍스트가 음성 합성 서버로 전송됩니다.

## 개발 및 빌드 가이드

### 요구 환경
- **JDK**: 17
- **Android SDK**: `compileSdk 35`, `targetSdk 35`, `minSdk 26` (Android 8.0+)
- **주요 기술 스택**: Kotlin, Jetpack Compose (Material 3), Room, Media3, PDFBox-Android, ML Kit Text Recognition (Korean), OkHttp, Kotlinx Serialization

### 디버그 빌드 및 테스트
```bash
# 디버그 APK 빌드
./gradlew assembleDebug

# 단위 테스트 실행
./gradlew testDebugUnitTest
```

### 릴리스 빌드 서명
릴리스 서명 키(`*.jks`)와 `keystore.properties`는 보안상 저장소에 포함되어 있지 않습니다. 직접 릴리스 빌드를 생성하려면 프로젝트 루트에 `keystore.properties`를 두거나 환경변수(`GEULSUM_STORE_FILE`, `GEULSUM_STORE_PASSWORD`, `GEULSUM_KEY_ALIAS`, `GEULSUM_KEY_PASSWORD`)를 설정한 뒤 `./gradlew assembleRelease`를 실행하세요.

### 패키지 구조
```text
app/src/main/java/com/myreader/app/
├── audio/   # 음성 메모 녹음·재생
├── data/    # Room DB, 문서·설정 저장소, Markdown 내보내기
├── model/   # 문서·각주·필터·TTS 데이터 모델
├── parser/  # PDF/DOCX 파싱, ML Kit OCR, 레이아웃 분석, 스마트 필터, 발음 큐
├── tts/     # Edge Neural TTS, Android TTS 매니저, Media3 백그라운드 서비스, MP3 내보내기
├── ui/      # Compose 화면(서재, 리더, 원본 뷰, 설정, 주석, 업데이트 다이얼로그, 테마)
└── update/  # GitHub Releases 기반 업데이트 확인 및 버전 비교
```

## 제작 및 저작권 안내

- **제작**: 성균관대학교 국어국문학과 노대원 교수 ([novum@skku.edu](mailto:novum@skku.edu) · [daewonnoh.github.io](https://daewonnoh.github.io/))
- **앱 사용**: 글숨(Geulsum) APK는 연구자·학생 등 누구나 **무료**로 설치하여 사용할 수 있습니다.
- **소스 코드**: 투명성 확보와 학습·연구 목적의 열람을 위해 소스 코드를 공개합니다.
- **라이선스**: 별도의 오픈소스 라이선스를 부여하지 않습니다(**All Rights Reserved**). 제작자의 사전 서면 허가 없는 상업적 이용, 코드 복제 기반의 무단 재배포 및 앱 스토어 등록을 금합니다.
- **협업 및 문의**: 기능 개선 제안, 연구 협업, 라이선스 관련 문의는 [novum@skku.edu](mailto:novum@skku.edu)로 연락해 주세요.
