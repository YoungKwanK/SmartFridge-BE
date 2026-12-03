# 로컬 API 모니터링 (Prometheus · Loki · Grafana)

로컬에서 API 호출 수·응답시간·에러율, 서버 자원(JVM·DB 커넥션), 전체 로그를 Grafana 대시보드 한 화면에서 보는 환경.
운영 서버에는 적용되지 않음(운영은 `/actuator/health`만 노출).

## 구성

```
SmartFridge 앱 (local,monitoring 프로필)
 ├─ /actuator/prometheus ──(15초마다 가져감)──> Prometheus ──┐
 └─ logs/smartfridge.log (JSON) ──> Alloy ──> Loki ──────────┴──> Grafana (localhost:3001)
```

| 도구 | 역할 | 주소 |
|---|---|---|
| Prometheus | 앱 메트릭 수집·저장 (7일 보관) | http://localhost:9090 |
| Loki | 로그 저장·검색 | http://localhost:3100 (직접 볼 일 없음) |
| Alloy | `logs/` 폴더의 JSON 로그 파일을 읽어 Loki로 보냄 | http://localhost:12345 |
| Grafana | 대시보드 (로그인 없음) | http://localhost:3001 |

- Grafana는 프론트 개발 서버(3000)와 겹치지 않게 3001 포트 사용
- 데이터소스와 대시보드는 자동 등록됨(`grafana/provisioning`, `grafana/dashboards`)

## 실행 방법

### 1. 모니터링 컨테이너 켜기

```bash
docker compose -f monitoring/docker-compose.yml up -d
```

- 한 번 만든 뒤에는 Docker Desktop의 Containers 탭에서 `smartfridge-monitoring` 그룹을 ▶ / ■ 로 켜고 끌 수 있음
- 그룹을 휴지통으로 지우면 위 명령으로 다시 만들어야 함

### 2. 앱을 `local,monitoring` 프로필로 실행

- IntelliJ: 실행 구성의 **Active profiles**에 `local,monitoring` 입력
  (칸이 없으면 Modify options → Add VM options → `-Dspring.profiles.active=local,monitoring`)
- 터미널: `./gradlew bootRun --args='--spring.profiles.active=local,monitoring'`

`monitoring` 프로필(`application-monitoring.yml`)이 하는 일:

- `/actuator/prometheus` 노출
- API 응답시간 히스토그램 노출 (p95·p99 계산용)
- 콘솔 로그는 그대로 두고, `logs/smartfridge.log`에 JSON 로그를 추가로 남김 (50MB씩 3개까지 보관, `logs/`는 git 제외)

### 3. 확인

| 확인 | 정상 |
|---|---|
| http://localhost:8080/actuator/prometheus | 메트릭 텍스트가 보임 (200) |
| http://localhost:9090/targets | `smartfridge` 가 **UP** (앱 시작 후 최대 15초) |
| http://localhost:3001 | "SmartFridge 모니터링" 대시보드가 열림 |

### 4. 끄기

```bash
docker compose -f monitoring/docker-compose.yml down      # 데이터 유지
docker compose -f monitoring/docker-compose.yml down -v   # 메트릭·로그 데이터까지 삭제
```

> 모니터링 컨테이너를 켜 둔 채 앱을 `local` 프로필로만 실행하면, Prometheus 수집 요청이 15초마다 401로 거절되어
> `JwtAuthenticationHandler : Full authentication is required...` ERROR 로그가 계속 찍힘.
> 모니터링을 안 쓸 때는 컨테이너를 끄거나, 앱을 `local,monitoring`으로 실행하면 됨.

## 대시보드 보는 법

오른쪽 위에서 시간 범위(기본 최근 30분)와 새로고침 주기(기본 10초)를 바꿀 수 있음.
`/actuator/**` 요청(헬스 체크·메트릭 수집)은 모든 패널에서 제외됨.

### API 트래픽

| 패널 | 나타내는 것 | 이렇게 읽음 |
|---|---|---|
| 초당 요청 수 | 최근 1분 평균 초당 API 요청 수 | 지금 서버가 얼마나 바쁜지 |
| 기간 내 총 요청 수 | 선택한 시간 범위 동안의 요청 수 | 앱을 켜자마자 들어온 요청은 일부 빠져 실제보다 조금 적게 나옴(Prometheus 계산 방식) |
| 5xx 비율 | 최근 5분 요청 중 서버 오류(5xx) 비율 | 1%를 넘으면 빨간색. 서버 버그·장애 신호 |
| 전체 p95 응답시간 | 요청 100건 중 느린 5건을 뺀 응답시간 | 평균보다 체감 속도에 가까움 |
| API별 초당 요청 수 | API(메서드 + URI)별 요청 수 추이 | 어떤 API가 많이 불리는지. URI는 `{fridgeId}` 같은 경로 변수 단위로 묶임 |
| API별 p95 응답시간 | API별 응답시간 추이 | 특정 API만 느려졌는지 |
| 상태코드별 요청 수 | 200·201·400·401·403·404·500 별 추이 | 4xx 증가 = 잘못된 요청·권한 거절, 5xx 증가 = 서버 문제 |
| API별 호출 수 · 평균 · 최대 | 선택 기간의 API별 호출 수·평균·최근 최대 응답시간 표 | 호출 수가 많은 순 정렬. 헤더를 눌러 다른 열로 정렬 가능 |

- 인증 실패(401)나 없는 URL은 컨트롤러에 닿기 전에 끝나서 URI가 `UNKNOWN`으로 묶임 (접근 로그에는 실제 URI가 남음)

### JVM · DB 커넥션

| 패널 | 나타내는 것 | 이렇게 읽음 |
|---|---|---|
| Heap 메모리 | JVM Heap 사용량(used)과 한도(max) | 톱니 모양(올라갔다 GC로 떨어짐)이 정상. 계속 올라가기만 하면 메모리 누수 의심 |
| CPU 사용률 | 앱 프로세스(process)와 PC 전체(system) CPU | 1 = 100% |
| DB 커넥션 풀 (Hikari) | 사용 중(active), 놀고 있는(idle), 커넥션을 기다리는 요청(pending) | 기본 풀 크기 10. **pending이 0보다 크면 DB 커넥션이 모자라 요청이 줄 서는 중** |

### 로그

| 패널 | 나타내는 것 |
|---|---|
| 접근 로그 (요청 1건 = 1줄) | `[요청ID] GET /uri -> 200 (12ms) member=회원id` |
| 전체 로그 (레벨·검색어 필터) | 앱이 남긴 모든 로그. 위쪽 **로그 레벨** 선택, **검색어** 칸으로 필터 |
| 레벨별 로그 수 | 분당 ERROR·WARN·INFO 로그 수 |

- 로그 줄을 펼치면 `requestId`, `memberId`, `uri`, `status`, `tookMs`, `logger_name` 같은 필드를 따로 볼 수 있음
- 예외 로그는 펼친 화면의 `stack_trace` 필드에 스택이 들어 있음

## 로그로 문제 추적하기

모든 API 응답에는 `X-Request-Id` 헤더(8자리)가 붙고, 같은 요청 동안 찍힌 로그에는 모두 같은 `requestId`가 남음.

1. 브라우저 개발자 도구 → Network → 실패한 요청 → Response Headers 에서 `X-Request-Id` 확인
2. 대시보드 위쪽 **검색어** 칸에 그 값 입력
3. 그 요청 하나의 접근 로그·서비스 로그·예외 로그가 모아서 보임

같은 방법으로 회원 id(UUID)나 URI 일부(`/food/list`)로도 검색 가능.

더 자세히 찾고 싶으면 Grafana 왼쪽 메뉴 **Explore** → 데이터소스 `Loki` 에서 직접 쿼리:

```logql
{job="smartfridge", level="ERROR"}                              # ERROR 로그만
{job="smartfridge"} | json | requestId="308da4c7"                # 요청 하나
{job="smartfridge"} | json | memberId="<회원 UUID>"               # 회원 한 명의 요청
{job="smartfridge"} | json | tookMs > 1000                       # 1초 넘게 걸린 요청
```

## 앱에 추가된 것 (모든 프로필 공통)

| 파일 | 내용 |
|---|---|
| `common/logging/RequestLoggingFilter` | 요청마다 요청 ID 생성(MDC + `X-Request-Id` 응답 헤더), 끝나면 접근 로그 한 줄. 헤더·본문은 남기지 않음(JWT·비밀번호 노출 방지). `/actuator/**`는 제외 |
| `common/logging/MemberMdcFilter`, `LoggingFilterConfig` | Spring Security 다음에 로그인한 회원 id를 MDC에 넣음 |
| `build.gradle` | `micrometer-registry-prometheus` 추가 |
| `SecurityConfig` | `/actuator/prometheus` 인증 없이 허용 (운영은 엔드포인트를 노출하지 않아 404) |

접근 로그는 `monitoring` 프로필이 아니어도 콘솔에 요청마다 한 줄씩 찍힘.

## 문제 해결

| 증상 | 원인 · 해결 |
|---|---|
| Prometheus targets 가 DOWN, `401` | 앱이 `monitoring` 프로필 없이 실행됨 → `local,monitoring`으로 다시 실행 |
| Prometheus targets 가 DOWN, `connection refused` | 앱이 꺼져 있음 |
| 로그 패널이 비어 있음 | 프로젝트 루트에 `logs/smartfridge.log`가 있는지 확인. IntelliJ 실행 구성의 Working directory가 프로젝트 루트여야 함 |
| 대시보드가 안 보임 | Grafana 왼쪽 메뉴 Dashboards → SmartFridge 폴더 |
| 3001 포트 사용 중 | `docker-compose.yml`의 `"3001:3000"` 앞 숫자를 바꿈 |
