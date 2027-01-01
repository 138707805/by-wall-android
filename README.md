# BY Wall

범용 비서실 벽([wall.html](https://ai-company-hq-3y8.pages.dev/wall.html))을 갤럭시 배경화면으로 띄우는 초경량 안드로이드 앱입니다. 광고, 분석 SDK, 외부 라이브러리가 없습니다.

## 설치 (3단계)

1. **다운**: 폰에서 [Releases](https://github.com/138707805/by-wall-android/releases)의 `by-wall.apk`를 내려받습니다.
2. **열기/설치**: 받은 파일을 열고, "출처를 알 수 없는 앱" 안내가 나오면 허용한 뒤 설치합니다.
3. **「배경화면으로 적용」**: 앱을 열어 로그인하고 큰 버튼을 누릅니다.

## 사용법 (v1.1.0)

앱 화면 **아래(엄지 영역)**에 버튼이 항상 같은 자리·같은 순서로 고정되어 있습니다.

- **「배경화면으로 바로 적용」** (가장 큰 민트 버튼): 로그인 여부와 상관없이 항상 있습니다. 누르면 시스템 미리보기가 열리면 적용을 누릅니다. 기기가 바로 가기를 지원하지 않으면 라이브 배경화면 목록이 열리니, 거기서 **BY Wall**을 선택합니다.
- **「범용 비서실 로그인 (실시간 연동)」** (그 바로 위 테두리 버튼): HQ 화면에서 코드를 입력합니다.
  - 로그인 화면은 위 안내 한 줄 + 가운데 HQ 화면 + 아래 고정 바 **[닫기] [배경화면 적용]** 으로 되어 있습니다. 로그인 전에도 아래 **[배경화면 적용]** 을 언제든 누를 수 있어 조직도 화면에 갇히지 않습니다.
  - 로그인이 확인되면 위 안내가 **「로그인 완료 ✅ 아래 버튼으로 적용하세요」**로 바뀝니다.
  - 아래 **[배경화면 적용]** 을 누르면 쿠키를 저장한 뒤 배경화면 설정 화면을 열고, 거기서 돌아오면 메인 화면으로 복귀합니다.
- **「절전 제외 켜기」**: 이미 배경화면이 적용됐고 절전 제외가 꺼져 있을 때만 맨 위에 나타납니다. 누르면 끝입니다.

메인 화면 위쪽에는 로그인 상태와 배경화면 적용 상태가 두 줄로 표시됩니다.

벽의 버튼은 홈 화면의 **빈 곳**에서 누르세요. 두 번 탭하면 권한대행이 전환됩니다.

## 권한

| 권한 | 쓰는 곳 |
|---|---|
| `INTERNET` | 벽과 로그인 화면을 불러옵니다 |
| `ACCESS_NETWORK_STATE` | WebView가 네트워크 연결 상태를 압니다 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 「절전 제외 켜기」를 눌렀을 때만 시스템 창을 띄웁니다 |

로그인 쿠키는 폰의 앱 저장소에만 있고 HQ 외에는 보내지 않습니다.

## 빌드

필요한 것: JDK 17, Gradle 8.7, Android SDK(`platforms;android-34`, `build-tools;34.0.0`)

```bash
gradle --no-daemon assembleRelease
```

결과물은 `app/build/outputs/apk/release/app-release.apk`입니다. 아래 환경변수 네 개가 모두 있으면 릴리스 키로, 하나라도 없으면 debug 키로 서명합니다.

`BYWALL_KEYSTORE`(키스토어 파일의 절대 경로), `BYWALL_STORE_PASSWORD`, `BYWALL_KEY_ALIAS`, `BYWALL_KEY_PASSWORD`

### CI

`.github/workflows/build-apk.yml`이 `main` push·PR·수동 실행(`workflow_dispatch`)마다 자동으로 돕니다. 같은 내용의 원본이 `ci/build-apk.yml`에 있습니다.

- `main`에 push하면 서명된 `by-wall.apk`가 Release `v1.1.0`에 올라갑니다(`v1.1.0`이 이미 있으면 파일만 덮어씁니다). PR 빌드는 debug 키로 서명하고 릴리스하지 않습니다.
- 서명 키는 Actions 캐시(`bywall-release-keystore-v1`)에 보관하고, 없으면 `keytool`로 새로 만듭니다. 비밀번호는 저장소 Secrets의 `BYWALL_STORE_PASSWORD`를 쓰고, 없으면 워크플로에 적힌 기본값을 씁니다.
- 서명 키 캐시가 7일 동안 쓰이지 않아 GitHub가 지우면 다음 빌드는 **새 키**로 서명됩니다. 그러면 기존 앱 위에 덮어 설치할 수 없어 앱을 지우고 다시 설치해야 합니다.

## 구조

```
app/src/main/java/com/bywall/app/
  BYWallService.java   배경화면 서비스: WebView를 서피스에 그리고 터치를 전달
  LoginActivity.java   HQ 로그인 화면(위 안내·가운데 WebView·아래 고정 바), 로그인 감지
  MainActivity.java    항상 고정된 하단 버튼: 로그인 · 배경화면 바로 적용 · 절전 제외
  Web.java             공통 주소, WebView 설정, 세션 확인
app/src/main/res/      화면, 문자열, 벡터 아이콘
ci/build-apk.yml       GitHub Actions 워크플로 원본
```

## 한계

- **실기기에서 아직 확인하지 않았습니다.**
- 소프트웨어 렌더링이라 WebGL과 동영상은 나오지 않습니다. 벽에 계속 움직이는 애니메이션이 있으면 보이는 동안 약 30fps로 그리므로 배터리를 더 씁니다.
- 홈 화면의 앱 아이콘을 눌러도 그 자리의 터치가 벽에 함께 전달될 수 있습니다.
- 갤럭시의 "두 번 눌러 화면 끄기"가 켜져 있으면 두 번 탭과 겹칩니다. 홈 화면 설정에서 끄세요.
- 배경화면에서는 글자를 입력할 수 없고, `confirm()` 같은 확인 창은 뜨지 않습니다(취소로 처리).
