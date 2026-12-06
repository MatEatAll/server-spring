# AI 에이전트 개발팀

모바일팀이 등록한 이슈를 AI 에이전트 팀이 처리하는 구성이다. 에이전트는 GitHub Actions에서 **Claude Code**로 실행되며, API 키가 아니라 **Claude 구독 토큰**으로 동작한다.

| 팀 | 역할 | 상태 |
| --- | --- | --- |
| PM | 이슈 접수 → 분류 → 하달 | ✅ `agent-pm.yml` |
| 백엔드 개발팀 | 원인 조사 → 수정 → PR | 예정 |
| QA팀 | CI 결과 해석, 리뷰, 완료 기준 확인 | 예정 (CI는 `pr-test.yml`) |
| 문서정리팀 | API 문서·변경 이력, 모바일팀 회신 | 예정 |

## 구성 파일
- `.github/agents/pm.md` — PM 역할 지시문 (front matter: name·model)
- `.github/agents/schema/pm-decision.schema.json` — PM 출력(하달 지시서) 스키마
- `.github/labels.json` — 라벨 체계 (`Sync Labels` 워크플로로 생성·갱신)
- `.github/scripts/agents/run_pm.py` — 프롬프트 생성(`prompt`), 출력 검증·적용 계획(`plan`)
- `.github/workflows/agent-pm.yml`, `sync-labels.yml`

## 처음 설정
1. 로컬에서 `claude setup-token` 실행 → 나온 토큰을 **Secrets** `CLAUDE_CODE_OAUTH_TOKEN`에 등록
   - 토큰은 발급한 사람의 구독에 묶이며, 에이전트 실행량만큼 그 사람의 구독 사용량을 쓴다
2. **Variables** (Settings → Secrets and variables → Actions → Variables)
   - `AGENTS_ENABLED` = `true` (킬 스위치. `false`로 바꾸면 즉시 중지)
   - `AGENT_TRUSTED_USERS` = 조직 멤버가 아니지만 이슈를 맡길 팀원 아이디, 쉼표 구분·공백 없이 (예: `Yoon-Min`)
   - 선택: `PM_MODEL` (기본 `claude-sonnet-5-5`)
3. 라벨: Actions → *Sync Labels* → Run workflow (이미 만들어져 있으면 생략)

## PM 동작
- 트리거: 이슈 등록·재오픈, `agent:needs-info` 상태의 이슈에 작성자가 답변(코멘트·본문 수정), 수동 실행
- 조직 멤버·Owner·Collaborator 또는 `AGENT_TRUSTED_USERS`의 이슈만 처리. 그 외 작성자의 새 이슈는 `agent:skip`
- 두 잡으로 나뉜다
  - `triage`: **읽기 전용 토큰**으로 Claude Code 실행. 도구 없이 스키마에 맞는 JSON만 출력 → 원래 스키마로 재검증
  - `apply`: 검증된 계획대로 라벨·코멘트 적용 (이슈 쓰기 권한은 이 잡에만)
- 출력이 비었거나 스키마에 맞지 않으면 `agent:hold`

| route | 라벨 | 다음 처리 |
| --- | --- | --- |
| backend / docs | `agent:ready` + `team:*` | 담당 팀 에이전트 (예정) |
| needs_info | `agent:needs-info` | 작성자 답변 시 PM 재실행 |
| design_review | `agent:design-review` | 사람이 설계 검토 |
| hold | `agent:hold` | 사람 확인 (보호 영역, 조작 의심 등) |
| skip | `agent:skip` | 처리 안 함 (서버 문제 아님, 중복) |

## 알아둘 점
- `GITHUB_TOKEN`으로 붙인 라벨은 다른 워크플로를 트리거하지 않는다. 그래서 PM이 `bug` 등을 붙여도 Jira 연동(`create-jira-issue.yml`)은 실행되지 않는다. 다음 단계에서 GitHub App 토큰으로 전환하면 해결된다.
- 이슈 본문은 신뢰하지 않는 입력으로 다룬다. 지시문에 데이터/지시 구분을 명시했고, 에이전트는 읽기 전용 토큰으로 도구 없이 실행된다.

## 로컬 테스트
```bash
pip install jsonschema
python .github/scripts/agents/run_pm.py prompt --issue issue.json --out prompt.txt --schema-out schema.json
python .github/scripts/agents/run_pm.py plan --issue issue.json --decision decision.json --out plan.json
```
