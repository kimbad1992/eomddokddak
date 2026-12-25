# 엄똑딱

샤오미 18 프로 맥스(Android 16/17 · HyperOS 4.0)에 최적화된 **타이머 & 알람** 앱입니다.

## 주요 기능

### 타이머 (진동 전용)
- **진동 세기 조절 (`10% ~ 100%`)** 및 패턴 4종(**리듬**, **심장박동**, **강한 연속**, **커스텀**)
- **터치 진동 커스터마이저 ("톡톡 톡 토옥")**: 패드를 짧게 톡 / 길게 토옥 눌러 밀리초 파형을 실시간 녹음·저장
- 무한 순환 3단 시·분·초 드럼 휠 피커(중앙 숫자 탭 시 키보드 직접 입력 전환) 및 빠른 프리셋(`1분` ~ `30분`)

### 알람 · 기상 미션 · 데드라인
- **알람별 소리 + 진동 독립 설정**:
  - **내장 기본 알람음 2종(`기상 나팔`, `꼬끼오 기상`)** + **시스템 알람음** + **내 기기 음악/오디오 파일(`MP3`, `M4A`, `FLAC`, `WAV` 등)** 직접 선택 지원
  - **반복 구간 선택(A-B 루프)**: 선택한 음악에서 원하는 시작~끝 구간을 슬라이더 및 `±1초` 버튼으로 지정하면 알람을 끄기 전까지 해당 구간이 끊김 없이 무한 반복 재생 (`USAGE_ALARM` + 3초 페이드인)
  - 진동 ON/OFF 및 알람별 진동 세기·패턴·커스텀 진동 지원
- **요일 반복 · 라벨 · 스누즈**: `월~일` 반복(평일/주말/매일/1회성), 라벨, 스누즈 간격(`끄기` / `3분` / `5분` / `10분`) 및 횟수 제한(`1회` / `3회` / `무제한`), 재부팅 자동 복구(`BOOT_COMPLETED`)
- **5종 기상 미션**:
  - **NFC 태그**: 특정 NFC 태그 UID 등록 또는 아무 태그 스캔으로 해제
  - **걸음 수 측정**: 실제 걸음 센서(`TYPE_STEP_DETECTOR` + 가속도계 폴백) 기반 목표 걸음 달성
  - **흔들기**: 가속도계 기반 휴대폰 흔들기
  - **수학 문제**: 잠금화면 내장 숫자 키패드로 사칙연산 풀이
  - **타일 기억력**: 3×3 / 4×4 격자 타일 순서 암기
- **데드라인 모드 (`+10/+15/+20/+30분`)**: 데드라인 전에는 미션 없이 자유롭게 스누즈 가능, 데드라인 시각 도달 시 스누즈가 잠기고 설정한 미션을 완료해야 해제
- **미션 편의·안전장치**: 미션 조작 중 20초 정숙(볼륨 자동 감쇠 + 진동 일시정지), 5초 길게 눌러 긴급 해제, 알람 카드 `▶` 원탭 라이브 체험 버튼
- **알람 기상 로그 & 전면 카메라 인증**: 알람 해제 시 스누즈 횟수 · 원래 예정 시각 대비 총 지연 분 · 정확한 기상 시각(시:분:초) · 수행한 미션과 함께 전면 카메라(`Camera2`)로 알람을 끈 사람을 촬영해 기상 로그 시트(`GlassomSheet`)에 자동 기록

### 권한 점검 · GitHub 자동 업데이트
- **실시간 권한 진단 (`⚙` 설정 버튼 & 알람 탭 배너)**:
  - 잠금화면 전체 화면 알람 (`USE_FULL_SCREEN_INTENT`)
  - 다른 앱 위에 표시 (`SYSTEM_ALERT_WINDOW`)
  - 배터리 최적화 제외 / 백그라운드 깨우기 (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)
  - 전면 카메라 기상 인증 촬영 (`CAMERA`)
  - 알 수 없는 앱 설치 (`REQUEST_INSTALL_PACKAGES`)
  - 샤오미 HyperOS 팝업 권한 및 자동 시작 바로가기
- **GitHub Releases 자동 업데이트**:
  - `kimbad1992/eomddokddak` 최신 릴리즈(`releases/latest`)를 앱 시작 시 자동 확인(3시간 주기, 설정에서 수동 전환 가능)
  - 새 SemVer 태그 감지 시 릴리즈 노트 표시 → 스트리밍 APK 다운로드(선택적 `SHA256SUMS` 무결성 검증) → 인앱 `FileProvider` 설치 화면 자동 실행

### GlassomUI 3.5.0 · 공식 Android 키트 및 샤오미 18 프로 맥스 특화 기능
- **GlassomUI 3.5.0 공식 Android 키트 (`dev.glassomui.GlassomTokens` + `GlassOptics` + `GlassomScene` + `GlassomComposeKit`)**:
  - `export.py android`로 내보낸 공식 4개 파일을 무수정 통합하고 `check-native.mjs --platform android` 정적 정합성 린터(위반 0건 · 경고 0건)를 통과
  - 4-셰이더 AGSL 파이프라인(`sharp` / `mist 2.35dp` / `frosted 9.5dp` / `illumination 5.2dp`) + `LocalGlassomLayerDepth` 자동 2단 프로스티드 레이어링(기본 1중 카드/도크 `22%` 초투명, 최상단 `GlassomSheet` `+22%` 프로스티드, 카드 내 중첩 버튼 `+14%` 프로스티드)
  - 공식 Prism 컨트롤 전면 적용: `GlassomSwitch`(Prism Eclipse 크리스털 토글 + 탄성 신축), `GlassomSlider`(0-할당 `6.2dp` 해석적 벡터 레일 + 크리스털 렌즈), `GlassomPillNav`(Prism `Role.SELECTION` 활성 탭 렌즈), `GlassomButton(Primary)`·`GlassomChoicePill`(틴트 리퀴드 글래스)
- **9종 테마**: 초투명 라이트 글래스(**`크리스탈`**, 기본값 · `22%` 불투명도) + 다크 글래스(**`다크 글래스`**) + 테마별 전용 광학 배경 컬러 리퀴드 글래스 5종(`오로라`, `선셋`, `에메랄드`, `사쿠라`, `사파이어`) + 미니멀리즘 단색 2종(`모노 블랙`, `모노 화이트`)
- **하이퍼 아일랜드(Hyper Island)**: 타이머 진행/완료 및 알람 울림/스누즈 실시간 캡슐·카드 (`Android 16+ Live Updates` + `miui.focus.param`)
- **후면 디스플레이(`976×596`)**: 표준 Android `DisplayManager` + `ActivityOptions.setLaunchDisplayId` 기반 전용 가로 UI (`RearTimerActivity`, GlassomUI 3.5.0 `GlassomBackdrop` 적용 및 미션 필수 알람 시 후면 우회 해제 차단)

## 빌드 및 실행

- **요구 환경**: JDK 21, Android SDK Platform 36 (`compileSdk = 36`, `minSdk = 31`)
- **테스트 & 디버그 APK 빌드**:
  ```bash
  ./gradlew testDebugUnitTest assembleDebug
  ```
- **ADB 설치**:
  ```bash
  adb install -r -g app/build/outputs/apk/debug/app-debug.apk
  ```

### GitHub Releases 자동 업데이트 배포 방법
1. `app/build.gradle.kts`의 `versionCode`와 `versionName`(예: `"1.1.0"`)을 올리고 APK를 빌드합니다.
2. GitHub 저장소에서 `v1.1.0` 태그로 새 Release를 생성하고 빌드된 `.apk` 파일을 첨부합니다(선택적으로 `SHA256SUMS` 파일도 함께 첨부 가능).
3. 기존 설치된 앱의 `⚙` 설정 창 또는 다음 앱 실행 시 자동으로 새 버전을 감지해 인앱 업데이트를 안내합니다.

### HyperOS 권장 설정
- 앱 상단 `⚙` 버튼 → **알람 · 백그라운드 깨우기 권한** 4항목 및 **HyperOS 팝업 권한 / 자동 시작** 허용
- `설정 > 알림 및 상태 표시줄 > 하이퍼 아일랜드`에서 **엄똑딱** 활성화
