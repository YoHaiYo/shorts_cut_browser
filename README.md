# ShortsCut Browser

유튜브 접속 시 **쇼츠(Shorts) 영상을 자동으로 숨기고 차단**하는 안드로이드 네이티브(`Kotlin + WebView`) 브라우저 앱입니다.

---

## 주요 기능

- **유튜브 쇼츠 3중 차단**
  1. **DOM 숨김 (CSS + `MutationObserver`)**: 하단 Shorts 탭, 홈 피드 쇼츠 선반, 검색/추천 목록의 쇼츠 카드, 채널 내 Shorts 탭 및 필터 칩 실시간 숨김
  2. **클릭·SPA 라우팅 차단**: `/shorts/` 링크 클릭 및 유튜브 SPA 페이지 전환 가로채기
  3. **네이티브 URL 차단 (`WebViewClient`)**: 주소창 입력·외부 링크를 통한 `/shorts/` 진입 차단
- **상단 `쇼츠차단 ON/OFF` 원터치 토글** 및 **하단 실시간 차단 카운터**
- **설정 메뉴(톱니바퀴)**
  - 쇼츠 링크 처리 모드: **완전 차단(기본)** ↔ **일반 영상(`/watch?v=`)으로 자동 변환**
  - PC(데스크톱) 모드 전환
  - 캐시 삭제(로그인 유지) / 쿠키 포함 전체 초기화
- **실사용 편의 기능**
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
│       │   ├── MainActivity.kt      # WebView 브라우저, 전체화면, 설정 UI, JS 브릿지
│       │   ├── ShortsBlocker.kt     # 유튜브 쇼츠 차단 CSS/JS 및 URL 필터 엔진
│       │   └── Prefs.kt             # SharedPreferences 설정 저장
│       └── res/                     # 레이아웃, 다크 테마, 아이콘 리소스
├── build.gradle.kts
├── settings.gradle.kts
├── local.properties                 # 로컬 Android SDK 경로
└── gradlew.bat                      # Gradle 9.9.3 래퍼
```

---

## 개발 환경

- **언어 / UI**: Kotlin + Android ViewBinding (XML) + Android `WebView`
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
- (편의용 복사본: `ShortsCut-v1.0.0-debug.apk`)

### 2. Android Studio에서 빌드

1. Android Studio에서 `d:\D_Develop\shorts_cut_browser` 폴더 열기
2. Gradle Sync 완료 후 상단 메뉴 `Build` → `Build Bundle(s) / APK(s)` → `Build APK(s)`

---

## 기기 설치 방법

### 방법 A: APK 파일 직접 설치 (권장)
1. `ShortsCut-v1.0.0-debug.apk` (또는 `app\build\outputs\apk\debug\app-debug.apk`)를 스마트폰으로 복사
2. 폰의 파일 앱에서 APK 실행 후 **"출처를 알 수 없는 앱 설치"** 허용하여 설치

### 방법 B: USB 연결 후 ADB 설치
```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

---

## 유지보수 팁

유튜브 모바일 웹 DOM 구조가 변경되어 새로운 형태의 쇼츠 영역이 노출될 경우, `app/src/main/java/com/shortcut/browser/ShortsBlocker.kt` 파일의 `SHORTS_HIDE_CSS` 및 `sweepDom()` 셀렉터만 추가한 뒤 다시 빌드하면 됩니다.
