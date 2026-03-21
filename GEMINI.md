# EatAll (맛잇다) 백엔드 - GEMINI.md

이 문서는 맛집 지도 공유 서비스인 'EatAll(맛잇다)' 백엔드 프로젝트를 위한 가이드라인과 지침을 제공합니다.

## 프로젝트 개요

- **핵심 기능:** 사용자가 개인 또는 그룹 지도를 생성하고, 네이버 검색 API를 통해 맛집 마커를 추가하며, 리뷰를 작성하고 다른 사용자를 지도에 초대하여 협업할 수 있는 기능을 제공합니다.
- **기술 스택:** Java 21, Spring Boot 3.4.3, MySQL, Redis, Spring Security + JWT, FCM.

## 디렉토리 구조

- `backend/`: Spring Boot 애플리케이션 루트 디렉토리.
  - `src/main/java/com/eatall/backend`: Controller, Service, Repository, Domain, DTO 등.
- `/server-config`: 환경 설정 파일 (서브모듈 관리).
- `/monitoring`: Prometheus 및 Grafana 설정.
- `/k6`: 부하 테스트 스크립트.

## 빌드 및 실행

### 사전 요구 사항
- Java 21, Docker 및 Docker Compose

### 로컬 개발 환경 실행
1. **인프라:** `docker-compose -f backend/server-config/docker-compose-local.yml up -d`
2. **애플리케이션:** `cd backend && ./gradlew bootRun`

---

## 개발 컨벤션

### 1. Git 컨벤션 (Jira 연동 기반)

#### 1) 브랜치 전략 (GitHub Flow 기반)
- **명명 규칙:** `{유형}/{Jira티켓키}-{기능요약}`
  - `feat/`: 새로운 기능 구현 (예: `feat/EAT-30-social-login`)
  - `fix/`: 버그 수정 (예: `fix/EAT-12-jwt-token-error`)
  - `refactor/`: 코드 리팩토링 (예: `refactor/EAT-7-marker-logic`)
  - `docs/`: 문서 작성 및 수정 (예: `docs/EAT-5-api-readme`)
  - `test/`: 테스트 코드 추가 및 수정
  - `chore/`: 설정 변경 및 단순 작업

#### 2) 커밋 컨벤션
- **형식:** `이모지 유형: 커밋 내용 (Jira티켓키)`
- **본문:** 작업을 번호별(`작업 1`, `작업 2`)로 나누어 상세 기술

*예시:*
```text
✨ feat: 유저 닉네임 검색 기능 추가 (EAT-30)

작업 1
- 닉네임 부분 일치 검색 필터 구현
- 검색 결과 페이징 처리 (10개씩)

작업 2
- 2자 미만, 특수문자 포함 시 예외 발생 로직 추가
```

#### 3) PR 컨벤션
- **제목 형식:** `[Jira티켓키] PR 내용 요약`
- **본문 가이드:** `.github/pull_request_template.md`를 활용하여 작성.
  - `git diff` 결과에서 핵심 로직 변경점만 추출하여 요약할 것.
  - `연관된 이슈` 섹션에 `Closes #{GitHub이슈번호}`를 포함하여 GitHub 이슈 자동 종료 및 Jira 상태 동기화 연동.

#### 4) 이슈 컨벤션 (⚠️ Jira 연동을 위한 라벨 필수)
- **소스:** `.github/ISSUE_TEMPLATE/` 내 마크다운 파일 활용.
- **제목 형식:** `[유형] 작업 내용 요약` (예: `[Feature] 소셜 로그인 연동`, `[Bug] 로그인 토큰 만료 오류 수정`)
- **작성 및 라벨링 지침:**
  - GitHub 이슈 생성 시 **반드시 아래 라벨 중 하나를 명시**해야 Jira 티켓이 자동 생성됩니다. (`gh issue create --label "라벨명"`)
  - `기능 요청(Feature)` -> **라벨: `feature`** (Jira Story로 연동) : 아키텍처(Controller-Service-Repository)에 맞춰 TODO 리스트 작성.
  - `버그 리포트(Bug)` -> **라벨: `bug`** (Jira Bug로 연동) : `Given-When-Then` 형식을 사용하여 재현 경로 기술.
  - `유지 보수(Maintenance)` -> **라벨: `maintenance`** (Jira Task로 연동) : 작업 내용과 기대 효과를 논리적으로 기술.

### 2. 지능형 워크플로우 (with Gemini CLI)

1. **작업 시작:** `gh issue create --label "라벨명"` -> GitHub 이슈 생성 확인 및 연동된 **Jira 티켓 키 확인** -> 규칙에 맞는 브랜치 생성 및 이동.
2. **구현 및 분석:** 기능을 구현한 후 Gemini CLI에게 `git diff` 분석 요청.
3. **지능형 커밋:** Gemini CLI가 컨벤션을 참고하여 커밋 메시지 제안 및 수행.
4. **PR 등록:** `gh pr create`를 사용하여 규칙에 맞는 제목과 본문으로 PR 등록.

### 3. 코딩 표준
- **계층형 아키텍처:** `Controller -> Service -> Repository` 흐름 엄격 준수.
- **DTO 매핑:** 엔티티와 DTO 간 변환은 `converter` 패키지에서만 수행 (비즈니스 로직 포함 금지).
- **공통 응답:** 컨트롤러는 항상 `ApiResponse<T>` 형식을 반환.
- **예외 처리:** `ErrorStatus` 정의 후 `GeneralException` 또는 하위 예외 사용.
- **테스트:** 기능 구현/버그 수정 시 반드시 `src/test`에 케이스 추가 (ActiveProfile: "test").