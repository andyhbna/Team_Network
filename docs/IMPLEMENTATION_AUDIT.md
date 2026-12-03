# IMPLEMENTATION_AUDIT — 팀 main 기준 구현 점검

- 분석 대상: 팀 `main` `f6da1fd`. 초기 A 방식(`c64ccdb`)의 테스트는 아래에 기준선으로 남긴다.
- 기준선 테스트(변경 전, 2026-11-13 실행): `:server:test` 23, `:shared:jvmTest` 17, `:composeApp:testAndroidHostTest` 30, `:androidApp:testDebugUnitTest` 2 → **72개 PASS**, `:androidApp:assembleDebug` PASS

상태 기준: **IMPLEMENTED** 실제 구현 있음 / **MOCK** 모의 동작 / **PARTIAL** 일부 지원 / **MISSING** 없음 / **BROKEN** 재현된 오류. 구현 표기는 실기기 검증 결과와 구분한다.

## 1. 프로젝트 환경

| 항목 | 상태 | 내용 |
|---|---|---|
| Gradle / Version Catalog | IMPLEMENTED | Gradle 9.6.1, `gradle/libs.versions.toml`, 모듈 `shared`·`composeApp`·`androidApp`·`server` |
| Kotlin / CMP / AGP | IMPLEMENTED | Kotlin 2.4.10, Compose Multiplatform 1.11.1, AGP 9.1.1 |
| KMP 대상 | IMPLEMENTED | shared: jvm·android·iosArm64·iosSimulatorArm64 / composeApp: android·iosArm64·iosSimulatorArm64 |
| Android SDK | IMPLEMENTED | compileSdk/targetSdk 37, minSdk 26 |
| iOS 프로젝트 | PARTIAL | `iosApp/` Xcode 프로젝트. 팀 main에서 Kotlin 교차 컴파일은 확인했으며 전체 앱 빌드·실기기 미검증 |
| Ktor Client / Server | IMPLEMENTED | 3.5.1 (OkHttp / Darwin / Netty) |
| PostgreSQL 연결 | IMPLEMENTED | HikariCP + Flyway(V1·V2) + Exposed 1.6.1. 테스트는 H2·임베디드 PostgreSQL |
| DI | IMPLEMENTED | 앱 Koin 4.2.2, 서버는 `ServerDependencies` 수동 조립 |
| Serialization / Coroutines / Flow | IMPLEMENTED | `ApiJson` 공용 설정, StateFlow 기반 ViewModel |
| GitHub Actions | IMPLEMENTED | [팀 main CI 통과](https://github.com/wjsekdus/Team_Network/actions/runs/46537058586). `ios-build.yml`은 별도 수동 빌드이며 실기기 검증은 아님 |

## 2. 기능별 구현 상태

| 기능 | 상태 | 구현 클래스 / 파일 | 실제 동작 | 확인 범위 / 남은 점검 |
|---|---|---|---|---|
| 게스트 로그인 | IMPLEMENTED | `server/auth/AuthService.kt`, `composeApp/data/repository/RepositoryImpls.kt`(AuthRepositoryImpl) | 닉네임 → UUID + 256bit 토큰(해시 저장) | 유지. 토큰 무효 시 새 세션 생성 흐름 유지 |
| 세션 복구 | IMPLEMENTED | `AuthRepositoryImpl.restoreSession`, `LaunchViewModel` | 유효 토큰은 홈으로, 401이면 로그인으로 이동. 캐시된 프로필이 있으면 네트워크 오류 시 오프라인으로 진입 | 홈에서 진행 중인 경기 조회·복귀 |
| 보안 저장소 | IMPLEMENTED | `KeystoreTokenStorage`(Android), `KeychainTokenStorage`(iOS) | 게스트 토큰을 플랫폼 저장소에 보관 | iOS 실기기 미검증 |
| 중복 접속 정책 | IMPLEMENTED | `event/ConnectionManager.kt`, `RealtimeRoutes.kt` | 사용자당 WebSocket 1개. 새 연결이 기존 연결을 대체 | 기존 연결은 `session_replaced` 수신 |
| Health API | IMPLEMENTED | `server/health/HealthRoutes.kt` | DB 상태 포함 | 유지 |
| 위치 전송 API | IMPLEMENTED | `server/location/LocationService.kt` | 좌표·정확도·시각 검증, MOCK 출처 구분 | 매칭 대기 위치 및 경기 판정에 사용 |
| 4인 매칭 | IMPLEMENTED | `MatchmakingService`, `MatchFinder` | 모든 쌍이 500m 이내인 4명을 매칭. 10분 내 못 모이면 만료 | 개발 빌드 Mock은 별도 옵션 |
| 역할 배정 | IMPLEMENTED | `GameStore.createGame` | 경찰 2명·도둑 2명 무작위 배정 | 경기 생성 시 1회 |
| 준비 30초·게임 시작 | IMPLEMENTED | `GameEngine`, `LifecycleRules.kt` | 서버 시각으로 준비 30초, 이후 경기 30분 | 서버 상태가 PLAYING이면 역할별 지도 진입 |
| 역할별 위치 공유 | IMPLEMENTED | `GameSession.visibleLocationsFor`, `GameEngine` | 경찰은 전원, 도둑은 도둑끼리만 조회 | REST 상세·WebSocket 모두 역할 필터 적용 |
| QR 토큰 발급 | IMPLEMENTED | `GameStore.createGame`, `qr_tokens` | 서버가 도둑에게 경기별 고정 QR 발급 | 경기 종료 시 폐기 |
| QR 체포·호송 | IMPLEMENTED | `CaptureRules.kt`, `GameEngine` | 경찰은 활동 중인 도둑을 스캔해 체포. 호송은 경찰당 1명 | 같은 요청 ID 재시도 시 처음 결과 반환 |
| 감옥 자동 수감 | IMPLEMENTED | `JailRules.kt` | 경찰과 호송 대상 모두 감옥 10m 안에 들어오면 자동 수감 | 기본 위치 정확도 15m 이하, 측정 후 30초 이내 |
| QR 구출 | IMPLEMENTED | `RescueRules.kt` | 활동 중인 도둑이 수감된 동료 QR을 스캔해 구출 | 호송 중인 동료는 구출 불가 |
| 승패·무효 | IMPLEMENTED | `LifecycleRules.kt`, `DeadlineRules.kt` | 도둑 전원 체포 시 경찰 승리, 시간 만료 시 도둑 승리 | 기권·실격·재접속 유예 만료는 무효 |
| 기권 | IMPLEMENTED | `GameEngine.forfeit` | 나가기를 확정하면 서버가 경기를 무효 처리 | `GAME_INVALIDATED` 전달 |
| 연결 끊김 3분 유예 | IMPLEMENTED | `ConnectionManager`, `LifecycleRules.kt` | 끊김 감지 후 3분 안에 재접속하면 경기 유지 | 경기 중 앱은 횟수 제한 없이 재시도 |
| 구역 축소·미션 | IMPLEMENTED | `ZoneRules.kt`, `MissionRules.kt` | 기본 첫 미션은 3분 후. 실패 시 다음 구역 축소를 앞당김 | 축소 예고 기본 60초 전, 미션 좌표는 도둑만 수신 |
| 과속 경고·실격 | IMPLEMENTED | `SpeedRules.kt` | 보정한 속도가 25km/h를 연속 초과하면 경고. 3회 시 실격 | 기본 연속 2번, 경고 사이 최소 60초 |
| 구역 이탈 경고 | IMPLEMENTED | `ZoneRules.kt`, `DeadlineRules.kt` | 구역 밖 위치가 판정되면 경고 후 기본 30초 초과 시 실격 | 복귀하면 이탈 상태 해제 |
| 게임 이벤트 WebSocket | IMPLEMENTED | `ServerMessage.GameEventPush`, `NotificationService` | 서버 판정 이벤트를 권한에 따라 전달 | 재연결 시 앱은 REST로 현재 상태 재조회 |
| WebSocket 연결·재연결 | IMPLEMENTED | `WebSocketRealtimeRepository` | 1초부터 최대 30초까지 재접속 간격 증가 | 경기 중 횟수 제한 없음. 토큰 오류·세션 대체 시 중단 |
| 지도 (Android) | IMPLEMENTED | `PlatformMapView.android.kt` (네이버 지도 SDK) | 구역·감옥·미션·참가자 위치 표시 | 초기화 실패 시 도식 지도. 끊김 중 지도 조작 유지 |
| 지도 (iOS) | PARTIAL | `PlatformMapView.ios.kt` → `SchematicMap` | 타일 없는 도식 지도 | 실기기 미검증 |
| GPS (Android/iOS) | IMPLEMENTED / PARTIAL | `RealLocationProvider` | Android Fused, iOS requestLocation(미검증) | 유지 |
| 개발자 테스트 좌표 | IMPLEMENTED | `MockLocationProvider`, `DevAwareLocationProvider` | 개발 빌드에서 테스트 좌표 사용 | 허용한 개발 서버에서는 MOCK 좌표로 과속을 판정하지 않음 |
| 백그라운드 위치 (Android) | IMPLEMENTED | `LocationTrackingService` | 설정에 따라 경기 상태와 연동해 Foreground Service 사용 | 잠금·절전 동작은 기기와 권한 상태에 따라 확인 |
| 백그라운드 위치 (iOS) | PARTIAL | `IosBackgroundLocationController` | Core Location으로 위치 갱신을 요청하는 코드 존재 | iOS 실기기 미검증 |
| 카메라 QR 스캔 | IMPLEMENTED | `QrScanner.android.kt`, `PlatformComposables.ios.kt` | Android CameraX + ZXing, iOS AVFoundation | iOS 실기기 미검증 |
| QR 이미지 (iOS) | PARTIAL | `QrCodeImage` | CoreImage로 QR 이미지를 생성하는 코드 존재 | iOS 실기기 미검증 |
| 알림·진동 | IMPLEMENTED | `GameAlertDispatcher`, `GameNotices` | 앱 배너, 설정과 권한에 따라 주요 이벤트의 로컬 알림·진동 | 앱 종료 상태를 깨우는 서버 푸시는 미구현. iOS 실기기 미검증 |
| 절전 모드 | IMPLEMENTED | `PowerSaveScreen` | 지도 대신 남은 시간, 연결 상태, 마지막 위치 전송 시각 등을 표시 | 경기 상태 동기화와 위치 공유 유지 |
| 결과 화면 | IMPLEMENTED | `GameResultScreen`, `GameStore.resultOf` | 현재 경기의 승패·무효 사유 및 참가자별 활동 표시 | 이전 경기를 목록에서 다시 보는 기능은 없음 |
| 단위·통합 테스트 | IMPLEMENTED | `server/src/test`, `shared/src/commonTest`, `composeApp/src/commonTest`, `androidApp/src/test` | 서버·공용 규칙·앱 로직과 Android UI 흐름 검사 | 기존 수치와 팀 main CI는 테스트 기록 참고 |

## 3. BROKEN 항목

이번에는 코드와 기존 검증 기록을 대조했다. 신규 실행 오류를 판정하지 않았다.

- `useMockGameData` 기본값은 `false`이며, 개발 빌드에서만 화면 확인용으로 켤 수 있다.
- 도둑에게는 준비 단계(READY)에도 경찰 좌표를 전달하지 않는다.
- 연결 끊김 안내가 나타나도 지도 이동·확대는 가능하고, 다른 참가자 마커에는 마지막 측정 시각이 표시된다.

## 4. 재사용 / 교체 계획 요약

| 구분 | 대상 |
|---|---|
| 그대로 재사용 | 인증, Health, WebSocket 기반, GPS 공급자, 보안 저장소, 지도 추상화, 공통 UI 컴포넌트·테마, `GeoMath`, `LocationValidator`, Flyway V1 |
| 확장 | `GameDto`·`GamePlayerDto`·`ServerMessage`, `LocationService`(경기 연동), `ConnectionManager`(단일 세션), 각 게임 화면 ViewModel |
| 교체 | 실제 서버 서비스를 기본으로 연결. `MockGameBackend`와 서버 개발 도구(봇·시간 이동)는 개발용으로 구분 |
| 신규 | Flyway V2(경기 진행 테이블), 게임 엔진·스케줄러, 매칭, 미션·구역·과속, 카메라 QR, 알림·진동, iOS QR·백그라운드 위치 코드(실기기 미검증, 지도는 도식 유지) |

초기 테스트와 팀 `main` CI는 [테스트 기록](testing/TEST_REPORT.md)에서 확인한다.
