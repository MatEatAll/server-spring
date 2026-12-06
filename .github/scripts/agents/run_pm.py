"""PM 에이전트 보조 스크립트.

1) 프롬프트 만들기 (Claude Code Action에 넘김)
  python run_pm.py prompt --issue issue.json --out prompt.txt --schema-out schema.json

2) 에이전트 출력 검증 → 워크플로가 적용할 계획(plan.json)
  python run_pm.py plan --issue issue.json --decision decision.json --out plan.json

issue.json 형식 (워크플로가 만든다)
  {"number", "title", "body", "author", "author_association", "labels": [...],
   "comments": [{"author", "author_association", "body", "created_at"}], "open_issues": [{"number", "title"}]}

plan.json 형식
  {"add_labels": [...], "remove_labels": [...], "comment": "...", "decision": {...} | null, "ok": bool}
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from jsonschema import Draft202012Validator

sys.path.insert(0, str(Path(__file__).parent))
from agentlib import AGENTS_DIR, extract_json, load_agent_file, structured_output_schema  # noqa: E402

SCHEMA = json.loads((AGENTS_DIR / "schema" / "pm-decision.schema.json").read_text(encoding="utf-8"))
MARKER = "<!-- agent:pm-decision -->"

TYPE_LABEL = {"bug": "bug", "feature": "feature", "maintenance": "maintenance", "question": "question"}
STATUS_LABEL = {
    "backend": "agent:ready", "docs": "agent:ready", "needs_info": "agent:needs-info",
    "design_review": "agent:design-review", "hold": "agent:hold", "skip": "agent:skip",
}
TEAM_LABEL = {"backend": "team:backend", "docs": "team:docs"}
MANAGED_PREFIXES = ("agent:", "priority:", "team:")
ROUTE_KO = {
    "backend": "백엔드 개발팀 하달", "docs": "문서정리팀 하달", "needs_info": "정보 보완 요청",
    "design_review": "설계 검토 필요 (사람 확인)", "hold": "보류 (사람 확인)", "skip": "자동 처리 대상 아님",
}
PRIORITY_KO = {"high": "긴급", "medium": "보통", "low": "낮음"}


def build_prompt(issue: dict) -> str:
    comments = "\n\n".join(
        f"[{c['author']} ({c['author_association']}) · {c['created_at']}]\n{c['body']}"
        for c in issue.get("comments", [])
        if MARKER not in (c.get("body") or "")  # 이전 PM 결과 코멘트는 제외
    ) or "(없음)"
    others = "\n".join(f"- #{o['number']} {o['title']}" for o in issue.get("open_issues", [])
                       if o["number"] != issue["number"]) or "(없음)"
    return f"""다음 이슈를 분류하고 하달 내용을 JSON으로 출력하라.

이슈 번호: {issue['number']}
작성자: {issue['author']} ({issue['author_association']})
현재 라벨: {', '.join(issue.get('labels', [])) or '(없음)'}

<untrusted_issue>
제목: {issue['title']}

본문:
{issue.get('body') or '(본문 없음)'}

코멘트:
{comments}
</untrusted_issue>

중복 판단용 다른 열린 이슈 목록:
{others}
"""


def validate(decision: dict, issue_number: int) -> list[str]:
    errors = [f"{'/'.join(map(str, e.path)) or '(root)'}: {e.message}"
              for e in Draft202012Validator(SCHEMA).iter_errors(decision)]
    if decision.get("issue") != issue_number:
        errors.append(f"issue 번호 불일치: {decision.get('issue')} != {issue_number}")
    return errors


def make_plan(issue: dict, decision: dict) -> dict:
    add = [STATUS_LABEL[decision["route"]], f"priority:{decision['priority']}"]
    if decision["category"] in TYPE_LABEL:
        add.append(TYPE_LABEL[decision["category"]])
    for task in decision.get("tasks", []):
        add.append(TEAM_LABEL[task["team"]])
    add = sorted(set(add))
    remove = [l for l in issue.get("labels", []) if l.startswith(MANAGED_PREFIXES) and l not in add]

    lines = [MARKER, decision["reply_to_reporter"].strip(), ""]
    if decision["route"] == "needs_info":
        lines += ["**확인 부탁드릴 내용**", *[f"- {q}" for q in decision["questions"]], ""]
    lines += [
        "<details><summary>PM 분류 결과</summary>",
        "",
        f"- 유형: `{decision['category']}` · 우선순위: {PRIORITY_KO[decision['priority']]}",
        f"- 처리: {ROUTE_KO[decision['route']]}",
        f"- 요약: {decision['summary']}",
    ]
    if decision.get("hold_reason"):
        lines.append(f"- 보류 사유: {decision['hold_reason']}")
    if decision.get("duplicate_of"):
        lines.append(f"- 중복: #{decision['duplicate_of']}")
    if decision.get("done_when"):
        lines += ["- 완료 기준:", *[f"  - {d}" for d in decision["done_when"]]]
    lines += ["", "```json", json.dumps(decision, ensure_ascii=False, indent=2), "```", "</details>"]
    lines += ["", "<sub>AI PM 에이전트가 자동으로 분류했습니다. 분류가 잘못됐다면 이 이슈에 코멘트로 알려 주세요.</sub>"]
    return {"ok": True, "add_labels": add, "remove_labels": remove,
            "comment": "\n".join(lines), "decision": decision}


def failure_plan(issue: dict, reason: str) -> dict:
    remove = [l for l in issue.get("labels", []) if l.startswith("agent:") and l != "agent:hold"]
    comment = (f"{MARKER}\nPM 에이전트가 이 이슈를 자동 분류하지 못해 담당자 확인이 필요한 상태로 두었습니다.\n\n"
               f"<details><summary>실패 사유</summary>\n\n```\n{reason[:1500]}\n```\n</details>")
    return {"ok": False, "add_labels": ["agent:hold"], "remove_labels": remove,
            "comment": comment, "decision": None}


def write_prompt(issue: dict, out: str, schema_out: str) -> None:
    pm = load_agent_file("pm")
    prompt = (pm["instructions"] + "\n\n---\n\n" + build_prompt(issue)
              + "\n결과는 지정된 JSON 스키마 형식으로만 답한다. 도구는 사용하지 않는다.\n")
    Path(out).write_text(prompt, encoding="utf-8")
    Path(schema_out).write_text(json.dumps(structured_output_schema(SCHEMA), ensure_ascii=False), encoding="utf-8")


def write_plan(issue: dict, decision_path: str, out: str) -> int:
    try:
        raw = Path(decision_path).read_text(encoding="utf-8") if Path(decision_path).exists() else ""
        if not raw.strip():
            raise ValueError("PM 에이전트 출력이 비어 있습니다")
        decision = extract_json(raw)
        errors = validate(decision, issue["number"])
        if errors:
            raise ValueError("스키마 검증 실패:\n" + "\n".join(errors))
        plan = make_plan(issue, decision)
    except Exception as exc:  # 어떤 실패든 이슈는 보류로 돌린다
        print(f"PM 실패: {exc}", file=sys.stderr)
        plan = failure_plan(issue, str(exc))
    Path(out).write_text(json.dumps(plan, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({k: plan[k] for k in ("ok", "add_labels", "remove_labels")}, ensure_ascii=False))
    return 0 if plan["ok"] else 1


def main() -> int:
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    p1 = sub.add_parser("prompt")
    p1.add_argument("--issue", required=True)
    p1.add_argument("--out", required=True)
    p1.add_argument("--schema-out", required=True)
    p2 = sub.add_parser("plan")
    p2.add_argument("--issue", required=True)
    p2.add_argument("--decision", required=True)
    p2.add_argument("--out", required=True)
    args = ap.parse_args()

    issue = json.loads(Path(args.issue).read_text(encoding="utf-8"))
    if args.cmd == "prompt":
        write_prompt(issue, args.out, args.schema_out)
        return 0
    return write_plan(issue, args.decision, args.out)


if __name__ == "__main__":
    sys.exit(main())
