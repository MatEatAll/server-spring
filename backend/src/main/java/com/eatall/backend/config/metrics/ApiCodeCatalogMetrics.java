package com.eatall.backend.config.metrics;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.code.status.SuccessStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * SuccessStatus·ErrorStatus Enum 전체를 api_code_info 메트릭(값은 항상 1)으로 내보낸다.
 *
 * <p>Grafana에서 "응답 코드 사전" 표를 만들고, http_server_requests의 api_code와 이어 붙여
 * 코드별 정의(HTTP 상태·메시지)와 실제 발생 횟수를 한 화면에서 보기 위한 용도.
 * Prometheus 쿼리 예: {@code api_code_info{job="backend"}}
 */
@Component
public class ApiCodeCatalogMetrics implements MeterBinder {

    static final String METRIC_NAME = "api.code.info";

    @Override
    public void bindTo(MeterRegistry registry) {
        for (SuccessStatus status : SuccessStatus.values()) {
            register(registry, "success", status.name(), status.getCode(), status.getHttpStatus(), status.getMessage());
        }
        for (ErrorStatus status : ErrorStatus.values()) {
            register(registry, "error", status.name(), status.getCode(), status.getHttpStatus(), status.getMessage());
        }
    }

    private static void register(MeterRegistry registry, String type, String name, String code,
                                 HttpStatus httpStatus, String message) {
        Gauge.builder(METRIC_NAME, () -> 1)
                .description("API 응답 코드 정의 (SuccessStatus, ErrorStatus)")
                .tag("type", type)
                .tag("name", name)
                .tag("api_code", ApiResultAttributes.normalizeCode(code))
                .tag("http_status", String.valueOf(httpStatus.value()))
                .tag("http_reason", httpStatus.getReasonPhrase())
                .tag("message", message)
                .strongReference(true)
                .register(registry);
    }
}
