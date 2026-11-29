# ShortsCut Browser

유튜브 접속 시 **쇼츠(Shorts) 영상과 광고, 앱 열기 버튼을 자동으로 숨기고 차단**하는 안드로이드 네이티브(`Kotlin + WebView`) 브라우저 앱입니다.

---

## 주요 기능

- **유튜브 쇼츠 3중 차단**
  1. **DOM 숨김 (CSS + `MutationObserver`)**: 하단 Shorts 탭, 홈 피드 쇼츠 선반, 검색/추천 목록의 쇼츠 카드, 채널 내 Shorts 탭 및 필터 칩 실시간 숨김
  2. **클릭·SPA 라우팅 차단**: `/shorts/` 링크 클릭 및 유튜브 SPA 페이지 전환 가로채기
  3. **네이티브 URL 차단 (`WebViewClient`)**: 주소창 입력·외부 링크를 통한 `/shorts/` 진입 차단
- **브레이브(Brave) 방식 경량 광고 차단 (ON/OFF 설정 지원)**
  1. **네트워크 차단 (`shouldInterceptRequest`)**: 주요 광고·트래킹 도메인 및 유튜브 광고 엔드포인트 차단
  2. **`document_start` JSON 가지치기 (`json-prune`)**: `ytInitialPlayerResponse`, `JSON.parse`, `Response.json`에서 `adPlacements`, `playerAds`, `adSlots` 제거
  3. **안전망(Fallback)**: 피드/배너 광고 숨김 + 잔여 동영상 광고 자동 음소거·스킵
- **유튜브 내 "앱 열기" 버튼 및 설치 유도 배너 자동 숨김**
- **UI 숨김 모드 + 세 손가락 스와이프 제스처**
  - **설정 → UI 숨김** 또는 **세 손가락으로 화면을 위로 쓸어올리기**: 상단 URL 입력창 + 하단 이동창 숨김
  - **세 손가락으로 화면을 아래로 쓸어내리기**: 숨겨진 상단/하단 UI 다시 표시
- **설정 메뉴(톱니바퀴)**
  - 쇼츠 차단 ON/OFF 및 링크 처리 모드(**완전 차단** ↔ **일반 영상(`/watch?v=`)으로 자동 변환**)
  - 유튜브 광고 차단 (브레이브 방식) ON/OFF
  - UI 숨김 (제스처 조작법 안내 포함)
  - PC(데스크톱) 모드 전환
  - 캐시 삭제(로그인 유지) / 쿠키 포함 전체 초기화
- **실사용 편의 기능**
  - 화면 최상단에서 아래로 당겨 새로고침(Pull-to-Refresh) 지원
  - User-Agent `; wv` 제거로 구글/유튜브 로그인 정상 지원 및 쿠키 유지
  - `intent://` 가로채기로 기본 유튜브 앱으로 튕김 방지
  - 전체화면 영상 재생 시 자동 가로모드 및 상/하단 바 숨김

---

## 프로젝트 구조

```text
shorts_cut_browser/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/shortcut/browser/
│       │   ├── MainActivity.kt      # WebView 브라우저, 세 손가락 UI 숨김 제스처, 전체화면, 설정 UI
│       │   ├── ShortsBlocker.kt     # 유튜브 쇼츠 차단 CSS/JS 및 URL 필터 엔진
│       │   ├── AdBlocker.kt         # 브레이브 방식 광고 차단(json-prune/네트워크/DOM) + 앱 열기 숨김
│       │   └── Prefs.kt             # SharedPreferences 설정 저장
│       └── res/                     # 레이아웃, 다크 테마, 아이콘 리소스
├── build.gradle.kts
├── settings.gradle.kts
├── local.properties                 # 로컬 Android SDK 경로
└── gradlew.bat                      # Gradle 9.9.3 래퍼
```

---

## 개발 환경

- **언어 / UI**: Kotlin + Android ViewBinding (XML) + Android `WebView` (`androidx.webkit`)
- **Gradle / AGP**: Gradle `9.9.3` / Android Gradle Plugin `9.5.3`
- **SDK**: `minSdk 26` / `compileSdk 35` / `targetSdk 35` (Android 8.0+ 지원, 갤럭시 노트10 Android 12 호환)
- **환경변수 (Windows 사용자 환경변수)**
  - `ANDROID_HOME=D:\Android\Sdk`
  - `JAVA_HOME=D:\D_Programs\AndroidStudio\jbr` (OpenJDK 25)

---

## 빌드 방법

### 1. 터미널(PowerShell)에서 Debug APK 빌드

프로젝트 루트(`d:\D_Develop\shorts_cut_browser`)에서 실행합니다.

```powershell
.\gradlew.bat assembleDebug
```

- 빌드 결과물: `app\build\outputs\apk\debug\app-debug.apk`
- (편의용 복사본: `ShortsCut-v1.2.0-debug.apk`)

### 2. Android Studio에서 빌드

1. Android Studio에서 `d:\D_Develop\shorts_cut_browser` 폴더 열기
2. Gradle Sync 완료 후 상단 메뉴 `Build` → `Build Bundle(s) / APK(s)` → `Build APK(s)`

---

## 기기 설치 방법

### 방법 A: APK 파일 직접 설치 (권장)
1. `ShortsCut-v1.2.0-debug.apk` (또는 `app\build\outputs\apk\debug\app-debug.apk`)를 스마트폰으로 복사
2. 폰의 파일 앱에서 APK 실행 후 **"출처를 알 수 없는 앱 설치"** 허용하여 설치

### 방법 B: USB 연결 후 ADB 설치
```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

---

## 유지보수 팁

- 쇼츠 차단 규칙 수정: `app/src/main/java/com/shortcut/browser/ShortsBlocker.kt` (`SHORTS_HIDE_CSS`, `sweepDom()`)
- 광고 차단 / 앱 열기 숨김 규칙 수정: `app/src/main/java/com/shortcut/browser/AdBlocker.kt`
