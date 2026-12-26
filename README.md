# Xbox Cloud RP6

Retroid Pocket 6(RP6) 전용 Xbox Cloud Gaming / Remote Play 앱. 가로 전체화면 WebView로
[xbox.com/play](https://www.xbox.com/play)(클라우드) 또는
[xbox.com/remoteplay](https://www.xbox.com/remoteplay)(리모트 플레이)를 열고,
내장 패드를 그대로 전달합니다.

## 클라우드 / 리모트 플레이 전환
화면 오른쪽 위 "클라우드/리모트" 버튼 또는 설정(⚙)에서 전환합니다.
마지막 모드가 저장돼 다음 실행 때 그대로 열립니다.

리모트 플레이는 본인 Xbox 본체에 설치된 게임을 실행합니다(FC 27 등 클라우드에
없는 게임용). 본체에서 설정 > 기기 및 연결 > 원격 기능을 켜고, 전원 모드는
절전(Sleep)으로 두고, 같은 Microsoft 계정으로 로그인하세요.

## 설치
1. [Releases](../../releases)에서 최신 `xbox-cloud-rp6.apk` 다운로드
2. RP6 파일 관리자에서 탭 → "알 수 없는 앱 설치 허용" 켜기 → 설치
3. 실행 후 Microsoft 계정 로그인 (Game Pass 구독 필요)

## 자동 업데이트
앱 실행 시 GitHub Releases에서 새 버전을 확인합니다(설정에서 끌 수 있음).
새 버전이 있으면 알림이 뜨고, "다운로드 후 설치"를 누르면 APK를 받아
설치 화면을 엽니다. 완전 자동 설치는 Android가 막아서 마지막 설치 탭은 필요합니다.
설정(오른쪽 위 ⚙)에서 "지금 업데이트 확인"도 가능합니다.

## 설정 (오른쪽 위 ⚙)
- 해상도/화질: 자동 / 720p 우선·저지연(모바일 UA) / 1080p 우선 / 1080p HQ 우선
  (UA 힌트 방식, 최종 해상도는 Xbox 서버와 네트워크가 결정)
- 저지연 모드: 최대 주사율 유지 + 하드웨어 가속 (FC 27용)
- 스트림 상태 표시: 현재 스트림 해상도 오버레이
- Lossless Scaling: dll 가져오기/배율 설정 저장만 가능. WebView 안에서는
  프레임 생성을 직접 적용할 수 없어 실제 적용은 외부 LSFG-Android 앱이
  필요합니다(약 50~80ms 지연 추가, 턴제 게임용). 본인 구매한 Lossless.dll만 사용하세요.

## 빌드
Gradle 없이 빌드합니다. OpenJDK 17 + Android SDK(platforms;android-34,
build-tools;34.0.0)가 필요합니다.

```bash
export ANDROID_HOME=~/workspace/android-sdk
bash build.sh
```

`debug.keystore`는 저장소에 포함되지 않습니다. 없으면 build.sh가 새로 만들지만,
서명이 달라지면 기존 설치본 위에 업데이트 설치가 안 됩니다.

## 릴리스 방법
`release/version.txt`, `release/notes.md`, `release/xbox-cloud-rp6.apk.b64`
(서명된 APK의 base64)를 갱신해 push하면 GitHub Actions가 릴리스를 만듭니다.

## Better xCloud (v1.6부터)
오픈소스 [Better xCloud](https://github.com/redphx/better-xcloud) 스크립트
(v6.7.14-beta, MIT 라이선스, © redphx)를 앱에 번들해 페이지 시작 시점
(document-start)에 주입합니다. 설정(⚙)에서 켜고 끌 수 있으며 기본은 켜짐입니다.
켜면 게임 화면 메뉴에서 해상도(클라우드/리모트 각각), 코덱 프로필, 최대
비트레이트, 스트림 통계 등을 조절할 수 있습니다. 라이선스 전문은
`assets/LICENSE-better-xcloud.txt`에 있습니다. Xbox 사이트가 바뀌면 스크립트가
깨질 수 있으니, 문제가 생기면 설정에서 끄세요.
