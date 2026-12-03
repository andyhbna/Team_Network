# TODO — 미구현 기능과 작업 분담

> 팀의 4인 분담과 작업 ID를 유지하면서 팀 `main`의 구현 상태를 반영했다. 표의 구현 항목은 완료된 작업이며, 미구현·미검증 항목은 별도로 표시한다. 실제 검증 범위는 [테스트 기록](../testing/TEST_REPORT.md), 코드 분석 분담은 [TEAM_ANALYSIS_GUIDE.md](TEAM_ANALYSIS_GUIDE.md)를 참고한다.

## 0. 공통 원칙

- 판정은 서버에서만(앱은 표시만). 클라이언트가 보낸 userId·역할·좌표를 믿지 않는다.
- 실제 서버 경기가 기본이다. 매칭은 `MatchmakingService`, 경기 판정은 `GameEngine`과 `game/rules/`에서 처리한다.
- 앱의 "서버 없이 Mock 경기로 화면만 확인"은 개발 빌드에서만 쓰는 선택 사항이며 기본값은 꺼짐이다.
- 동작을 변경하는 후속 작업에는 관련 API 계약과 검증 결과를 함께 기록한다.

## 1. 4인 분담안 (추천)

| 담당 | 작업 묶음 | 주 영역 | 선행 조건 |
|---|---|---|---|
| 팀원 A | **M. 매칭 & 경기 생성** | 서버 matchmaking, 앱 매칭 연동 | 없음 (가장 먼저 시작) |
| 팀원 B | **G. 경기 진행·위치 공개·종료/무효 판정** | 서버 game, event, notification | M-4 의 경기 데이터 구조(테이블은 이미 있음) |
| 팀원 C | **Q. QR 체포·호송·수감·구출** | 서버 capture/rescue/qr, 앱 QR 화면 | M-4 (QR 발급), G-1 (경기 조회) |
| 팀원 D | **C. 클라이언트 실기능 & iOS** | 카메라 스캔, 실서버 상태 동기화, iOS, 백그라운드 | Mac 확보(iOS), Q 계약(스캔 결과) |

아래 순서는 초기 작업의 의존성을 보여 준다. 구현 위치는 현재 코드 기준으로 적었다.

---

## M. 매칭 & 경기 생성 (팀원 A)

| ID | 구현 상태 / 후속 목표 | 관련 요구사항 | 관련 클래스 / 파일 | 관련 API |
|---|---|---|---|---|
| M-1 | 대기열 등록·조회·취소 | FR-01, S-05, D-01 | `MatchmakingService`, `MatchmakingQueueTable` | POST `/api/matchmaking`, GET/DELETE `/api/matchmaking/me` |
| M-2 | 모든 참가자 쌍이 500m 이내인 4명 탐색, 확정 직전 잠금으로 중복 배정 방지 | FR-01, NFR-P01(≤3초) | `MatchFinder`, `MatchmakingService` | — |
| M-3 | 10분 만료(EXPIRED), 대기 중 위치 재전송 반영 | FR-01, 매칭 제한 | `GameEngine.tick`, `MatchmakingService` | — |
| M-4 | 4명의 중심점과 초기 반경 500m, 감옥 반경 10m, 역할 무작위 2:2, QR 발급과 30초 준비 시간 | FR-01, FR-06, 규칙 표 | `GameStore.createGame` | — |
| M-5 | 매칭 완료 시 `matchmaking_update`와 `GAME_PREPARING` 전달 | NFR-P01 | `NotificationService`, `RemoteMatchmakingRepository` | WS |

- 순서: M-1 → M-2 → M-4 → M-3 → M-5
- 테스트 기준: 같은 위치 4명 등록 시 1개 경기 생성·2:2 역할 / 600m 떨어진 1명은 제외 / 동시에 5명 등록해도 한 사람이 두 경기에 들어가지 않음 / 10분 경과 시 EXPIRED / 대기 응답에 타인 좌표 없음(NFR-S01).

## G. 경기 진행·위치 공개·종료 (팀원 B)

| ID | 구현 상태 / 후속 목표 | 관련 요구사항 | 관련 클래스 / 파일 | 관련 API |
|---|---|---|---|---|
| G-1 | 내 경기·참가 경기 조회 | S-08/09/12 | `GameEngine`, `GameRoutes.kt` | GET `/api/games/current`, `/api/games/{id}` |
| G-2 | 준비·경기 중 경찰은 전원, 도둑은 도둑끼리만 조회. 종료 후 위치 조회 409 | 위치 공개 규칙, NFR-S01/S02 | `GameSession.visibleLocationsFor`, `GameEngine` | GET `/api/games/{id}/locations` |
| G-3 | 준비 30초 뒤 시작, 30분 후 활동 중인 도둑이 있으면 도둑 승리 | FR-04 | `LifecycleRules.kt`, `DeadlineRules.kt` | — |
| G-4 | 기권 시 즉시 무효. 연결이 끊기면 3분 재접속 유예 후 무효 | 기권·실격, 재접속 | `LifecycleRules.kt`, `ConnectionManager` | POST `/forfeit`, WS |
| G-5 | 경기 이벤트 기록·권한별 조회·WebSocket 전송 | FR-05/07, NFR-P05 | `GameStore`, `NotificationService` | GET `/events?after=N`, WS `game_event` |
| G-6 | 기본 일정에 따른 구역 축소와 양 팀 예고. 도둑 미션 실패 시 다음 축소 앞당김 | FR-05/06 | `ZoneRules.kt`, `MissionRules.kt` | WS |
| G-7 | 보정한 속도가 25km/h를 연속 초과할 때 경고, 경고 3회 시 실격 | FR-08 | `SpeedRules.kt`, `GameSettings.kt` | — |

- 순서: G-1 → G-2 → G-3 → G-4 → G-5 → G-6 → G-7
- 테스트 기준: 도둑 토큰으로 위치 조회 시 경찰 좌표 0건 / 경기 종료 후 위치 조회 409 / 30분 시점 THIEF_WIN / 기권 시 모든 참가자에게 `GAME_INVALIDATED` 이벤트 / 2분 끊김 후 재접속은 경기 유지, 3분 초과는 INVALID.

## Q. QR 체포·호송·수감·구출 (팀원 C)

| ID | 구현 상태 / 후속 목표 | 관련 요구사항 | 관련 클래스 / 파일 | 관련 API |
|---|---|---|---|---|
| Q-1 | 내 경기의 고정 QR 조회 | S-11, QRToken 모델 | `GameStore`, `GameEngine` | GET `/api/games/{id}/qr/me` |
| Q-2 | 경찰이 활동 중인 도둑을 체포. 1명씩 호송하며 마지막 도둑 체포 즉시 경찰 승리 | FR-02, D-03 | `CaptureRules.kt` | POST `/captures` |
| Q-3 | 경찰·호송 대상 모두 감옥 반경 10m 안이고 위치 품질을 충족하면 수감 | 수감 규칙 | `JailRules.kt` | — |
| Q-4 | 활동 중인 도둑이 수감된 동료 구출. 호송 중인 동료는 구출 불가 | FR-03 | `RescueRules.kt` | POST `/rescues` |
| Q-5 | 같은 `requestId`에 최초 결과 반환. `THIEF_ARRESTED`·`THIEF_JAILED`·`THIEF_RESCUED` 기록 | NFR-A03, FR-07 | `scan_requests`, `GameEngine` | — |

- 순서: Q-1 → Q-2 → Q-3 → Q-4 → Q-5
- 테스트 기준: 다른 경기 토큰 `OTHER_GAME` / 위조 토큰 `INVALID_TOKEN` / 두 번째 동시 체포 `ESCORT_LIMIT` / 도둑이 스캔하면 체포 거부 / 호송 중 구출 `TARGET_ESCORTED` / 한 명만 10m 안이면 수감 안 됨 / 같은 requestId 두 번 → 한 번만 처리. (서버 검증 예시는 `GameFlowApiTest`)

## C. 클라이언트 실기능 & iOS (팀원 D)

| ID | 구현 상태 / 후속 목표 | 관련 요구사항 | 관련 클래스 / 파일 |
|---|---|---|---|
| C-1 | Android 카메라 QR 인식(CameraX + ZXing) | S-10, NFR-P04 | `QrScanner.android.kt`, `QrScanScreen` |
| C-2 | 실제 경기 상태 동기화: 경기 이벤트와 재연결 `welcome` 이후 REST 상태 조회. 앱 복귀 시 진행 중인 경기 확인 | 2.4 앱 복귀, NFR-A02 | `GameSessionRepositoryImpl`, `WebSocketRealtimeRepository` |
| C-3 | iOS 도식 지도·CoreImage QR·AVFoundation 스캔·백그라운드 위치·알림 코드. 전체 앱 빌드·실기기 미검증 | iOS 지원 | `iosMain/platform/`, `iosApp/` |
| C-4 | Android 경기 중 Foreground Service 위치 공유. 화면 잠금·Doze 상태는 기기별 확인 | 15초 갱신 | `LocationTrackingService`, `BackgroundLocationController` |
| C-5 | 앱 배너·로컬 알림·진동 구현. 앱 종료 상태를 깨우는 FCM/APNs 푸시는 미구현 | 최종 이벤트 알림 | `NotificationService`, `GameAlertDispatcher` |
| C-6 | Android TalkBack 및 글자 확대 실기기 점검. iOS VoiceOver는 미검증 | UI 보고서 6장 | `GameMapState.accessibilitySummary`, 공통 UI semantics |
| C-7 | 현재 로그아웃은 앱 세션을 정리한다. 서버의 토큰 폐기 API는 미구현 | 보안 | `AuthRepositoryImpl.logout`, 서버 `auth/` |

- 순서: C-1 → C-2 → C-4 → C-3 → C-5 → C-6 → C-7
- 테스트 기준: 실제 QR 을 1초 내 인식 / 앱을 껐다 켜도 진행 중 경기로 복귀 / 화면 꺼진 상태 5분 동안 서버 수신 간격 기록 / iOS 전체 앱 빌드와 실기기 동작은 미검증으로 남긴다.

## 2. 다른 기능과의 의존성

```mermaid
flowchart LR
    M1[M-1 대기열] --> M2[M-2 후보 탐색] --> M4[M-4 경기 생성]
    M4 --> G1[G-1 경기 조회] --> G2[G-2 위치 공개]
    M4 --> Q1[Q-1 QR 조회] --> Q2[Q-2 체포] --> Q3[Q-3 수감] --> Q4[Q-4 구출]
    G1 --> G3[G-3 시작/30분 종료]
    G3 --> G4[G-4 기권·재접속]
    G4 --> G5[G-5 이벤트 푸시]
    Q2 --> G5
    G5 --> C2[C-2 앱 실시간 동기화]
    C1[C-1 카메라 스캔] --> Q2
    G5 --> C5[C-5 앱 배너·로컬 알림]
```

## 3. 기타 TODO (남은 작업과 관련 위치)

| 항목 | 위치 |
|---|---|
| 서버 토큰 폐기(로그아웃) | `composeApp/.../data/repository/RepositoryImpls.kt` |
| 매칭 상태 폴링/WS (구현됨) | `RemoteMatchmakingRepository` |
| 앱 종료 상태의 푸시 알림 (미구현) | 서버의 `NotificationService`는 WebSocket 전달을 담당 |
| iOS 지도·QR·백그라운드 위치·알림의 실기기 동작 (미검증) | `composeApp/src/iosMain/...` |
| Android 카메라 QR 인식 (구현됨) | `platform/QrScanner.android.kt`, `presentation/qr/QrScreens.kt` |
| 위치 데이터 보관·삭제 (구현됨) | [DB 저장 정책](../architecture/DATABASE.md#6-위치-기록-보관삭제-정책) |
| 앱 아이콘·스플래시 디자인 | `androidApp/src/main/res/drawable/ic_launcher.xml`(임시) |
| Release 서명·난독화 설정 | `androidApp/build.gradle.kts` |
| 인원 부족 시 매칭 검색 범위 확장 (후속 후보) | 현재는 서로 500m 이내 고정 |
| 지난 경기 기록 조회 화면 (후속 후보) | 현재는 방금 끝난 경기의 결과 화면만 표시 |
| 신고·차단 (후속 후보) | 현재는 신고·차단 화면 없음 |
