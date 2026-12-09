<!-- translated-from: README.md @ bc8ca1188ddf -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

[Mika](https://github.com/wangzan101/Mika)를 기반으로 한 Android AI 자동화 도우미입니다. 게임 제어 보정, Jev 판단, 수동 터치 녹화와 자연어 재생을 지원합니다.

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Türkçe](README.tr.md)

**0.1.58**은 컴파일된 로컬 시각 매칭, 불변 프레임 및 오래된 결정 차단, 사이드바의 게임 자동화 바로가기, 재현 가능한 속성 테스트를 추가합니다. 특정 데스크톱 연산은 100배 이상 빠르지만 전체 앱, 실제 게임 P95, 코드 절반 삭제, 무한 범위 증명은 확인되지 않았습니다. [측정과 검증 범위](../LXGAMEQA_ASSURANCE.md) 및 [로컬 제어 설정](../LXGAMEQA_LOCAL_REALTIME.md)을 참고하세요.

## 개요

채팅, 휴대폰 제어, 브라우저, 기억, 파일과 샌드박스를 유지하며 게임별 녹화를 추가했습니다. 이동을 유지하면서 점프하거나 공격할 수 있습니다. 앱 아이콘은 제공된 주 마크, 시작 화면은 전체 그림을 사용합니다.

Mika 정보, AI 통화, WeChat, 능동 기능, 시작 시 개인 도우미, 오픈소스 라이선스 설정 항목은 숨깁니다. 기존 코드와 저장 설정은 유지합니다. 원본 앱 업데이트는 비활성화했으며 새 업데이트 주소는 없습니다.

## 시작하기

제공 APK를 설치하거나 소스에서 빌드합니다. 도구 호출을 지원하는 주 모델과 [휴대폰 제어](../setup-guide.en.md)를 설정하고, 업그레이드 후 helper 또는 Shizuku 서비스를 다시 시작합니다. 게임 자동화에서 프로젝트, 게임, 화면 방향을 선택합니다. 수동 녹화에는 Jev가 필요 없습니다.

최소 설치 API는 29(Android 10)입니다. 휴대폰 제어에는 추가 조건이 있으며 기존 안내는 Android 12+, 독립 백그라운드 화면 포커스는 Android 14+를 권장합니다. 샌드박스는 arm64 전용입니다.

## 게임 자동화와 Jev

실제 배치에 맞춰 조이스틱 중심·반경과 버튼을 보정하고 모델의 판단 모드에서 자신의 Jev 주소를 설정합니다. `skill`은 짧은 동작, `move`는 방향 유지, `adaptive`는 관찰과 단기 동작, `realtime`은 이동 중 판단 갱신, `probe`는 입력 없는 관찰입니다. 먼저 관찰 테스트를 하고 횟수와 시간을 제한해 실행합니다.

System One은 Bearer 인증과 `state`를 사용합니다. 이미지 판단에는 구조화 이미지와 여러 질문 지원이 필요하며 키나 게이트웨이는 포함하지 않습니다. 주 모델은 `phone_game_profiles`, `phone_game_run`을 호출하고 Jev는 엔진 내부에서 판단합니다. 별도의 `jev` 도구가 아니며 프레임별 응답을 보장하지 않습니다. [연속 제어](../dev/lxgameqa-realtime-control.md).

## 녹화하고 이름으로 재생

프로젝트에서 가상 화면 재생을 허용하고 고유 이름과 시작 상태를 입력합니다. 기본 화면의 떠 있는 버튼으로 수동 터치를 녹화하고 저장합니다. 편집, 삭제, JSON 가져오기·내보내기를 지원하며 이전 녹화와 프로젝트 권한도 유지합니다.

도우미의 가상 화면에서 같은 시작 상태와 배치를 준비한 뒤 이름으로 재생을 요청합니다. AI가 실제 ID와 `virtualScreenReplay`를 확인하고 `phone_game_replay`를 호출합니다. 채팅은 현재 작업의 가상 화면을 재사용하고 필요하면 안전하게 게임을 엽니다. 먼저 같은 작업의 `phone_launch_app`으로 시작 상태를 준비할 수 있습니다. 설정 재생은 기록된 크기와 밀도로 전용 화면을 만듭니다. 한 손가락으로 준비하는 미리보기를 표시하며 매 회 시작 지점을 확인합니다. 페이지를 나가도 계속되고 완료 후 결과를 확인하여 닫습니다. 준비와 결과 확인은 5분 후 종료됩니다. 배치 검사, 실제 이벤트 진행률과 로컬 보고서를 추가했으며 사용자 결과 표시와 입력 전송은 구분됩니다. 이미지나 Jev는 필요 없습니다. 알림 또는 설정에서 중지하세요. 기본 화면에서 준비했다면 Home으로 백그라운드로 보낸 뒤 재생합니다. 사용자나 다른 작업의 게임을 강제로 이동하지 않습니다. `phone_game_stop` 후 수동 중지는 설정에서 다시 허용해야 합니다.

최대 세 터치, 녹화 120초·6000이벤트, 재생 열 번·총 120초입니다. helper가 유일한 직접 연결 Type-B 장치를 읽을 수 있어야 합니다. `replay_complete`는 입력 전달만 확인하며 `gameplayVerified=false`입니다. [녹화 안내](../LXGAMEQA_RECORDING.md)。

## 저장된 게임 테스트와 Poco

0.1.56은 채팅 없는 직접 실행, 타입 매개변수와 프리셋, 사람이 확인한 적용 범위, 저장된 후보에서 제한된 Jev 인계를 추가합니다. 결정적 실행은 모델 요청이 0회입니다. 이미지와 Adaptive에는 명시적인 AI 허용 및 공통 제한이 필요합니다. 검증 실패와 부분 입력 후에는 자동 복구하지 않습니다.[저장 흐름 안내](../LXGAMEQA_SAVED_FLOWS.md)를 참고하세요.

0.1.55는 프로젝트별 게임 테스트 화면을 추가합니다. 녹화로 시작 조건과 독립적인 예상 결과를 저장한 뒤 채팅에서 작업 가상 화면으로 실행합니다. 변수, 노드 탭, 조건 대기, 녹화 스킬, 제한된 Jev 선택을 조합할 수 있습니다. 반복에는 초기화와 시작 상태 검증이 필요합니다. 누락되거나 오래되거나 모호하거나 미바인딩된 증거는 미검증으로 남으며, 입력 완료만으로 통과하지 않습니다.

Poco 읽기는 확인된 Unity TCP와 Cocos JS/Creator WebSocket 프로토콜을 지원합니다. 게임 테스트 빌드가 패키지·화면·작업 식별 노드를 제공해야 합니다. 이는 Poco 기본 속성이 아닌 연동 규약입니다. 프로젝트 지식, 영구 진행 상태, 설정 해시, 독립 검증, 수동 결과 표시, 비교 지표, 증거 ZIP 내보내기를 지원합니다. 중단된 입력은 자동 재개하지 않습니다. 증거에는 화면과 노드 텍스트가 포함될 수 있고 선택된 상태는 설정한 판단 모델로 전송됩니다.[테스트 및 Poco 안내](../LXGAMEQA_GAME_TESTING.md)를 참고하세요.

## 소스 빌드

JDK 17, Android SDK Platform 36, Gradle Wrapper 8.11.1과 SDK 경로를 준비합니다.

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS는 `./gradlew :app:assemblePerf`입니다. perf는 디버그 불가이며 로컬 debug/test 인증서를 사용합니다. 원본 정식 서명과 다르고 새 컴퓨터의 서명으로 데이터 보존 덮어쓰기가 가능하다고 가정하면 안 됩니다. 출력은 app/build/outputs/apk/perf/입니다. [빌드 안내](../LXGAMEQA_BUILD.md).

## 검증과 제한

0.1.52 APK의 소스는 `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`입니다. 선택한 core JVM 165개, Android JVM 42개 테스트와 리소스·서명·정렬·무결성 검사에 통과했습니다. 전체 저장소 테스트는 아닙니다. 실제 기기·에뮬레이터·게임 검증은 수행하지 않았으며 사용자가 확인합니다.

Jev realtime/probe 및 adaptive는 첫 프레임을 최대 5초 재시도하고 캡처 진단을 보고합니다. 실제 기기에서는 여전히 `frame_unavailable`이 발생할 수 있습니다. Jev는 관찰 경로에 의존하지만 가상 화면 녹화 재생에는 이미지가 필요 없습니다. 같은 게임, Android 사용자와 정확한 논리 크기가 필요합니다. 원본 녹화와 가상 화면의 자연 회전은 달라도 되며 재생 중 회전이나 대상 변경 시 중지합니다. 시작 상태와 무작위 요소로 결과가 달라집니다. 이미지는 설정한 Jev로 전송하며 녹화에 키·영상·이미지는 없습니다. 삭제 전 내보낼 수 있습니다.

## 문서

[녹화](../LXGAMEQA_RECORDING.md) · [연속 제어](../dev/lxgameqa-realtime-control.md) · [짧은 동작](../dev/lxgameqa-game-automation.md) · [빌드](../LXGAMEQA_BUILD.md) · [배포 기록](../LXGAMEQA_RELEASE_0.1.52.md) · [변경](../../LXGAMEQA_CHANGES.md) · [구조](../dev/architecture.md)

모델 및 내장 지식 목록은 영어·간체 중국어 README를 참고하십시오. 기존 Mika 문서의 설정 항목은 본 버전과 다를 수 있습니다.

## 기여

[이 저장소](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)에 버전, 기기, Android, 요청과 결과를 보고하며 첨부의 인증 정보와 개인정보는 제거합니다. 기술 계약을 유지하거나 마이그레이션을 설계하고 테스트·문서를 갱신합니다. 생성 목록은 `./gradlew updateReadme`로, 번역과 지문은 함께 갱신합니다.

## 라이선스와 감사

wangzan101의 Mika 커밋 `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d`(0.1.49/50) 기반의 맞춤 버전입니다. 그림은 맞춤 작업용으로 제공되었습니다. [Apache-2.0](../../LICENSE), [NOTICE](../../NOTICE), [타사 고지](../../licenses/THIRD_PARTY_NOTICES.md)를 유지합니다. 호환성을 위해 `com.wangzan101.mika`, 패키지, 클래스, 도구, 저장 경로와 프로토콜 키를 유지합니다. 현재 0.1.54/55입니다.
