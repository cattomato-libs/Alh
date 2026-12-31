# Changelog

이 프로젝트의 모든 주요 변경사항은 이 파일에 기록됩니다.
버전 형식은 [Semantic Versioning](https://semver.org/) 기준.

## [2.3.0] - 2026-12-31

### Added

- `alh.logging.auto` (기본 `true`). `false` 면 `@LogExecution` 을 붙인 클래스와 메서드만 기록하고 `pointcut` 은 무시

### Docs

- `@LogExecution`, `@NoLog` 를 클래스와 메서드에 붙이는 예시 추가

## [2.2.0] - 2026-12-31

### Changed

- 기본 자동 로깅 대상에 `@RestController`, `@Controller`, `@Service` 빈을 추가. 이전에는 클래스 이름에 `Service` 나 `Controller` 가 있어야만 기록되어 `OrderApi`, `PlaceOrderUseCase` 같은 클래스가 빠졌음
  - 새로 잡히는 클래스만큼 로그가 늘 수 있음. 제외하려면 `@NoLog`, 이전 범위로 되돌리려면 `alh.logging.pointcut` 지정
  - 새로 잡히는 클래스는 프록시로 감싸지므로, `private`/`final` 핸들러 메서드가 있으면 `public` 으로 바꿔야 함
  - `alh.logging.pointcut` 을 직접 지정한 앱은 영향 없음

## [2.1.0] - 2026-12-31

### Added

- 로그인한 사용자의 접근이 권한 부족으로 거부되면 `Access denied` 경고를 `userId`, IP 와 함께 기록. URL 규칙과 `@PreAuthorize` 모두 해당하며, 로그인하지 않은 요청은 기록하지 않음

### Fixed

- 로그인한 사용자의 요청이 403 으로 거부되면 `userId` 가 `anonymous` 로 남던 문제 수정

## [2.0.1] - 2026-12-29

### Fixed

- 로그인한 요청도 로그의 `userId` 가 항상 `anonymous` 로 남던 버그 수정. Spring Security 인증 전에 사용자를 읽고 있었음. 기존 `AlhUserIdResolver` 빈은 수정 없이 동작

### Changed

- Spring Security 가 있으면 빈을 등록하지 않아도 로그인한 사용자 ID 를 기록. 이메일은 마스킹

## [2.0.0] - 2026-12-29

### Security

- 문자열 파라미터로 넘어온 JWT 가 로그에 그대로 남던 문제 수정. JWT(JWS/JWE)와 `Bearer`/`Basic` 자격증명을 형태로 감지
- `signupToken`, `clientSecret`, `client_secret` 같은 복합 이름이 가려지지 않던 문제 수정
- 파라미터 이름이 민감 키워드면 값 전체를 마스킹 (`save(String userId, String refreshToken)`)
- DTO/record 의 비밀번호에 공백·쉼표·괄호가 있으면 뒷부분이 노출되던 문제 수정
- Slack/Discord 알림이 마스킹 없이 전송되던 문제 수정 (메시지·스택·MDC)
- 로그에 섞인 사용자 입력으로 Slack/Discord 채널 전체 멘션이 가능하던 문제 수정
- 긴 입력에서 마스킹 정규식이 매우 느려질 수 있던 문제 수정

### Changed (BREAKING)

- `alh.logging.log-args` 기본값 `true` → **`false`**. 이전 동작이 필요하면 `alh.logging.log-args=true`
- 기본 pointcut 에서 Oah(`oauth-helper`) 패키지 제외 (OAuth code / 토큰을 인자로 받음)
- 빈 `alhLoggingPointcutAdvisor`, `alhLoggingAnnotationAdvisor` → `alhLoggingAdvisor` 하나로 통합
- 기본 마스킹 키워드 추가: `credential`, `cookie`, `privateKey`, `codeVerifier`, `authorizationCode`, `sessionId`, `jwt`

### Fixed

- `@LogExecution` 을 메서드나 클래스 한쪽에만 붙이면 동작하지 않던 버그 수정

## [1.0.0] - 2026-09-15

첫 릴리즈. Spring Boot 3.4+ 용 AOP 로깅 스타터.

### Added

- **MDC 요청 컨텍스트 (`alh.mdc.*`)**
  - 요청마다 `requestId`, `userId`, `method`, `uri` 자동 세팅 (`AlhMdcFilter`)
  - `X-Request-Id` 헤더 재사용 (whitelist 정규식 검증) / 응답 헤더로 되돌려보내기
  - `AlhUserIdResolver` 인터페이스로 Spring Security principal 커스텀 매핑 지원
  - URI/method/userId 길이 제한 + control char strip (log injection 방지)

- **AOP 자동 로깅 (`alh.logging.*`)**
  - 사용자 설정 pointcut 표현식 (`alh.logging.pointcut`) 매칭 메서드 자동 진입/종료 로그
  - 파라미터·소요시간·예외 포함
  - `AspectJExpressionPointcutAdvisor` + `MethodInterceptor` 기반
  - `spring-boot-starter-aop` 조건부 활성화

- **Slow method 감지**
  - `alh.logging.slow-threshold-ms` 초과 시 INFO → WARN 승격
  - `@LogSlow(thresholdMs=...)` 메서드/클래스별 override

- **민감정보 마스킹**
  - 키워드 기반: `password`, `token`, `authorization` 등 프로퍼티로 지정 (Map/JSON/`key=value` 문자열 재귀 처리)
  - PII 정규식: 이메일 (`a***@***.com`), 한국 휴대폰 (`010-****-5678`), 신용카드 (마지막 4자리 유지), 주민등록번호 (전체 마스킹)
  - 숫자 userId 는 그대로 유지 (예: `userId=42` 마스킹 안 됨)
  - `Pattern.quote()` 로 사용자 키워드 정규식 escape

- **로그 인젝션 방지**
  - 파라미터·예외 메시지·URI 내부 `\n`, `\r`, `\t`, ESC 자동 이스케이프
  - 컨트롤 문자 (`<0x20`, `0x7F`) 는 `?` 로 대체

- **커스텀 어노테이션**
  - `@LogExecution(logArgs, logResult)` — 전역 pointcut 밖이어도 강제 로깅
  - `@LogSlow(thresholdMs)` — 임계값 override
  - `@NoLog` — 로깅 완전 제외

- **Alert / Notification (`alh.alert.*`)**
  - Logback appender 로 붙어서 ERROR/WARN 이상 로그 → Slack/Discord 웹훅 자동 발송
  - AOP 밖 에러 (Spring 예외, DB, 네트워크 등) 도 캐치
  - 비동기 dispatch (bounded 1-thread executor, discard-oldest)
  - 레이트 리미트 (`rate-limit-per-minute`) — 장애 시 웹훅 폭탄 방지
  - 무한루프 가드 — 웹훅 실패는 `System.err` 로만 남김
  - MDC 필터링 (`include-mdc-keys`) — requestId/userId 등 필요한 키만 포함
  - 스택 트레이스 트림 (`max-stack-lines`) — 슬랙/디스코드 사이즈 제한 회피
  - 커스텀 `WebhookClient` 빈으로 Teams/PagerDuty 등 확장

- **Spring Boot AutoConfiguration**
  - `AlhMdcAutoConfiguration`, `AlhLoggingAutoConfiguration`, `AlhAlertAutoConfiguration`
  - `AutoConfiguration.imports` (Spring Boot 3 방식)
  - 모듈별 독립 `enabled` 프로퍼티로 통째로 opt-out 가능
  - 모든 사용자 커스터마이징 지점 `@ConditionalOnMissingBean`

### Distribution

- **JitPack primary** — 소비자 프로젝트가 개인/조직/외부 레포 어디서든 credential 없이 사용 가능
- **GitHub Packages** — private 배포 / 캐시 최적화 필요 시 옵션
- **GitHub Pages JavaDoc** — https://cattomato-libs.github.io/Alh/
- **Apache License 2.0**
