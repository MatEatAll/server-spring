#!/usr/bin/env python3
"""
API 변경을 모바일 개발자용 알림으로 바꿉니다.

  - oasdiff changelog(JSON): API 스펙이 어떻게 바뀌었는지
  - git diff: API 관련 파일(Controller, DTO 등) 중 무엇이 바뀌었는지 + diff 링크

  pr      : PR에 변경 요약 코멘트를 남깁니다. 같은 코멘트를 계속 갱신합니다.
  slack   : develop에 머지된 뒤 Slack Incoming Webhook으로 알림을 보냅니다.
  discord : develop에 머지된 뒤 Discord 봇으로 채널에 알림을 보냅니다.

표준 라이브러리만 사용하므로 별도 설치가 필요 없습니다.
로컬 확인: --dry-run 을 붙이면 전송하지 않고 출력만 합니다.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from oasdiff_ko import translate  # noqa: E402

# ko(기본) 또는 en. 워크플로 env NOTIFY_LANG 으로 바꿀 수 있습니다.
LANG = os.environ.get("NOTIFY_LANG", "ko").lower()

# API 관련 파일로 볼 경로 (정규식). 워크플로 env API_FILE_PATTERN 으로 바꿀 수 있습니다.
DEFAULT_FILE_PATTERN = (
    r"(Controller|Request|Response|Req|Res|Dto|DTO|Api|Advice|Enum|Code|Status|Type)"
    r"[A-Za-z0-9]*\.(java|kt)$"
    r"|/(controller|dto|api|web|request|response)/.*\.(java|kt)$"
)
FILE_PATTERN = re.compile(os.environ.get("API_FILE_PATTERN") or DEFAULT_FILE_PATTERN)
# 스펙 변경이 없어도 API 관련 파일이 바뀌면 Slack으로 알릴지
NOTIFY_ON_FILE_CHANGES = os.environ.get("NOTIFY_ON_FILE_CHANGES", "false").lower() == "true"
MAX_FILES = 15

MARKER = "<!-- api-change-notifier -->"

# (키, 제목) — 이 순서대로 표시됩니다.
CATEGORIES = [
    ("breaking", "🚨 호환성 깨짐 (앱 수정 필요)"),
    ("deprecated", "⚠️ 제거 예정 (Deprecated)"),
    ("added", "🆕 추가"),
    ("changed", "✏️ 변경"),
]
LEVEL_NAMES = {"error": 3, "err": 3, "warning": 2, "warn": 2, "info": 1}
SLACK_TEXT_LIMIT = 2900  # Slack section 블록 텍스트 한도는 3000자
NO_IMPACT = {"", "-", "없음", "none", "n/a", "x"}
FILE_STATUS = {"A": "추가", "M": "수정", "D": "삭제", "R": "이름 변경", "C": "복사", "T": "수정"}


# ---------------------------------------------------------------- 스펙 변경 분류

def load_changes(path: str | None) -> list[dict]:
    if not path:
        return []
    try:
        with open(path, encoding="utf-8") as f:
            raw = f.read().strip()
    except FileNotFoundError:
        return []
    if not raw or raw == "null":
        return []
    data = json.loads(raw)
    return data if isinstance(data, list) else []


def level_of(change: dict) -> int:
    value = change.get("level", 1)
    if isinstance(value, int):
        return value
    return LEVEL_NAMES.get(str(value).lower(), 1)


# oasdiff는 "선택(optional)" 필드 삭제를 호환 변경으로 보지만, 앱이 그 필드를 읽고 있다면 깨집니다.
# DTO에 required 표시가 없으면 모든 응답 필드가 optional로 나오므로 모바일 관점에서 호환성 깨짐으로 올립니다.
MOBILE_BREAKING_IDS = {
    "response-optional-property-removed",
    "optional-response-header-removed",
}


def category_of(change: dict) -> str:
    cid = change.get("id", "")
    if level_of(change) >= 3 or cid in MOBILE_BREAKING_IDS:
        return "breaking"
    if "deprecat" in cid or "sunset" in cid:
        return "deprecated"
    if cid.endswith("-added"):
        return "added"
    return "changed"


def group_changes(changes: list[dict]) -> dict[str, dict[str, list[str]]]:
    """카테고리 → 엔드포인트("GET /users/me") → 변경 설명 목록"""
    groups: dict[str, dict[str, list[str]]] = {key: {} for key, _ in CATEGORIES}
    for change in changes:
        category = category_of(change)
        method = (change.get("operation") or "").upper()
        endpoint = f"{method} {change.get('path') or ''}".strip() or "(공통 스키마)"
        text = change.get("text") or change.get("id") or "(설명 없음)"
        if LANG == "ko":
            text = translate(change.get("id", ""), text)
        if category == "changed" and level_of(change) == 2:
            text = "⚠️ " + text
        texts = groups[category].setdefault(endpoint, [])
        if text not in texts:
            texts.append(text)
    return groups


def count(groups: dict, key: str) -> int:
    return sum(len(texts) for texts in groups[key].values())


def has_spec_changes(groups: dict) -> bool:
    return any(groups[key] for key, _ in CATEGORIES)


def summary_line(groups: dict) -> str:
    parts = [f"{title.split(' ')[0]} {count(groups, key)}"
             for key, title in CATEGORIES if groups[key]]
    return " · ".join(parts)


# ---------------------------------------------------------------- 변경 파일 (git diff)

def changed_api_files(base: str | None, head: str) -> list[dict]:
    """base..head 사이에서 바뀐 API 관련 파일 목록"""
    if not base:
        return []
    try:
        out = subprocess.run(
            ["git", "diff", "--name-status", "-M", base, head],
            check=True, capture_output=True, text=True).stdout
    except (subprocess.CalledProcessError, FileNotFoundError) as error:
        print(f"::warning::git diff 실패: {error}")
        return []

    files = []
    for line in out.splitlines():
        cols = line.split("\t")
        if len(cols) < 2:
            continue
        status, path = cols[0][0], cols[-1]
        old_path = cols[1] if status in "RC" and len(cols) == 3 else None
        # 이름이 바뀐 경우 이전/이후 경로 중 하나라도 API 파일이면 포함
        candidates = [p for p in (old_path, path) if p and "/test/" not in p]
        if not any(FILE_PATTERN.search(p) for p in candidates):
            continue
        files.append({
            "status": FILE_STATUS.get(status, status),
            "path": path,
            "old_path": old_path,
        })
    return files


def diff_page_url(server: str, repo: str, base: str, head: str, pr_number=None) -> str:
    if pr_number:
        return f"{server}/{repo}/pull/{pr_number}/files"
    return f"{server}/{repo}/compare/{base}...{head}"


def file_diff_url(page_url: str, path: str) -> str:
    # GitHub의 파일별 diff 앵커는 경로의 SHA-256 입니다.
    return f"{page_url}#diff-{hashlib.sha256(path.encode('utf-8')).hexdigest()}"


def file_label(f: dict) -> str:
    if f["old_path"]:
        return f"{short_path(f['old_path'])} → {short_path(f['path'])}"
    return short_path(f["path"])


def short_path(path: str) -> str:
    # src/main/java/com/example/... 처럼 긴 경로는 앞부분을 줄입니다.
    return re.sub(r"^.*?src/main/(java|kotlin)/", "…/", path)


# ---------------------------------------------------------------- 렌더링

def render_markdown(groups: dict) -> str:
    lines: list[str] = []
    for key, title in CATEGORIES:
        if not groups[key]:
            continue
        lines.append(f"### {title} ({count(groups, key)})")
        for endpoint, texts in groups[key].items():
            lines.append(f"- `{endpoint}`")
            lines.extend(f"  - {t}" for t in texts)
        lines.append("")
    return "\n".join(lines).rstrip()


def render_files_markdown(files: list[dict], page_url: str) -> str:
    lines = [f"### 📂 관련 변경 파일 ({len(files)}) · [전체 diff 보기]({page_url})"]
    for f in files[:MAX_FILES]:
        label = file_label(f)
        lines.append(f"- {f['status']} [`{label}`]({file_diff_url(page_url, f['path'])})")
    if len(files) > MAX_FILES:
        lines.append(f"- … 외 {len(files) - MAX_FILES}개")
    return "\n".join(lines)


def slack_escape(text: str) -> str:
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def truncate(text: str, limit: int = SLACK_TEXT_LIMIT) -> str:
    if len(text) <= limit:
        return text
    return text[: limit - 30].rstrip() + "\n…(생략됨, 전체는 PR 참고)"


def render_slack_sections(groups: dict) -> list[str]:
    sections = []
    for key, title in CATEGORIES:
        if not groups[key]:
            continue
        lines = [f"*{title}* ({count(groups, key)})"]
        for endpoint, texts in groups[key].items():
            lines.append(f"• `{slack_escape(endpoint)}`")
            lines.extend(f"      ◦ {slack_escape(t)}" for t in texts)
        sections.append(truncate("\n".join(lines)))
    return sections


def render_files_slack(files: list[dict], page_url: str) -> str:
    lines = [f"*📂 관련 변경 파일* ({len(files)}) · <{page_url}|전체 diff 보기>"]
    for f in files[:MAX_FILES]:
        label = slack_escape(file_label(f))
        lines.append(f"• {f['status']} <{file_diff_url(page_url, f['path'])}|{label}>")
    if len(files) > MAX_FILES:
        lines.append(f"• … 외 {len(files) - MAX_FILES}개")
    return truncate("\n".join(lines))


def extract_mobile_impact(body: str | None) -> str:
    """PR 본문의 '## 📱 모바일 영향' 섹션 내용을 꺼냅니다."""
    if not body:
        return ""
    body = re.sub(r"<!--.*?-->", "", body, flags=re.S).replace("\r\n", "\n")
    match = re.search(r"^#{2,4}[^\n]*모바일 영향[^\n]*\n(.*?)(?=^#{1,4}\s|\Z)",
                      body, flags=re.S | re.M)
    if not match:
        return ""
    text = match.group(1).strip()
    return "" if text.lower() in NO_IMPACT else text


# ---------------------------------------------------------------- HTTP

def github_api() -> str:
    return os.environ.get("GITHUB_API_URL", "https://api.github.com")


def http_json(method: str, url: str, token: str | None = None, payload=None):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    headers = {"Accept": "application/vnd.github+json", "User-Agent": "api-change-notifier"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if data is not None:
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(url, data=data, method=method, headers=headers)
    with urllib.request.urlopen(request, timeout=15) as response:
        raw = response.read()
    return json.loads(raw) if raw else None


def upsert_pr_comment(repo: str, number: str, body: str, token: str, create: bool) -> None:
    api = github_api()
    existing = None
    page = 1
    while True:
        items = http_json("GET", f"{api}/repos/{repo}/issues/{number}/comments"
                                 f"?per_page=100&page={page}", token) or []
        for item in items:
            if MARKER in (item.get("body") or ""):
                existing = item
        if len(items) < 100:
            break
        page += 1

    if existing:
        http_json("PATCH", f"{api}/repos/{repo}/issues/comments/{existing['id']}",
                  token, {"body": body})
        print(f"PR 코멘트 갱신: {existing.get('html_url')}")
    elif create:
        created = http_json("POST", f"{api}/repos/{repo}/issues/{number}/comments",
                            token, {"body": body})
        print(f"PR 코멘트 작성: {(created or {}).get('html_url')}")
    else:
        print("API 변경 없음 — 코멘트 생략")


def fetch_pr_for_commit(repo: str, sha: str, token: str | None) -> dict | None:
    try:
        prs = http_json("GET", f"{github_api()}/repos/{repo}/commits/{sha}/pulls", token)
    except (urllib.error.URLError, ValueError) as error:
        print(f"::warning::커밋에 연결된 PR을 찾지 못했습니다: {error}")
        return None
    return prs[0] if prs else None


def set_output(name: str, value: str) -> None:
    path = os.environ.get("GITHUB_OUTPUT")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write(f"{name}={value}\n")


def github_context() -> tuple[str, str, str]:
    repo = os.environ.get("GITHUB_REPOSITORY", "owner/repo")
    head = os.environ.get("GITHUB_SHA") or "HEAD"
    server = os.environ.get("GITHUB_SERVER_URL", "https://github.com")
    return repo, head, server


SPEC_UNAVAILABLE_NOTE = "base 커밋의 API 스펙을 만들지 못해 스펙 비교는 건너뛰었습니다. 아래 파일 변경을 직접 확인해 주세요."


# ---------------------------------------------------------------- 명령

def cmd_pr(args) -> int:
    groups = group_changes(load_changes(args.changelog))
    spec_changed = has_spec_changes(groups)
    has_breaking = bool(groups["breaking"])
    set_output("has_breaking", str(has_breaking).lower())

    repo, head, server = github_context()
    files = changed_api_files(args.base_sha, head)
    page_url = diff_page_url(server, repo, args.base_sha, head, args.pr_number)

    lines = [MARKER, "## 📱 API 변경 사항"]
    if args.spec_unavailable:
        lines.append(f"> [!NOTE]\n> {SPEC_UNAVAILABLE_NOTE}")
    elif not spec_changed:
        lines.append("API 스펙 변경이 없습니다. ✅")
        if files:
            lines.append("API 관련 파일이 바뀌었으니, 응답 값이나 동작이 바뀌지 않았는지 확인해 주세요.")
    else:
        lines.append(f"{summary_line(groups)} — 머지되면 이 내용이 Slack·Discord로 모바일 팀에 공유됩니다.")
        if has_breaking:
            lines += ["", "> [!WARNING]",
                      "> 호환성이 깨지는 변경이 있습니다. 이미 배포된 앱 버전이 영향을 받을 수 있으니 "
                      "모바일 팀과 대응 일정을 맞춰주세요."]
        lines += ["", render_markdown(groups)]
    if files:
        lines += ["", render_files_markdown(files, page_url)]
    if spec_changed or files:
        lines += ["", "<sub>PR 본문의 **📱 모바일 영향** 섹션도 머지 후 알림에 함께 포함됩니다.</sub>"]
    body = "\n".join(lines)

    if args.dry_run:
        print(body)
        return 0

    token = os.environ["GITHUB_TOKEN"]
    try:
        # 알릴 내용이 없으면 새 코멘트는 만들지 않고, 기존 코멘트만 갱신합니다.
        upsert_pr_comment(repo, args.pr_number, body, token,
                          create=spec_changed or bool(files) or args.spec_unavailable)
    except urllib.error.HTTPError as error:
        if error.code in (403, 404):
            # 포크에서 온 PR은 토큰에 쓰기 권한이 없습니다.
            print(f"::warning::PR 코멘트를 남길 권한이 없습니다 ({error.code}).")
            print(body)
            return 0
        raise
    return 0


def show_file_list(groups: dict) -> bool:
    """머지 후 알림에 파일 목록을 넣을지.

    스펙 변경이 있으면 엔드포인트별 변경 내용으로 충분하므로 링크만 남깁니다.
    스펙 비교를 못 했거나 파일만 바뀐 경우에는 파일 목록이 유일한 정보라 넣습니다.
    (PR 코멘트에는 항상 파일 목록을 넣습니다.)
    """
    return not has_spec_changes(groups)


def build_slack_payload(groups: dict, files: list[dict], page_url: str, pr: dict | None,
                        repo: str, sha: str, server: str, spec_unavailable: bool) -> dict:
    has_breaking = bool(groups["breaking"])
    spec_changed = has_spec_changes(groups)
    header = "📱 백엔드 API 변경 알림" + (" — 🚨 호환성 깨짐 포함" if has_breaking else "")

    if pr:
        title = slack_escape(pr.get("title", ""))
        context = (f"<{pr['html_url']}|#{pr['number']} {title}>"
                   f" · by {slack_escape(pr.get('user', {}).get('login', ''))}")
    else:
        context = f"<{server}/{repo}/commit/{sha}|{sha[:7]}>"

    if spec_unavailable:
        summary = f"⚠️ {SPEC_UNAVAILABLE_NOTE}"
    elif spec_changed:
        summary = summary_line(groups)
    else:
        summary = "API 스펙 변경은 없지만, API 관련 코드가 바뀌었습니다. 동작 변경이 있는지 확인해 주세요."

    blocks = [
        {"type": "header", "text": {"type": "plain_text", "text": header[:150], "emoji": True}},
        {"type": "context", "elements": [{"type": "mrkdwn", "text": context}]},
        {"type": "section", "text": {"type": "mrkdwn", "text": summary}},
    ]

    impact = extract_mobile_impact(pr.get("body") if pr else None)
    if impact:
        blocks.append({"type": "section", "text": {
            "type": "mrkdwn",
            "text": truncate("*📝 작성자 코멘트 (모바일 영향)*\n" + slack_escape(impact))}})

    for section in render_slack_sections(groups):
        blocks.append({"type": "divider"})
        blocks.append({"type": "section", "text": {"type": "mrkdwn", "text": section}})

    if show_file_list(groups) and files:
        blocks.append({"type": "divider"})
        blocks.append({"type": "section",
                       "text": {"type": "mrkdwn", "text": render_files_slack(files, page_url)}})
    else:
        blocks.append({"type": "context", "elements": [
            {"type": "mrkdwn", "text": f"🔍 <{page_url}|전체 변경 보기>"}]})

    fallback = f"{header}: {summary}"
    return {"text": fallback, "blocks": blocks}


# ---------------------------------------------------------------- Discord

DISCORD_DESC_LIMIT = 3800    # embed description 한도 4096자
DISCORD_TOTAL_LIMIT = 5800   # 메시지 안 embed 전체 합계 한도 6000자


def discord_escape(text: str) -> str:
    # 필드명의 _ 나 * 가 서식으로 해석되지 않도록 이스케이프합니다.
    return re.sub(r"([\\*_~|`>])", r"\\\1", text)


def discord_code(text: str) -> str:
    return "`" + text.replace("`", "'") + "`"


def render_discord_sections(groups: dict) -> str:
    lines = []
    for key, title in CATEGORIES:
        if not groups[key]:
            continue
        lines.append(f"\n**{title}** ({count(groups, key)})")
        for endpoint, texts in groups[key].items():
            lines.append(f"• {discord_code(endpoint)}")
            lines.extend(f"　◦ {discord_escape(t)}" for t in texts)
    return "\n".join(lines)


def render_files_discord(files: list[dict], page_url: str, limit: int) -> str:
    # 링크가 중간에 잘리지 않도록 줄 단위로 한도까지만 담습니다.
    lines = [f"[전체 diff 보기]({page_url})"]
    shown = 0
    for f in files[:MAX_FILES]:
        line = (f"• {f['status']} [{discord_escape(file_label(f))}]"
                f"({file_diff_url(page_url, f['path'])})")
        if len("\n".join(lines + [line])) > limit - 20:
            break
        lines.append(line)
        shown += 1
    if len(files) > shown:
        lines.append(f"• … 외 {len(files) - shown}개")
    return "\n".join(lines)


def build_discord_payload(groups: dict, files: list[dict], page_url: str, pr: dict | None,
                          repo: str, sha: str, server: str, spec_unavailable: bool,
                          mention_ids: str = "") -> dict:
    has_breaking = bool(groups["breaking"])
    spec_changed = has_spec_changes(groups)
    title = "📱 백엔드 API 변경 알림" + (" — 🚨 호환성 깨짐 포함" if has_breaking else "")

    if pr:
        url = pr["html_url"]
        context = (f"[#{pr['number']} {discord_escape(pr.get('title', ''))}]({url})"
                   f" · by {discord_escape(pr.get('user', {}).get('login', ''))}")
    else:
        url = f"{server}/{repo}/commit/{sha}"
        context = f"[{sha[:7]}]({url})"

    if spec_unavailable:
        summary = f"⚠️ {SPEC_UNAVAILABLE_NOTE}"
        color = 0xF59E0B
    elif spec_changed:
        summary = summary_line(groups)
        color = 0xEF4444 if has_breaking else 0x3B82F6
    else:
        summary = "API 스펙 변경은 없지만, API 관련 코드가 바뀌었습니다. 동작 변경이 있는지 확인해 주세요."
        color = 0x6B7280

    parts = [context, "", f"**{summary}**"]
    impact = extract_mobile_impact(pr.get("body") if pr else None)
    if impact:
        parts += ["", "**📝 작성자 코멘트 (모바일 영향)**", truncate(impact, 1000)]
    sections = render_discord_sections(groups)
    if sections:
        parts.append(sections)

    show_files = show_file_list(groups) and bool(files)
    description = truncate("\n".join(parts), DISCORD_DESC_LIMIT - 200)
    if not show_files:
        description += f"\n\n🔍 [전체 변경 보기]({page_url})"

    embeds = [{
        "title": title[:256],
        "url": url,
        "description": description,
        "color": color,
        "footer": {"text": repo.split("/")[-1]},
    }]
    if show_files:
        used = sum(len(e["title"]) + len(e["description"]) + len(e["footer"]["text"])
                   for e in embeds)
        files_title = f"📂 관련 변경 파일 ({len(files)})"
        budget = min(4000, DISCORD_TOTAL_LIMIT - used - len(files_title))
        embeds.append({
            "title": files_title,
            "description": render_files_discord(files, page_url, budget),
            "color": color,
        })

    user_ids = [i.strip() for i in mention_ids.split(",") if i.strip().isdigit()]
    return {
        "content": " ".join(f"<@{i}>" for i in user_ids),
        # PR 본문의 @everyone 등은 무시하고 지정한 사용자만 멘션합니다.
        "allowed_mentions": {"parse": [], "users": user_ids},
        "embeds": embeds,
    }


def prepare_notification(args):
    """머지 후 알림(Slack/Discord) 공통 준비. 알릴 내용이 없으면 None."""
    groups = group_changes(load_changes(args.changelog))
    repo, head, server = github_context()
    files = changed_api_files(args.base_sha, head)

    spec_changed = has_spec_changes(groups)
    should_notify = spec_changed or (files and (NOTIFY_ON_FILE_CHANGES or args.spec_unavailable))
    if not should_notify:
        return None

    pr = None
    if args.pr_json:
        with open(args.pr_json, encoding="utf-8") as f:
            pr = json.load(f)
    elif "GITHUB_REPOSITORY" in os.environ:
        pr = fetch_pr_for_commit(repo, head, os.environ.get("GITHUB_TOKEN"))

    # 머지된 PR이 있으면 PR의 Files 탭, 없으면 compare 화면으로 연결합니다.
    page_url = diff_page_url(server, repo, args.base_sha, head, pr["number"] if pr else None)
    return groups, files, page_url, pr, repo, head, server


def post_json(url: str, payload: dict, headers: dict | None = None) -> int:
    request = urllib.request.Request(
        url, data=json.dumps(payload).encode("utf-8"), method="POST",
        headers={"Content-Type": "application/json", "User-Agent": "api-change-notifier",
                 **(headers or {})})
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            return response.status
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", "replace")[:500]
        raise SystemExit(f"::error::전송 실패: {error.code} {detail}")


def cmd_slack(args) -> int:
    webhook = os.environ.get("SLACK_WEBHOOK_URL")
    if not webhook and not args.dry_run:
        print("::notice::SLACK_WEBHOOK_URL 시크릿이 없어 Slack 알림을 건너뜁니다.")
        return 0

    prepared = prepare_notification(args)
    if prepared is None:
        print("알릴 API 변경 없음 — Slack 알림 생략")
        return 0
    payload = build_slack_payload(*prepared, args.spec_unavailable)

    if args.dry_run:
        print(json.dumps(payload, ensure_ascii=False, indent=2))
        return 0
    print(f"Slack 알림 전송: {post_json(webhook, payload)}")
    return 0


def cmd_discord(args) -> int:
    token = os.environ.get("DISCORD_BOT_TOKEN")
    channel = os.environ.get("DISCORD_CHANNEL_ID")
    if not (token and channel) and not args.dry_run:
        print("::notice::DISCORD_BOT_TOKEN 또는 Discord 채널 ID가 없어 Discord 알림을 건너뜁니다.")
        return 0

    prepared = prepare_notification(args)
    if prepared is None:
        print("알릴 API 변경 없음 — Discord 알림 생략")
        return 0
    payload = build_discord_payload(*prepared, args.spec_unavailable,
                                    os.environ.get("DISCORD_MENTION_USER_ID", ""))

    if args.dry_run:
        print(json.dumps(payload, ensure_ascii=False, indent=2))
        return 0
    status = post_json(f"https://discord.com/api/v10/channels/{channel}/messages", payload,
                       {"Authorization": f"Bot {token}"})
    print(f"Discord 알림 전송: {status}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)

    def common(p):
        p.add_argument("--changelog", help="oasdiff changelog JSON 파일")
        p.add_argument("--base-sha", help="비교 기준 커밋 (변경 파일 목록용)")
        p.add_argument("--spec-unavailable", action="store_true",
                       help="base 스펙 생성에 실패해 파일 변경만 알릴 때")
        p.add_argument("--dry-run", action="store_true")

    pr = sub.add_parser("pr", help="PR에 변경 요약 코멘트")
    common(pr)
    pr.add_argument("--pr-number")

    for name, help_text in (("slack", "Slack 알림 전송"), ("discord", "Discord 알림 전송")):
        notify = sub.add_parser(name, help=help_text)
        common(notify)
        notify.add_argument("--pr-json", help="(테스트용) PR 정보 JSON 파일")

    args = parser.parse_args()
    if args.command == "pr" and not args.dry_run and not args.pr_number:
        parser.error("--pr-number가 필요합니다.")
    return {"pr": cmd_pr, "slack": cmd_slack, "discord": cmd_discord}[args.command](args)


if __name__ == "__main__":
    sys.exit(main())
