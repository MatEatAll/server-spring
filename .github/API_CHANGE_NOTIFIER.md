# API 변경 알림 (모바일 팀용)

백엔드 API가 바뀌면 PR 코멘트와 Slack·Discord로 모바일 팀에 자동으로 알립니다.
워크플로: [`workflows/api-change-notifier.yml`](workflows/api-change-notifier.yml)

## 언제 무엇이 오나요

| 시점 | 결과 |
|---|---|
| `develop`·`release`로 PR 생성/업데이트 | PR에 **📱 API 변경 사항** 코멘트 (같은 코멘트를 계속 갱신) |
| `develop`에 머지 | API 스펙이 바뀌었으면 **Slack**·**Discord** 알림 (설정된 곳만) |

알림 내용:
- **API 스펙 변경**: 🚨 호환성 깨짐 / ⚠️ 제거 예정 / 🆕 추가 / ✏️ 변경 (엔드포인트별, 한국어)
- **📂 관련 변경 파일**: `web`, `apiPayload`, `domain/enums`, `domain/dto`, `config/security` 아래 바뀐 파일과 파일별 diff 링크
  - PR 코멘트에는 항상 들어갑니다.
  - Slack·Discord 알림에는 스펙 변경이 있으면 "전체 변경 보기" 링크만 넣고, 스펙 비교를 못 했거나 파일만 바뀐 경우에만 목록을 넣습니다.
- **📝 모바일 영향**: PR 본문의 `## 📱 모바일 영향` 섹션 (PR 템플릿에 포함)

## 동작 방식 (서버를 띄우지 않습니다)

1. GitHub Actions가 변경 전/후 커밋을 각각 체크아웃합니다.
2. 커밋마다 `OpenApiSpecExportTest` 하나만 실행합니다.
   테스트 프로필(H2, 내장 Redis)로 스프링 컨텍스트를 띄우고, 포트 없이 MockMvc로 `/v3/api-docs`를 받아 파일로 저장합니다.
3. [oasdiff](https://github.com/oasdiff/oasdiff)로 두 스펙을 비교하고, `git diff`로 관련 파일을 추립니다.
4. `scripts/api_change_notify.py`가 결과를 분류·번역해서 PR 코멘트 / Slack / Discord로 보냅니다.

운영 서버, DB, k8s에는 아무 영향이 없습니다. 실행 시간은 테스트 컨텍스트 로딩 2회 분량입니다.

## 설정

저장소 Settings → Secrets and variables → Actions 에서 등록합니다. 설정하지 않은 채널은 건너뜁니다.

- **Slack**: Secret `SLACK_WEBHOOK_URL` (Slack 앱의 Incoming Webhook URL)
- **Discord**: 이슈 알림(`discord-issue-notify.yml`)과 같은 봇을 씁니다. 이미 설정돼 있으면 추가 작업은 없습니다.
  - Secret `DISCORD_BOT_TOKEN`, Variable `DISCORD_CHANNEL_ID` (기존 값 재사용)
  - Variable `DISCORD_API_CHANNEL_ID` (선택) — API 알림만 다른 채널로 보낼 때
  - Variable `DISCORD_API_MENTION_USER_ID` (선택) — 멘션할 모바일 개발자 Discord 사용자 ID, 쉼표로 여러 명
- 그 밖의 옵션은 워크플로 상단 `env` 참고
  - `FAIL_ON_BREAKING: "true"` — 호환성 깨짐이 있으면 PR 체크 실패
  - `NOTIFY_ON_FILE_CHANGES: "true"` — 스펙 변경이 없어도 관련 파일이 바뀌면 Slack 알림
  - `NOTIFY_LANG: "en"` — 변경 설명을 영어 원문으로

## 정확도를 높이려면

- 모든 응답 필드가 optional로 잡혀 있어서, 필드 삭제는 모바일 관점에서 🚨로 분류합니다.
  항상 내려가는 필드에 `@Schema(requiredMode = Schema.RequiredMode.REQUIRED)`, null이 올 수 있는 필드에 `@Schema(nullable = true)`를 붙이면 변경 감지가 더 정확해집니다.
- 스펙에 드러나지 않는 변경(정렬, 값의 의미, 에러 조건 등)은 PR 본문 `📱 모바일 영향`에 적어주세요.

## 로컬에서 확인

```bash
cd backend
./gradlew cleanTest test --tests '*OpenApiSpecExportTest'   # build/openapi.json 생성
```
