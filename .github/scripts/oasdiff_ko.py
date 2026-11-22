"""
oasdiff 변경 설명의 한국어 번역 템플릿.

oasdiff는 한국어 출력을 지원하지 않으므로, 영어 문장 템플릿(%s 자리)에서 값을 뽑아
한국어 템플릿({0}, {1}, ...)에 채워 넣습니다.

- 키: oasdiff 변경 id (changelog JSON의 "id")
- 값: (영어 템플릿, 한국어 템플릿)
  영어 템플릿은 oasdiff 저장소 checker/localizations_src/en/messages.yaml 과 같아야 합니다.
- 목록에 없거나, oasdiff 버전이 바뀌어 영어 문장이 달라지면 영어 원문을 그대로 표시합니다.
  필요한 항목은 같은 형식으로 추가하면 됩니다.
"""
from __future__ import annotations

import re

KO: dict[str, tuple[str, str]] = {
    # ---- 엔드포인트 / API 전체
    "endpoint-added": ("endpoint added", "엔드포인트 추가됨"),
    "endpoint-deprecated": ("endpoint deprecated", "엔드포인트 deprecated 처리됨 (제거 예정)"),
    "endpoint-reactivated": ("endpoint reactivated", "엔드포인트 deprecated 해제됨"),
    "api-path-removed-without-deprecation": ("API path removed without deprecation", "deprecated 예고 없이 API 경로 삭제됨"),
    "api-path-removed-with-deprecation": ("API path removed with deprecation", "deprecated 처리됐던 API 경로 삭제됨"),
    "api-removed-without-deprecation": ("API removed without deprecation", "deprecated 예고 없이 API 삭제됨"),
    "api-removed-with-deprecation": ("API removed with deprecation", "deprecated 처리됐던 API 삭제됨"),
    "api-version-changed": ("the API version changed from %s to %s", "API 버전 변경: {0} → {1}"),
    "api-operation-id-removed": ("API operation id %s removed and replaced with %s", "operationId 변경: {0} → {1} (생성 코드의 메서드명이 바뀔 수 있음)"),
    "api-operation-id-added": ("API operation id %s was added", "operationId {0} 추가됨"),
    "api-tag-removed": ("API tag %s removed", "API 태그 {0} 삭제됨"),
    "api-tag-added": ("API tag %s added", "API 태그 {0} 추가됨"),
    "api-schema-removed": ("removed the schema %s", "스키마 {0} 삭제됨"),
    "webhook-added": ("webhook %s added", "웹훅 {0} 추가됨"),
    "webhook-removed": ("webhook %s removed", "웹훅 {0} 삭제됨"),

    # ---- 요청 파라미터 (query / path / header / cookie)
    "new-required-request-parameter": ("added the new required %s request parameter %s", "필수 {0} 파라미터 {1} 추가됨"),
    "new-optional-request-parameter": ("added the new optional %s request parameter %s", "선택 {0} 파라미터 {1} 추가됨"),
    "new-request-path-parameter": ("added the new path request parameter %s", "path 파라미터 {0} 추가됨"),
    "new-required-request-default-parameter-to-existing-path": ("added the new required %s request parameter %s to all path's operations", "경로의 모든 API에 필수 {0} 파라미터 {1} 추가됨"),
    "new-optional-request-default-parameter-to-existing-path": ("added the new optional %s request parameter %s to all path's operations", "경로의 모든 API에 선택 {0} 파라미터 {1} 추가됨"),
    "request-parameter-removed": ("deleted the %s request parameter %s", "{0} 파라미터 {1} 삭제됨"),
    "request-parameter-removed-with-deprecation": ("deleted the %s request parameter %s with deprecation", "deprecated 처리됐던 {0} 파라미터 {1} 삭제됨"),
    "request-parameter-deprecated": ("%s request parameter %s was deprecated", "{0} 파라미터 {1} deprecated 처리됨"),
    "request-parameter-reactivated": ("%s request parameter %s was reactivated", "{0} 파라미터 {1} deprecated 해제됨"),
    "request-parameter-became-required": ("the %s request parameter %s became required", "{0} 파라미터 {1}: 필수로 변경"),
    "request-parameter-became-optional": ("the %s request parameter %s became optional", "{0} 파라미터 {1}: 선택(optional)으로 변경"),
    "request-parameter-became-nullable": ("the %s request parameter %s became nullable", "{0} 파라미터 {1}: null 허용으로 변경"),
    "request-parameter-became-not-nullable": ("the %s request parameter %s became not nullable", "{0} 파라미터 {1}: null 불가로 변경"),
    "request-parameter-became-enum": ("the %s request parameter %s was restricted to a list of enum values", "{0} 파라미터 {1}: 정해진 enum 값만 허용"),
    "request-parameter-became-not-enum": ("removed the enum constraint from the %s request parameter %s", "{0} 파라미터 {1}: enum 제약 제거됨"),
    "request-parameter-enum-value-added": ("added the new enum value %s to the %s request parameter %s", "{1} 파라미터 {2}: enum 값 {0} 추가됨"),
    "request-parameter-enum-value-removed": ("removed the enum value %s from the %s request parameter %s", "{1} 파라미터 {2}: enum 값 {0} 삭제됨"),
    "request-parameter-default-value-added": ("for the %s request parameter %s, default value %s was added", "{0} 파라미터 {1}: 기본값 {2} 추가됨"),
    "request-parameter-default-value-changed": ("for the %s request parameter %s, default value was changed from %s to %s", "{0} 파라미터 {1}: 기본값 변경 {2} → {3}"),
    "request-parameter-default-value-removed": ("for the %s request parameter %s, default value %s was removed", "{0} 파라미터 {1}: 기본값 {2} 제거됨"),
    "request-parameter-type-changed": ("for the %s request parameter %s, the %s was changed from %s to %s", "{0} 파라미터 {1}: {2} 변경 {3} → {4}"),
    "request-parameter-type-generalized": ("for the %s request parameter %s, the %s was widened from %s to %s", "{0} 파라미터 {1}: {2} 확장 {3} → {4} (하위 호환)"),
    "request-parameter-property-type-changed": ("for the %s request parameter %s, the %s of property %s was changed from %s to %s", "{0} 파라미터 {1}의 필드 {3}: {2} 변경 {4} → {5}"),
    "request-parameter-property-became-nullable": ("the %s property of the %s request parameter %s became nullable", "{1} 파라미터 {2}의 필드 {0}: null 허용으로 변경"),
    "request-parameter-property-became-not-nullable": ("the %s property of the %s request parameter %s became not nullable", "{1} 파라미터 {2}의 필드 {0}: null 불가로 변경"),

    # ---- 요청 헤더
    "new-required-request-header-property": ("added the new required %s request header's property %s", "요청 헤더 {0}에 필수 필드 {1} 추가됨"),
    "request-header-property-became-required": ("the %s request header's property %s became required", "요청 헤더 {0}의 필드 {1}: 필수로 변경"),
    "request-header-property-became-enum": ("the %s request header's property %s was restricted to a list of enum values", "요청 헤더 {0}의 필드 {1}: 정해진 enum 값만 허용"),

    # ---- 요청 본문
    "request-body-added-required": ("added required request body", "필수 요청 본문 추가됨"),
    "request-body-added-optional": ("added optional request body", "선택 요청 본문 추가됨"),
    "request-body-removed": ("removed the request body", "요청 본문 삭제됨"),
    "request-body-became-required": ("request body became required", "요청 본문: 필수로 변경"),
    "request-body-became-optional": ("request body became optional", "요청 본문: 선택(optional)으로 변경"),
    "request-body-became-nullable": ("the request's body became nullable", "요청 본문: null 허용으로 변경"),
    "request-body-became-not-nullable": ("the request's body became not nullable", "요청 본문: null 불가로 변경"),
    "request-body-type-changed": ("the request's body %s changed from %s to %s", "요청 본문: {0} 변경 {1} → {2}"),
    "request-body-type-generalized": ("the request's body %s was widened from %s to %s", "요청 본문: {0} 확장 {1} → {2} (하위 호환)"),
    "request-body-type-compatible": ("the request's body %s changed from %s to %s (backward compatible)", "요청 본문: {0} 변경 {1} → {2} (하위 호환)"),
    "request-body-media-type-added": ("added the media type %s to the request body", "요청 본문에 미디어 타입 {0} 추가됨"),
    "request-body-media-type-removed": ("removed the media type %s from the request body", "요청 본문에서 미디어 타입 {0} 삭제됨"),
    "request-body-became-enum": ("request body was restricted to a list of enum values", "요청 본문: 정해진 enum 값만 허용"),
    "request-body-became-not-enum": ("removed the enum constraint from the request body", "요청 본문: enum 제약 제거됨"),
    "request-body-enum-value-added": ("request body enum value added %s", "요청 본문: enum 값 {0} 추가됨"),
    "request-body-enum-value-removed": ("request body enum value removed %s", "요청 본문: enum 값 {0} 삭제됨"),
    "request-body-default-value-added": ("the request body %s default value %s was added", "요청 본문 {0}: 기본값 {1} 추가됨"),
    "request-body-default-value-changed": ("the request body %s default value changed from %s to %s", "요청 본문 {0}: 기본값 변경 {1} → {2}"),
    "request-body-default-value-removed": ("the request body %s default value %s was removed", "요청 본문 {0}: 기본값 {1} 제거됨"),

    # ---- 요청 필드 (본문 안의 property)
    "new-required-request-property": ("added the new required request property %s", "필수 요청 필드 {0} 추가됨"),
    "new-required-request-property-with-default": ("added the new required request property %s with a default value", "필수 요청 필드 {0} 추가됨 (기본값 있음)"),
    "new-optional-request-property": ("added the new optional request property %s", "선택 요청 필드 {0} 추가됨"),
    "request-property-removed": ("removed the request property %s", "요청 필드 {0} 삭제됨"),
    "request-property-removed-with-deprecation": ("removed the deprecated request property %s", "deprecated 처리됐던 요청 필드 {0} 삭제됨"),
    "request-property-deprecated": ("request property %s deprecated", "요청 필드 {0} deprecated 처리됨"),
    "request-property-reactivated": ("request property %s reactivated", "요청 필드 {0} deprecated 해제됨"),
    "request-property-became-required": ("the request property %s became required", "요청 필드 {0}: 필수로 변경"),
    "request-property-became-required-with-default": ("the request property %s with a default value became required", "요청 필드 {0}: 필수로 변경 (기본값 있음)"),
    "request-property-became-optional": ("the request property %s became optional", "요청 필드 {0}: 선택(optional)으로 변경"),
    "request-property-became-nullable": ("the request property %s became nullable", "요청 필드 {0}: null 허용으로 변경"),
    "request-property-became-not-nullable": ("the request property %s became not nullable", "요청 필드 {0}: null 불가로 변경"),
    "request-property-became-enum": ("request property %s was restricted to a list of enum values", "요청 필드 {0}: 정해진 enum 값만 허용"),
    "request-property-became-not-enum": ("removed the enum constraint from the request property %s", "요청 필드 {0}: enum 제약 제거됨"),
    "request-property-enum-value-added": ("added the new %s enum value to the request property %s", "요청 필드 {1}: enum 값 {0} 추가됨"),
    "request-property-enum-value-removed": ("removed the enum value %s of the request property %s", "요청 필드 {1}: enum 값 {0} 삭제됨"),
    "request-property-type-changed": ("the %s request property %s changed from %s to %s", "요청 필드 {0}: {1} 변경 {2} → {3}"),
    "request-property-type-generalized": ("the %s request property %s was widened from %s to %s", "요청 필드 {0}: {1} 확장 {2} → {3} (하위 호환)"),
    "request-property-type-compatible": ("the %s request property %s changed from %s to %s (backward compatible)", "요청 필드 {0}: {1} 변경 {2} → {3} (하위 호환)"),
    "request-property-default-value-added": ("the %s request property default value %s was added", "요청 필드 {0}: 기본값 {1} 추가됨"),
    "request-property-default-value-changed": ("the %s request property default value changed from %s to %s", "요청 필드 {0}: 기본값 변경 {1} → {2}"),
    "request-property-default-value-removed": ("the %s request property default value %s was removed", "요청 필드 {0}: 기본값 {1} 제거됨"),

    # ---- 응답 상태 코드 / 미디어 타입 / 헤더
    "response-success-status-added": ("added the success response with the status %s", "성공 응답 {0} 추가됨"),
    "response-success-status-removed": ("removed the success response with the status %s", "성공 응답 {0} 삭제됨"),
    "response-non-success-status-added": ("added the non-success response with the status %s", "에러 응답 {0} 추가됨"),
    "response-non-success-status-removed": ("removed the non-success response with the status %s", "에러 응답 {0} 삭제됨"),
    "response-media-type-added": ("added the media type %s for the response with the status %s", "응답 미디어 타입 {0} 추가됨 (HTTP {1})"),
    "response-media-type-removed": ("removed the media type %s for the response with the status %s", "응답 미디어 타입 {0} 삭제됨 (HTTP {1})"),
    "response-media-type-name-changed": ("media type %s was changed to %s for the response status %s", "응답 미디어 타입 변경 {0} → {1} (HTTP {2})"),
    "response-header-added": ("the response header %s was added for the status %s", "응답 헤더 {0} 추가됨 (HTTP {1})"),
    "required-response-header-removed": ("the mandatory response header %s removed for the status %s", "필수 응답 헤더 {0} 삭제됨 (HTTP {1})"),
    "optional-response-header-removed": ("the optional response header %s removed for the status %s", "선택 응답 헤더 {0} 삭제됨 (HTTP {1})"),
    "response-header-became-optional": ("the response header %s became optional for the status %s", "응답 헤더 {0}: 선택(optional)으로 변경 (HTTP {1})"),
    "response-header-became-nullable": ("the response header %s became nullable for the status %s", "응답 헤더 {0}: null 허용으로 변경 (HTTP {1})"),
    "response-header-became-not-nullable": ("the response header %s became not nullable for the status %s", "응답 헤더 {0}: null 불가로 변경 (HTTP {1})"),
    "response-header-type-changed": ("the %s response header's %s changed from %s to %s for the status %s", "응답 헤더 {0}: {1} 변경 {2} → {3} (HTTP {4})"),

    # ---- 응답 본문
    "response-body-became-nullable": ("the response's body became nullable", "응답 본문: null 허용으로 변경"),
    "response-body-became-not-nullable": ("the response's body became not nullable", "응답 본문: null 불가로 변경"),
    "response-body-type-changed": ("the response's body %s changed from %s to %s for status %s", "응답 본문: {0} 변경 {1} → {2} (HTTP {3})"),
    "response-body-type-generalized": ("the response's body %s was widened from %s to %s for status %s", "응답 본문: {0} 확장 {1} → {2} (HTTP {3})"),
    "response-body-type-specialized": ("the response's body %s was narrowed from %s to %s for status %s", "응답 본문: {0} 축소 {1} → {2} (HTTP {3})"),
    "response-body-type-compatible": ("the response's body %s changed from %s to %s for status %s (backward compatible)", "응답 본문: {0} 변경 {1} → {2} (HTTP {3}, 하위 호환)"),
    "response-mediatype-became-enum": ("the response schema %s for the response status %s was restricted to a list of enum values", "응답 스키마 {0}: 정해진 enum 값만 반환 (HTTP {1})"),
    "response-mediatype-became-not-enum": ("removed the enum constraint from the response schema %s for the response status %s", "응답 스키마 {0}: enum 제약 제거됨 (HTTP {1})"),
    "response-mediatype-enum-value-added": ("added the new %s enum value to the response schema %s for the response status %s", "응답 스키마 {1}: enum 값 {0} 추가됨 (HTTP {2})"),
    "response-mediatype-enum-value-removed": ("response schema %s enum value removed %s", "응답 스키마 {0}: enum 값 {1} 삭제됨"),

    # ---- 응답 필드 (본문 안의 property)
    "response-required-property-added": ("added the required property %s to the response with the %s status", "응답 필드 {0} 추가됨 (항상 포함, HTTP {1})"),
    "response-optional-property-added": ("added the optional property %s to the response with the %s status", "응답 필드 {0} 추가됨 (선택, HTTP {1})"),
    "response-required-property-removed": ("removed the required property %s from the response with the %s status", "필수 응답 필드 {0} 삭제됨 (HTTP {1})"),
    "response-required-property-removed-with-deprecation": ("removed the deprecated required property %s from the response with the %s status", "deprecated 처리됐던 필수 응답 필드 {0} 삭제됨 (HTTP {1})"),
    "response-optional-property-removed": ("removed the optional property %s from the response with the %s status", "선택 응답 필드 {0} 삭제됨 (HTTP {1})"),
    "response-property-deprecated": ("response property %s deprecated", "응답 필드 {0} deprecated 처리됨"),
    "response-property-reactivated": ("response property %s reactivated", "응답 필드 {0} deprecated 해제됨"),
    "response-property-became-required": ("the response property %s became required for the status %s", "응답 필드 {0}: 항상 포함으로 변경 (HTTP {1})"),
    "response-property-became-optional": ("the response property %s became optional for the status %s", "응답 필드 {0}: 누락될 수 있음(optional)으로 변경 (HTTP {1})"),
    "response-property-became-nullable": ("the response property %s became nullable for the status %s", "응답 필드 {0}: null이 올 수 있음 (HTTP {1})"),
    "response-property-became-not-nullable": ("the response property %s became not nullable for the status %s", "응답 필드 {0}: null이 오지 않음 (HTTP {1})"),
    "response-property-became-enum": ("the %s response property for the response status %s was restricted to a list of enum values", "응답 필드 {0}: 정해진 enum 값만 반환 (HTTP {1})"),
    "response-property-became-not-enum": ("removed the enum constraint from the %s response property for the response status %s", "응답 필드 {0}: enum 제약 제거됨, 임의의 값이 올 수 있음 (HTTP {1})"),
    "response-property-enum-value-added": ("added the new %s enum value to the %s response property for the response status %s", "응답 필드 {1}: enum 값 {0} 추가됨 (HTTP {2}, 앱에서 모르는 값 처리 필요)"),
    "response-property-enum-value-removed": ("removed the %s enum value from the %s response property for the response status %s", "응답 필드 {1}: enum 값 {0} 삭제됨 (HTTP {2})"),
    "response-property-type-changed": ("the %s response's property %s changed from %s to %s for status %s", "응답 필드 {0}: {1} 변경 {2} → {3} (HTTP {4})"),
    "response-property-type-generalized": ("the %s response's property %s was widened from %s to %s for status %s", "응답 필드 {0}: {1} 확장 {2} → {3} (HTTP {4})"),
    "response-property-type-specialized": ("the %s response's property %s was narrowed from %s to %s for status %s", "응답 필드 {0}: {1} 축소 {2} → {3} (HTTP {4})"),
    "response-property-type-compatible": ("the %s response's property %s changed from %s to %s for status %s (backward compatible)", "응답 필드 {0}: {1} 변경 {2} → {3} (HTTP {4}, 하위 호환)"),
    "response-property-default-value-added": ("the %s response's property default value %s was added for the status %s", "응답 필드 {0}: 기본값 {1} 추가됨 (HTTP {2})"),
    "response-property-default-value-changed": ("the %s response's property default value changed from %s to %s for the status %s", "응답 필드 {0}: 기본값 변경 {1} → {2} (HTTP {3})"),
    "response-property-default-value-removed": ("the %s response's property default value %s was removed for the status %s", "응답 필드 {0}: 기본값 {1} 제거됨 (HTTP {2})"),
}

_PLACEHOLDER = re.compile(r"%[sdv]")
_compiled: dict[str, re.Pattern] = {}


def _pattern(en: str) -> re.Pattern:
    if en not in _compiled:
        parts = _PLACEHOLDER.split(en)
        _compiled[en] = re.compile("^" + "(.+?)".join(re.escape(p) for p in parts) + "$", re.S)
    return _compiled[en]


def translate(change_id: str, text: str) -> str:
    """번역할 수 있으면 한국어, 아니면 영어 원문을 반환합니다."""
    entry = KO.get(change_id)
    if not entry:
        return text
    en, ko = entry
    match = _pattern(en).match(text.strip())
    if not match:  # oasdiff 문구가 바뀐 경우
        return text
    return ko.format(*match.groups())
