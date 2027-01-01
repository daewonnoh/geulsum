# 변경 이력 (Changelog)

글숨(Geulsum)의 주요 버전별 변경 사항입니다.

## [v0.10.0] - 2027-01-01
- **독서 기록 및 그래프 대시보드 추가**: 실제 TTS 낭독 시간(초 단위)과 완독 문장 수를 날짜·문서별로 자동 기록하고, 상단 요약(오늘 독서량·연속 독서일·이번 달 누적), 7일/30일 프리즘 막대 그래프(시간 ↔ 문장 토글 및 날짜별 툴팁), 접이식 12주 독서 잔디 히트맵, 문서별 누적 독서 기록을 제공
- **서재 진입점 추가**: 서재 상단 바 차트 아이콘과 리스트 최상단 1줄 요약 바에서 독서 기록 화면으로 바로 진입 가능
- **안전한 DB 마이그레이션**: Room DB v2 → v3 `MIGRATION_2_3`을 명시 적용해 기존 서재 문서·하이라이트·메모 데이터를 손실 없이 보존

## [v0.9.47] - 2027-01-01
- **서재 하단 파일 올리기 버튼 리디자인**: 기존 한 줄 FAB를 상단 프리즘 포인트 바와 파일 이모지(`📄`), 굵은 주 제목(`파일 올리기`), 작은 안내 문구(`PDF, DOCX, HWPX, EPUB, MD, 텍스트 파일 가능`), 우측 `+` 배지를 갖춘 풀와이드 플로팅 카드형 버튼으로 개선해 큰 글꼴 설정에서도 잘림 없이 직관적으로 사용할 수 있도록 개편

## [v0.9.46] - 2026-12-31
- **원본 뷰(Markdown·TXT·DOCX·HWPX·EPUB) 문장 길게 누르기(형광펜·메모) 수정**: `WebView`에서 1px만 손가락이 움직여도 롱프레스가 취소되던 문제와 Android 기본 텍스트 선택 메뉴(번역·복사 등)가 먼저 뜨던 충돌을 해결해, 낭독 중이거나 정지 중일 때 어느 문장이든 길게 눌러 형광펜 색상 선택·메모·AI 질문 창을 바로 열 수 있도록 개선
- **원본 뷰 최신 상태 동기화**: `DocxOriginalView`와 `PdfOriginalPageView`에 `rememberUpdatedState`를 적용해 필터·문장 변경 후에도 최신 문장 목록과 콜백이 정확히 연결되도록 보완

## [v0.9.45] - 2026-12-31
- **2단 학술 논문 읽기 순서 근본 개선 (앱·웹 공통)**: 좁은 열 여백(gutter)을 가진 2단 논문에서 좌·우 단이 같은 줄로 합쳐져 가로로 읽히던 문제를 해결
- **글리프 수평 간격 기반 세그먼트 분리**: Android `PdfParser`/`PdfOcrParser` 및 Web `pdfLayout.ts`에서 폰트 크기 비례 수평 간격 기준으로 좌·우 열을 선분리하고, 열 경계를 가로지르는 줄 병합을 차단
- **동적 여백 감지 및 밴드 정렬**: 페이지 중앙 대역(`[0.35, 0.65]`)에서 실제 수직 여백을 동적으로 탐색하고, 문서 전체 2단 컨텍스트 공유·중간 전체 폭 그림/표 기준 밴드 정렬·좁은 들여쓰기 문단 분리·열 넘김 하이픈 복원 적용 (글숨 Web `v0.0.11`)

## [v0.9.44] - 2026-12-31
- **Acrobat Distiller / KCI 한글 PDF 특정 음절 누락 근본 해결**: 본문 폰트의 `ToUnicode` CMap `beginbfrange`가 유니코드 하위 바이트(`0xFF → 0x00`) 경계를 넘을 때 `pdfbox-android` 엄격 파서가 `대`, `였`, `영`, `렀`, `밀` 등 한글 음절을 탈락시키던 문제를 메모리 상에서 규격 준수 서브 범위로 자동 분할 보정(`PdfToUnicodeCMapSanitizer`)하여 OCR 없이 100% 원문 복원
- **수동 한글 OCR 다시 읽기 완전 복원 및 캐시 v5 갱신**: 사용자가 명시적으로 강제 OCR을 실행할 때 정상 판정된 줄을 건너뛰지 않고 전체 페이지를 재인식(삽입 이미지 노이즈 차단은 유지)하도록 개선하고, OCR 캐시 버전을 `_v5.json`으로 상향
- **한자 강희부수 오탐 제거 및 2단 OCR 열 충돌 수정**: 정상 한자 강희부수(`⾦`, `⺠` 등)가 깨짐 문자로 오탐되던 문제를 제거하고, 2단 논문 하이브리드 OCR 병합 시 X좌표 겹침 검사를 추가

## [v0.9.43] - 2026-12-25
- **앱 실행 시 자동 업데이트 권장 팝업 표시**: 새 버전이 배포되면 앱 실행 시 자동으로 업데이트 안내 팝업(`현재 버전 → 최신 버전`, 릴리스 노트, `지금 업데이트` / `나중에` / `이 버전 건너뛰기`)을 띄우도록 개선
- **24시간 다시 보지 않기(스누즈) & 6시간 주기 재확인**: `나중에`를 누르면 24시간 동안 자동 팝업을 다시 띄우지 않으며(서재 상단 배지는 유지), 앱이 백그라운드에 오래 남아 있다가 복귀(`ON_RESUME`)하면 6시간 주기로 조용히 새 버전을 재확인
- **GitHub API 폴백 지원**: 공용 Wi-Fi 등에서 GitHub API 요청 한도(403)에 걸려도 `/releases/latest` 웹 리다이렉트로 최신 태그와 APK 다운로드 URL을 안전하게 확인

## [v0.9.32] - 2026-12-20
- **고해상도 리마스터 앱 아이콘 적용**: `512×512` 리마스터 원본 기반으로 안드로이드 `mipmap`(mdpi~xxxhdpi), 공식 페이지(`docs/assets/icon.png`), 글숨 웹(`web/public/icon.png`) 아이콘 일괄 갱신 (글숨 Web `v0.0.5`)

## [v0.9.42] - 2026-12-24
- **소문자 로마자 및 괄호 대문자 로마자 정규화 보완 (앱·웹 공통)**: 문두(`i. `, `ii. `, `iv) ` 등), 괄호(`(I)`, `(II)`, `(i)`), 한국어 접두어(`제 iv장`, `유형 ii` 등)의 소문자·대문자 로마자를 아라비아 숫자로 일관 변환해 자연스럽게 낭독

## [v0.9.41] - 2026-12-24
- **하이라이트·메모 MD(기본) / TXT 파일 추출 지원**: `하이라이트 · 메모 모아보기` 시트에 `MD (기본) | TXT` 포맷 선택 칩과 `저장`(SAF 원하는 폴더에 직접 저장) / `공유`(`FileProvider` 실제 `.md`/`.txt` 파일 첨부 공유) 버튼 추가

## [v0.9.40] - 2026-12-24
- **리더 상단 더보기(`⋮`) 메뉴 리디자인**: 둥근 모서리(`18.dp`)·보더·상단 Prism 액센트 바와 기능별 컬러 아이콘 배지·보조 설명·우측 상태 알약 칩(`N건`, 각주 모드 등) 적용
- **메뉴 항목 간소화**: 불필요한 `오프라인 음성 미리 받기 (캐싱)` 제거 및 하단 컨트롤 바와 완전 중복되는 `설정`·`취침 타이머` 정리

## [v0.9.39] - 2026-12-24
- **원본 뷰(Markdown·TXT·EPUB·DOCX·HWPX) 스크롤 개선**: `DocxOriginalView`의 `WebView`에 `MATCH_PARENT` 레이아웃·`isNestedScrollingEnabled`·터치 인터셉트 방지를 적용해 스크롤 끊김을 해소하고, 낭독 중이 아닐 때는 자동 스크롤(`scrollIntoView`)이 사용자 스크롤을 방해하지 않도록 수정

## [v0.9.38] - 2026-12-21
- **TMap 등 내비게이션 동시 사용 시 낭독 유지**: `AudioRecordingCallback`에서 TMap 아리아(NUGU)·빅스비 등의 `VOICE_RECOGNITION` 대기 마이크를 무시하고 실제 음성 녹음(`MIC`, `CAMCORDER`)만 감지
- **내비·어시스턴트 스트림 제외 및 디바운스**: `MONITORED_USAGES`에서 `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`·`USAGE_ASSISTANT`를 제외하고 `450ms` 디바운스 및 `awaitingTransientResume` 경합 방지 적용
- **안내음 자동 재개 워치독**: `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK` 안내 동안만 잠깐 멈췄다가 끝나면 끊긴 위치에서 자동 재개하며, 포커스 반환이 누락돼도 6초 후 자동 복귀

## [v0.9.37] - 2026-12-21
- **낭독 문장 하이라이트 시인성 개선**: 다크 모드 `activeHighlight` 색상을 어두운 남색(`#1E2854`)에서 선명한 인디고(`#3B4CCA`)로 조정하고, 원본 뷰(`DocxOriginalView`) 하이라이트 불투명도를 `0.55` → `0.62`로 상향해 현재 읽는 문장이 한눈에 드러나도록 개선

## [v0.9.36] - 2026-12-21
- **Markdown(`.md`, `.markdown`) 및 텍스트(`.txt`) 지원 추가**: 외부 라이브러리 없이(+0KB) 순수 Kotlin `MarkdownTxtParser`를 추가해 UTF-8/CP949 자동 감지, YAML Frontmatter 제외 및 제목 추출, `#` 목차, `[^1]` 각주 3모드 연동, 인라인 마크다운 기호 정제, 리치 HTML 원본 뷰(`DocxOriginalView`) 지원

## [v0.9.35] - 2026-12-20
- **국내 학술 PDF 하이브리드 OCR 정밀화**: 폰트 이름(`*`, `RKSJ`, `KSCms-UHC`)만으로 정상 본문을 위험 줄로 오판하던 문제를 수정해 **실제로 글리프가 손상된 줄만 OCR로 복원** (정상 본문·한자·캡션 100% 원문 유지, 처리 속도 대폭 향상)
- **PDF 삽입 이미지 내부 OCR 노이즈 차단**: `PDFStreamEngine`으로 페이지 내 삽입 이미지(`PDImageXObject`) 영역을 추출해 옛날 신문 기사/도표 이미지 속 깨진 OCR 텍스트가 본문에 섞이는 현상을 원천 차단
- **OCR 가비지 필터 및 캐시 v4 상향**: 기호·한글·영문이 뒤섞인 비정상 OCR 문자열 필터(`isLikelyOcrGarbage()`) 추가 및 `_v4.json` 캐시 버전 상향으로 기존 깨진 캐시 자동 갱신

## [v0.9.27] - 2026-12-20
- **오프라인 모델 관리 카드 추가**: 설정 → 「음성 · 성우」 탭에서 설치된 `Supertonic 3` / `Supertonic 2` 모델의 사용 용량을 한눈에 확인하고 바로 삭제할 수 있는 버튼 추가
- **구버전 용량 확보 안내 및 안전장치**: 두 모델이 모두 설치된 경우 구버전 `Supertonic 2` 삭제 안내 표시, 삭제 확인 다이얼로그 및 현재 사용 중인 모델 삭제 시 다른 설치 엔진으로 자동 전환

## [v0.9.25] - 2026-12-20
- **EPUB 전자책 지원 추가**: `jsoup`(+약 450KB) 기반 `EpubParser`를 추가해 DRM 없는 표준 EPUB 2/3 전자책 불러오기·낭독·원본 리치 HTML 보기(`DocxOriginalView`)·목차 이동·EPUB 3/2 각주 3모드 연동 지원
- **DRM 보호 사전 감지**: `META-INF/encryption.xml`의 본문 암호화 감지 시 안내 메시지를 표시하고, 폰트 난독화만 있는 정상 EPUB은 그대로 허용
- **장편 단행본 이미지 최적화**: 단일 이미지 512KB / 총량 4MB 제한으로 대용량 EPUB도 OOM 없이 안정적으로 렌더링

## [v0.9.22] - 2026-12-20
- **알림음·통화 종료 후 자동 이어듣기**: 문자·카카오톡 알림음(`AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`)이나 전화 수신·통화(`AUDIOFOCUS_LOSS_TRANSIENT` / `OnModeChangedListener`) 시 포커스를 유지한 채 잠시 일시 정지했다가, 종료되면 끊긴 위치에서 바로 자동 재개(`MediaPlayer.pause()` → `start()`, 통화는 `1.5초` 여유 후 재개)
- **영구 오디오 전환 구분**: 유튜브·음악·웹 브라우저 미디어 등 타 앱 콘텐츠 재생(`AUDIOFOCUS_LOSS`) 시에는 기존대로 일시 정지 유지

## [v0.9.20] - 2026-12-19
- **긴급 수정 (읽기 중 강제 종료 해결)**: `ReaderMediaService`의 `onStartCommand()`에서 `ServiceCompat.startForeground(..., FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)`를 즉시 호출하고 전용 알림 채널(`geulsum_playback`) 및 재생 컨트롤 알림을 생성하여 `ForegroundServiceDidNotStartInTimeException` 원천 해결
- **Media3 알림 일원화 및 스레드 안전성**: `onUpdateNotification()` 오버라이드, `START_NOT_STICKY` 반환, `stateListener` 메인 스레드 디스패치 보장
- **외부 오디오 감지 자가 오탐 방지**: `AudioPlaybackCallback` / `AudioRecordingCallback`을 기준선(baseline) 대비 신규 외부 스트림 증가 감지 방식으로 개선
- **MediaPlayer 배속 적용 순서 및 싱글톤 초기화 개선**: `prepared.start()` 이후 `playbackParams` 안전 적용, `GeulsumTtsManager.initializeIfNeeded()` 도입

## [v0.9.19] - 2026-12-19
- **통화·타 앱·웹 브라우저 오디오 자동 일시 정지**: `AudioFocusRequest`, `AudioPlaybackCallback`, `AudioRecordingCallback`, 통화 모드 감지(`OnModeChangedListener`), 이어폰 분리 감지를 연동해 외부 오디오/통화 시 낭독 자동 일시 정지
- **장시간 백그라운드 낭독 안정화**: `GeulsumTtsManager`를 `GeulsumApp` 싱글톤으로 승격, `WAKE_LOCK` + 포그라운드 서비스 연동, 단일 `MediaPlayer` 재사용·`prepareAsync()`·자동 재시도/건너뛰기, Edge WebSocket 타임아웃(18초) 및 In-flight 프리페치 재사용 적용
- **Supertonic 2 발음 씹힘·웅얼거림 개선**: 미지원 문자(`-1` 토큰 ID) 완전 필터링, 한국어 기호/약어(`·`, `「」`, `%`, `e.g.,`, `i.e.,`, `@`) 사전 정규화, 한국어 65자 어절 단위 청킹, Flow 스텝 5→10 상향, ONNX 내부 속도 고정(`1.0f`) 및 `MediaPlayer.playbackParams` 배속 분리
- **글숨(Geulsum) 파일·코드·브랜딩 일원화**: `GeulsumApp`, `GeulsumTtsManager`, `GeulsumTheme`, `Theme.Geulsum`, 성우 미리듣기 멘트 및 설정창 헤더를 글숨으로 통일

## [v0.9.6] - 2026-12-18
- **스캔 PDF OCR 지원**: Google ML Kit(한글·영문) 기반 `PdfOcrParser`를 추가해 텍스트 레이어가 없는 스캔 PDF도 인식·낭독 가능하도록 개선
- **기호형 각주 인식 개선**: 숫자형 외 기호형 각주 정규식 및 레이아웃 분석 보완
- **Edge TTS 안정화**: WebSocket 연결 끊김 시 재연결 로직 개선

## [v0.9.3] - 2026-12-18
- **Play Protect 차단 해결**: `REQUEST_INSTALL_PACKAGES` 권한 및 인앱 직접 APK 설치 흐름을 제거하고, 웹페이지·릴리스 페이지 안내 방식으로 전환

## [v0.9.2] - 2026-12-18
- 서재 화면에 글숨 공식 웹페이지(`daewonnoh.github.io/geulsum`) 바로가기 링크 추가

## [v0.9.1] - 2026-12-18
- 라이트·페이퍼·다크 테마별 상태바 아이콘 대비(가독성) 수정

## [v0.9.0] - 2026-12-18
- **글숨(Geulsum)** 브랜드 적용 및 앱 아이콘·테마 정비
- GitHub Pages 공식 다운로드 페이지(`docs/index.html`) 및 자동 배포 워크플로 추가
- GitHub Releases 기반 인앱 업데이트 확인 기능 추가
