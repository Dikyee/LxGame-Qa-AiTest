<!-- translated-from: README.md @ 2edbe665d104 -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

Mika를 기반으로 만든 Android 게임 테스트 도우미입니다. 자연어 작업, 수동 조작 녹화 및 가상 화면 재생을 지원합니다.

[Mika](https://github.com/wangzan101/Mika) · [APK 0.1.58](https://github.com/Dikyee/LxGame-Qa-AiTest/releases/tag/v0.1.58) · [English](../../README.md) · [简体中文](README.zh-CN.md)

## 기능

지속 메모리, 프로젝트별 녹화, 매개변수 테스트, 가르친 시각 규칙의 로컬 재사용, 연속 이동과 버튼 조작을 지원합니다. Jev 판단과 Poco 관찰은 선택 사항입니다. 채팅, 휴대폰 제어, 브라우저, 파일, 샌드박스를 유지합니다. LxGameQA 브랜드와 제공 이미지로 바꾸고 일부 설정을 숨겼습니다. Mika 자동 업데이트는 꺼져 있으며 수동으로 설치합니다.

## 시작하기

릴리스의 universal APK를 설치하고 자신의 주 모델 주소와 키를 설정합니다. 휴대폰 제어 설정을 완료하고 업데이트 뒤 helper와 사용하는 Shizuku 서비스를 재시작합니다. 게임 자동화에서 프로젝트, 게임, 방향을 선택한 후 짧은 녹화부터 시도합니다. 최소 Android 10이며 제어에는 추가 조건이 있습니다. 안내서는 Android 12+, 독립 백그라운드 화면 포커스에는 Android 14+를 권장합니다. Linux 샌드박스는 arm64만 지원합니다.

[Phone setup](../setup-guide.en.md)

## 사용 방법

주 화면에서 시작점을 준비하고 동작을 녹화·저장한 뒤 가상 화면 재생을 허용합니다. 도우미 화면에서 같은 시작 상태와 배치를 준비하고 이름으로 재생을 요청합니다. 프로젝트에서 직접 실행하고 설정이나 알림에서 중지할 수도 있습니다. 시작 조건과 독립 기대 결과를 저장한 테스트는 직접 또는 채팅으로 실행합니다. 결정적 단계는 실행 중 모델을 호출하지 않으며 시각·적응 단계는 AI 허용이 필요합니다. 입력 전달 완료는 테스트 통과를 의미하지 않습니다.

로컬 제어는 조작 보정과 시각 규칙 교육·확인이 필요하며 범용 학습 모델은 아닙니다. Jev는 결정 모드에서 설정하고 관찰을 확인한 뒤 제한된 제어를 실행합니다. System One은 Bearer와 `state`를 사용합니다. Poco는 호환 테스트 빌드와 식별 연동이 필요합니다. 내장 키는 없으며 선택 관찰은 설정한 서비스로 전송됩니다. 내보낸 증거에는 이미지나 노드 텍스트가 포함될 수 있습니다.

## 0.1.58 변경

익숙한 화면 매칭을 가속하고 오래되거나 중복된 프레임과 만료된 클라우드 지시를 거부합니다. 이미지 변경과 중지 오류를 보호하고 사이드바 진입점, 전달 코드 단순화, 재현 가능한 테스트를 추가했습니다. 가상 재생, 저장 테스트, Poco, 프리셋, 로컬 제어를 유지합니다. 일부 데스크톱 결과가 앱 전체 100배 또는 실제 게임 P95 200ms 미만을 증명하지는 않습니다.

[0.1.58](../LXGAMEQA_RELEASE_0.1.58.md)

## 소스 빌드

JDK 17, Android SDK Platform 36, 포함된 Gradle Wrapper를 사용합니다. 출력은 app/build/outputs/apk/perf/입니다. perf는 디버깅 불가이며 빌드 기기의 Android debug/test 서명을 사용합니다. 서명이 다르면 덮어쓰기 업데이트가 안 될 수 있습니다.

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS: `./gradlew` · [Build](../LXGAMEQA_BUILD.md)

## 검증과 제한

0.1.58 빌드, 리소스, 서명, 정렬, 무결성 검사를 통과했습니다. 관련 JVM 검사는 core 259 + Android 호스트 94개 통과. 전체에는 기존 core 53, Android 호스트 84개 실패가 남아 관련 기능에 영향을 줄 수 있습니다. 실기기·에뮬레이터·게임 검증은 사용자가 합니다. 캡처 실패, 랜덤 요소, 시작 상태 차이는 결과에 영향을 줍니다. 중지·배치 검사를 유지하며 삭제 전에 녹화를 내보내세요. universal APK는 0.1.58 / code 59, com.wangzan101.mika, 로컬 테스트 서명, arm64-v8a / armeabi-v7a / x86 / x86_64 지원입니다.

[Assurance](../LXGAMEQA_ASSURANCE.md)

## 문서

사용 및 기술 세부 사항은 아래 문서를 참조하세요. 생성된 지식·모델 프리셋 목록은 영어 또는 간체 중국어 README에 있습니다.

- [Recording / replay](../LXGAMEQA_RECORDING.md)
- [Saved flows](../LXGAMEQA_SAVED_FLOWS.md)
- [Tests / Poco](../LXGAMEQA_GAME_TESTING.md)
- [Local control](../LXGAMEQA_LOCAL_REALTIME.md)
- [Jev](../dev/lxgameqa-realtime-control.md)
- [History](../../LXGAMEQA_CHANGES.md) / [Architecture](../dev/architecture.md)

## 라이선스와 피드백

Mika 작성자는 wangzan101입니다. Apache-2.0, NOTICE, 타사 표기를 유지하며 호환성을 위해 패키지, 클래스, 도구, 프로토콜 키, 저장 경로의 Mika 이름을 보존합니다. 이미지는 사용자 제공입니다. 버전, 기기·OS, 단계와 결과로 문제를 보고하고 키·개인정보를 제거하세요. 변경 시 테스트, 문서, 생성 목록과 번역을 함께 갱신합니다.

[LICENSE](../../LICENSE) · [NOTICE](../../NOTICE) · [Third-party notices](../../licenses/THIRD_PARTY_NOTICES.md) · [Issues](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)

`./gradlew updateReadme`
