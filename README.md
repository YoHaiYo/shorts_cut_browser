# ShortsCut Browser

> **유튜브 쇼츠는 깔끔하게 차단하고, 세 손가락 스와이프로 브라우저 UI까지 숨길 수 있는 초경량 안드로이드 브라우저**

[![Download APK](https://img.shields.io/badge/APK%20다운로드-Latest%20Release-FF3B30?style=for-the-badge&logo=android&logoColor=white)](https://github.com/YoHaiYo/shorts_cut_browser/releases/latest)

### 다운로드 방법 (초보자 가이드)
1. 위 빨간색 **APK 다운로드** 버튼(또는 [여기 다운로드 페이지](https://github.com/YoHaiYo/shorts_cut_browser/releases/latest))을 누릅니다.
2. 열린 페이지 아래쪽 **`Assets`** 항목에서 **`ShortsCut-v1.4.0-debug.apk`** 를 눌러 다운로드합니다. *(※ `Source code`가 아니라 맨 위 `.apk` 파일을 누르세요!)*
3. 다운로드가 끝나면 폰에서 `.apk` 파일을 실행하고, **"출처를 알 수 없는 앱 설치"** 허용 후 설치하면 끝!

![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Native%20WebView-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Version](https://img.shields.io/badge/Version-1.4.0-blue?style=flat-square)

---

## 왜 만들었나요?

1. **쇼츠 없는 쾌적한 유튜브**: 유튜브를 켤 때마다 시선을 뺏는 쇼츠(Shorts) 선반, 하단 쇼츠 탭, 검색 결과 속 쇼츠를 전부 가려줍니다.
2. **진짜 필요했던 '세 손가락 UI 숨김' 제스처**: 모바일 브라우저로 영상이나 웹을 볼 때 상단 URL 입력창과 하단 이동바가 화면을 계속 차지하는 게 불편했는데, 정작 기존 브라우저들은 간편하게 숨기고 꺼내는 제스처를 잘 지원하지 않습니다. 그래서 **세 손가락 스와이프 한 번으로 UI를 완전히 숨기고 다시 불러오는 기능**을 직접 넣었습니다.

---

## 핵심 기능

### 1. 세 손가락 UI 숨김 / 표시 제스처 (시그니처 기능)
상단 URL 입력창과 하단 네비게이션 바를 **세 손가락 스와이프**로 언제든 숨기고 다시 꺼낼 수 있습니다.

| 제스처 | 동작 |
|---|---|
| **세 손가락으로 위로 쓸어올리기** | 상단 URL창 + 하단 이동바 **완전 숨김** (넓은 전체화면 감상) |
| **세 손가락으로 아래로 쓸어내리기** | 숨겨진 상단·하단 UI **다시 표시** |

- 우측 상단 **설정(톱니바퀴) → UI 숨김** 버튼으로도 바로 숨길 수 있으며, 메뉴 안에도 조작법이 안내되어 있습니다.
- 숨김 상태는 앱을 껐다 켜도 유지됩니다.

---

### 2. 유튜브 쇼츠 3중 차단
- **DOM 실시간 숨김**: 하단 `Shorts` 탭, 홈 피드 쇼츠 선반, 검색/추천 목록의 쇼츠 카드, 채널 내 쇼츠 탭 및 필터 칩 제거
- **클릭 & SPA 라우팅 차단**: `/shorts/` 링크 클릭이나 페이지 전환을 즉시 가로챔
- **링크 처리 모드 선택 가능** (설정 메뉴):
  - `완전 차단` (기본값): 쇼츠 진입 자체를 막음
  - `일반 영상으로 변환`: `/shorts/...` 링크를 일반 플레이어(`/watch?v=...`)로 자동 전환
- 상단 **`쇼츠차단 ON/OFF`** 버튼으로 언제든 원터치 전환 + 하단 실시간 차단 카운터 제공

---

### 3. 경량 광고 차단 & "앱 열기" 버튼 숨김
- **브레이브(Brave) 방식 경량 광고 차단** (기본 ON, 설정에서 ON/OFF 가능)
  - 광고·트래킹 도메인 네트워크 차단 (`shouldInterceptRequest`)
  - `document_start` 시점 JSON 가지치기(`json-prune`)로 유튜브 플레이어 응답의 광고 데이터 제거
  - 피드/배너 광고 숨김 + 잔여 동영상 광고 자동 음소거·스킵
- **유튜브 내 `앱 열기` 버튼 및 앱 설치 유도 배너 자동 숨김**
- 링크를 눌러도 기본 유튜브 앱으로 튕기지 않고 브라우저 안에서 그대로 유지

---

### 4. 하단 바 북마크 & 아카이브 (로컬 시청기록)
- 하단 바 구성(좌측부터): **`차단 N` · `북마크1` · `북마크2` · `아카이브`**
- **`북마크1` / `북마크2`**: 원터치로 현재 보고 있는 영상/페이지 URL을 로컬 스토리지에 바로 저장
- **자동 시청기록**: 시청한 유튜브 영상이 순차적으로 로컬 스토리지에 자동 저장
- **`아카이브`**:
  - **시청기록 · 북마크 1 · 북마크 2** 모두 가로 스와이프 썸네일 카드로 한눈에 탐색
  - 각 섹션의 **`전체보기 ›`** 를 누르면 전용 전체 화면 페이지(`ArchiveListActivity`)로 열려 검색 및 전체 리스트 관리 가능

---

### 5. 실사용 브라우저 편의 기능
- **다크모드 / 라이트모드 전환**: 상단 설정(톱니바퀴)에서 원터치 테마 전환 지원
- **최신 안드로이드(Android 15+) 안전영역 대응**: 상태바·노치·내비게이션바 겹침 방지 (`WindowInsets` 적용)
- **당겨서 새로고침 (Pull-to-Refresh)**: 화면 최상단에서 아래로 당겨 즉시 새로고침 *(유튜브 댓글창/오버레이가 열린 상태에서는 자동 비활성화되어 댓글 스크롤 방해 없음)*
- **세련된 바텀시트 설정 UI**: 테마 선택, 스위치 토글, UI 숨김 강조 카드, 유튜브 홈·캐시 삭제·초기화 원터치 지원
- **구글 / 유튜브 로그인 완벽 지원**: User-Agent 최적화 및 쿠키 유지
- **전체화면 가로모드 자동 전환**: 영상 전체화면 시 시스템 바 숨김 및 가로 회전 지원
- **PC(데스크톱) 모드 전환**, 캐시 삭제(로그인 유지) / 전체 초기화

---

## 설치 방법 (Android)

> Android 8.0 이상 기기에서 바로 설치할 수 있습니다. (약 5.8 MB)

1. [다운로드 페이지 (GitHub Releases)](https://github.com/YoHaiYo/shorts_cut_browser/releases/latest)로 이동합니다.
2. 페이지 아래쪽 **`Assets`** 목록에서 **`ShortsCut-v1.4.0-debug.apk`** 파일을 클릭해 다운로드합니다. *(※ `Source code (zip / tar.gz)`는 소스코드 파일이므로 누르지 마세요!)*
3. 스마트폰의 파일 앱(내 파일 → 다운로드)에서 방금 받은 `.apk` 파일을 터치해 실행합니다.
4. **"출처를 알 수 없는 앱 설치"** 안내가 나오면 허용 후 설치를 완료합니다.
5. 홈 화면의 `ShortsCut` 앱을 실행하면 쇼츠가 차단된 모바일 유튜브가 바로 열립니다.

---

## 개발자용 빌드 가이드

### 개발 환경
- **언어 / UI**: Kotlin + ViewBinding (XML) + Android `WebView` (`androidx.webkit`)
- **Gradle / AGP**: Gradle `9.9.3` / Android Gradle Plugin `9.5.3`
- **SDK**: `minSdk 26` / `compileSdk 35` / `targetSdk 35`
- **JDK**: Java 21 이상 (OpenJDK 25 기준 빌드 확인 완료)

### 터미널에서 Debug APK 빌드
```powershell
# 프로젝트 루트에서 실행
.\gradlew.bat assembleDebug
```
- 생성 경로: `app/build/outputs/apk/debug/app-debug.apk`
- USB 연결 시 바로 설치:
  ```powershell
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

### Android Studio에서 빌드
1. Android Studio에서 프로젝트 폴더 열기
2. Gradle Sync 완료 후 `Build` → `Build Bundle(s) / APK(s)` → `Build APK(s)`

### 프로젝트 구조
```text
shorts_cut_browser/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/shortcut/browser/
│       │   ├── MainActivity.kt      # WebView 브라우저, 세 손가락 UI 숨김 제스처, 바텀시트 설정/아카이브 UI
│       │   ├── ArchiveListActivity.kt # 아카이브 전체보기 전용 화면 (검색·리스트·삭제)
│       │   ├── ShortsBlocker.kt     # 유튜브 쇼츠 차단 CSS/JS 및 URL 필터 엔진
│       │   ├── AdBlocker.kt         # 브레이브 방식 광고 차단 + 앱 열기 숨김 + 댓글창 감지
│       │   ├── ArchiveStore.kt      # 시청기록 및 북마크1/2 로컬 스토리지 관리
│       │   ├── ThumbnailLoader.kt   # 유튜브 썸네일 비동기 로더 + 메모리 캐시
│       │   └── Prefs.kt             # SharedPreferences 설정 저장
│       └── res/                     # 레이아웃, 다크 테마, 아이콘 리소스
├── build.gradle.kts
├── settings.gradle.kts
└── gradlew.bat
```

### 유지보수 팁
- 쇼츠 차단 셀렉터 수정: `app/src/main/java/com/shortcut/browser/ShortsBlocker.kt`
- 광고 차단 / 앱 열기 숨김 규칙 수정: `app/src/main/java/com/shortcut/browser/AdBlocker.kt`

---

## 빌드 히스토리 (Changelog)

### `v1.4.0`
- 아카이브 **북마크 1 · 북마크 2도 가로 스와이프 썸네일 카드**로 통일
- 시청기록 / 북마크 1 / 북마크 2 각 섹션 **`전체보기 ›` 전용 페이지(`ArchiveListActivity`)** 추가 (검색 및 전체 리스트 관리)
- 최신 안드로이드(Android 15+)에서 상단 바가 상태바 위로 겹치는 현상 수정 (`WindowInsets` 안전영역 적용)
- 설정 메뉴에 **다크모드 / 라이트모드** 테마 전환 기능 추가

### `v1.3.0`
- 하단 네비게이션 바 개편: `차단 N` · `북마크1` · `북마크2` · `아카이브`
- 로컬 스토리지 기반 **자동 시청기록(썸네일)** 및 **북마크 1/2** 저장·아카이브 바텀시트 추가
- 유튜브 댓글창이 열린 상태에서 아래로 드래그 시 의도치 않게 새로고침되는 이슈 수정
- 설정 UI를 다크 카드 + 스위치 토글 기반 **바텀시트**로 개편

### `v1.2.0`
- 화면 최상단에서 아래로 당겨 새로고침(`SwipeRefreshLayout`) 추가

### `v1.1.0`
- **브레이브(Brave) 방식 경량 광고 차단** 추가 (`document_start` `json-prune` + 광고 도메인 차단 + 잔여 광고 자동 스킵)
- 유튜브 내 **"앱 열기" 버튼 및 앱 설치 유도 배너** 자동 숨김
- **세 손가락 스와이프 UI 숨김 / 표시 제스처** 및 설정 안내 추가

### `v1.0.0`
- 초기 릴리즈: Kotlin + Android `WebView` 기반 유튜브 쇼츠 3중 차단 브라우저, 구글 로그인 및 전체화면 가로모드 지원

---

## 안내 (Disclaimer)

이 프로젝트는 개인 학습 및 웹 브라우징 편의를 위해 제작된 오픈소스 프로젝트이며, **Google LLC 또는 YouTube와 공식적인 관련이 없습니다.**
