# KorailMacro

코레일 예매를 도와주는 개인용 Android 앱입니다. 소스와 업데이트 저장소 모두 공개입니다.

공통 규칙은 전역 지침을 따릅니다. 이 파일에는 이 프로젝트 고유의 내용만 적습니다.

## 먼저 읽을 것
- 이 파일의 "현재 상태"
- 그 외 문서: `README.md`, `TESTING.md`, `docs/RELEASE.md`

## 명령
- 테스트와 검사: `./gradlew.bat assemblePreview testDebugUnitTest lintPreview`
- 기기 테스트: `./gradlew.bat connectedPreviewAndroidTest` (전용 테스트 에뮬레이터에서만)
  - 에뮬레이터 `korail-test`(Android 14)를 새로 만든 직후에는 알림 권한 팝업 때문에 화면 테스트가 실패합니다. 테스트 앱 두 개를 `adb install -r -t`로 설치하고 `adb shell pm grant com.korailmacro.app.preview android.permission.POST_NOTIFICATIONS` 뒤 `adb shell am instrument -w com.korailmacro.app.preview.test/androidx.test.runner.AndroidJUnitRunner`로 실행합니다.
- 빌드: `./gradlew.bat assembleDebug`, `./gradlew.bat assembleRelease`
- 게시: `./scripts/publish-android-update.ps1 -Notes "..."` (사용자가 "배포 시작해"라고 할 때만. 먼저 `-DryRun`)

## 새 작업 폴더 준비
- Git에서 제외되어 복사해야 할 파일: 없음 (`ANDROID_HOME`, `JAVA_HOME` 사용)
- 처음 한 번 실행할 명령: 없음

## 완료 조건
- `assemblePreview`, `testDebugUnitTest`, `lintPreview` 통과
- 실제 코레일 예매는 자동 테스트로 확인할 수 없어 사용자가 확인

## 구조 규칙
- `versionName`은 `x.y.z`, `versionCode`는 `x*10000 + y*100 + z`로 맞춥니다.
- 코레일 로그인 정보와 텔레그램 토큰은 코드, 문서, 로그에 남기지 않습니다.

## 사용자 결정 사항 (바꾸기 전에 반드시 확인)
- 서명키 `signing/korail-macro.jks`와 서명 비밀번호를 공개 저장소에 그대로 둡니다. 키를 바꾸면 기존 사용자가 앱을 지우고 다시 설치해야 하기 때문입니다. 다른 앱에 이 키를 쓰지 않습니다. (2026-10-26, 2026-11-05 재확인)
- 새 버전 확인은 지금처럼 [설정] → [업데이트]를 누를 때만 합니다. (2026-11-14)
- 앱으로 돌아올 때 지난 날짜·시각을 현재로 고치고 열차 선택을 초기화하는 동작은 그대로 둡니다. (2026-11-14)
- 화면 확인용 에뮬레이터를 이 PC에 설치해 써도 됩니다. (2026-11-14)
- 인증서 회귀 테스트는 인증서 파일 없이 구성하고, 2.0.2는 게시 후 휴대폰 확인을 진행합니다. (2026-11-14 사용자 승인) *(종료, 2026-12-09)*
- UI 개선은 `main`과 분리된 `ui-improvements` 브랜치에 모으고 사용자가 지시할 때만 `main`에 합칩니다. (2026-11-14) *(종료, 2026-12-09 — PR #18 `main` 통합 완료)*
- UI 개선 묶음은 2.0.3(20003)으로 빌드해 직접 설치 확인하고, 다음 핫픽스는 2.0.4 이상으로 냅니다. (2026-11-14) *(종료, 2026-12-09 — v2.0.4 게시 완료)*
- 게시된 2.0.2의 비밀번호·토큰 가리기 문제는 2.0.3에서만 고칩니다. (2026-11-14) *(종료, 2026-12-09)*
- 2.0.3을 최종본으로 삼고 `feat/ui-layout` 끝 커밋 `3c2b628` 그대로 둡니다. (2026-11-27) *(종료, 2026-12-09 — v2.0.4 게시로 대체)*
- 코레일 조회·예약 HTTP 403(-2000) 수정은 2.0.4(20004)로 `main` 병합·태그·게시 후 휴대폰에서 [설정] → [업데이트]로 직접 설치해 확인합니다. (2026-12-08 사용자 승인) *(종료, 2026-12-09 — 실기 확인 완료)*

## 현재 상태
- 목표: 2.0.5 코레일-SRT 통합 역 5개 추가(이슈 #24) 및 운행 불가 구간·조건 불일치 조회 실패 사유 표시·자동 예약 즉시 중지(이슈 #26) 배포 준비 완료
- 담당 AI(구독/모델), 브랜치, 커밋: Gemini (Paseo 총괄), `main` (`release/2.0.5` 반영 후 태그 `v2.0.5`)
- 확인한 것: PR #25·#27 구현(Opus 5.5) 및 교차 검증(GPT-6.2-Sol) 완료, 사용자 휴대폰에서 Preview APK 실기기 테스트 정상 확인(2026-12-11), `assemblePreview testDebugUnitTest testReleaseUnitTest lintPreview assembleRelease` 및 `publish-android-update.ps1 -DryRun` 확인
- 확인하지 못한 것: 2.0.5 정식 공개 게시 및 게시 후 앱 내 업데이트 확인
- 다음 할 일: 사용자 승인("배포 시작해") 시 `v2.0.5` 공개 게시 및 공개 저장소 열린 이슈(#5, #8, #15, #16) 안내 정리
