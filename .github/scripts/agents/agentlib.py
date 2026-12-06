"""AI 에이전트 공통 유틸.

- .github/agents/<role>.md 파일(front matter + 역할 지시문)을 읽는다.
- 에이전트 출력에서 JSON을 꺼낸다.
- Claude Code의 --json-schema에 넘길 단순화된 스키마를 만든다.
"""
from __future__ import annotations

import copy
import json
import re
from pathlib import Path

AGENTS_DIR = Path(__file__).resolve().parents[2] / "agents"

_FRONT_MATTER = re.compile(r"\A---\s*\n(.*?)\n---\s*\n(.*)\Z", re.S)
_JSON_BLOCK = re.compile(r"```json\s*\n(.*?)\n```", re.S)


def load_agent_file(role: str) -> dict:
    """front matter(key: value 한 줄 형식)와 본문(역할 지시문)을 읽는다."""
    text = (AGENTS_DIR / f"{role}.md").read_text(encoding="utf-8")
    m = _FRONT_MATTER.match(text)
    if not m:
        raise ValueError(f"{role}.md: front matter(---)가 없습니다")
    meta: dict[str, str] = {}
    for line in m.group(1).splitlines():
        if ":" in line and not line.startswith(" "):
            k, v = line.split(":", 1)
            meta[k.strip()] = v.strip()
    for key in ("name", "model"):
        if not meta.get(key):
            raise ValueError(f"{role}.md: front matter에 {key}가 없습니다")
    meta["instructions"] = m.group(2).strip()
    return meta


def extract_json(text: str) -> dict:
    """에이전트 출력에서 마지막 ```json 블록(없으면 전체)을 JSON으로 파싱한다."""
    blocks = _JSON_BLOCK.findall(text)
    candidate = blocks[-1] if blocks else text.strip()
    return json.loads(candidate)


def structured_output_schema(schema: dict) -> dict:
    """--json-schema용 스키마. 조건부 규칙(allOf/if/then)과 메타 키는 빼고,
    전체 규칙 검증은 워크플로가 원래 스키마로 다시 한다."""
    s = copy.deepcopy(schema)
    for key in ("$schema", "$id", "allOf", "title"):
        s.pop(key, None)

    def strip(node):
        if isinstance(node, dict):
            node.pop("pattern", None)
            for v in node.values():
                strip(v)
        elif isinstance(node, list):
            for v in node:
                strip(v)

    strip(s)
    return s
