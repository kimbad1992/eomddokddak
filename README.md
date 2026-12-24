# 엄똑딱

샤오미 18 프로 맥스(Android 16/17 · HyperOS 4.0)에 최적화된 **리퀴드 글래스 & 미니멀리즘 진동 전용 타이머** 앱입니다.

## 주요 기능

- **진동 전용 알림 & 세기 조절 (`10% ~ 100%`)**
  - X축 리니어 모터 진폭 제어(`VibrationEffect`)로 진동 세기를 세밀하게 조절하며, 슬라이더 조작 시 즉시 햅틱으로 체감할 수 있습니다.
  - 기본 패턴 3종(**리듬**, **심장박동**, **강한 연속**)과 **커스텀** 패턴을 지원합니다.
- **터치 진동 커스터마이저 ("톡톡 톡 토옥")**
  - `만들기` 버튼을 눌러 터치 패드를 짧게 톡 / 길게 토옥 누르면 실시간 진동과 함께 밀리초 단위 파형이 타임라인에 기록·저장됩니다.
- **7종 테마 (리퀴드 글래스 5종 + 미니멀 단색 2종)**
  - **리퀴드 글래스**: `오로라`, `선셋`, `에메랄드`, `사쿠라`, `사파이어` (테마별 고유 애니메이션 배경 및 카드 유리 틴트 반영)
  - **미니멀리즘 단색**: `모노 블랙` (순수 OLED 블랙), `모노 화이트` (매트 화이트 + 라이트 상태바 자동 전환)
- **샤오미 18 프로 맥스 특화 기능**
  - **하이퍼 아일랜드(Hyper Island)**: Android 16+ Live Updates(`Notification.ProgressStyle`, `setShortCriticalText`) 및 HyperOS `miui.focus.param` 연동
  - **후면 디스플레이(`976×596`)**: 표준 Android `DisplayManager` + `ActivityOptions.setLaunchDisplayId` 기반 전용 가로 UI(`RearTimerActivity`) 지원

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

### HyperOS 권장 설정
- `설정 > 알림 및 상태 표시줄 > 하이퍼 아일랜드`에서 **엄똑딱** 활성화
- `설정 > 앱 > 앱 관리 > 엄똑딱 > 배터리 절약 > 제한 없음`
