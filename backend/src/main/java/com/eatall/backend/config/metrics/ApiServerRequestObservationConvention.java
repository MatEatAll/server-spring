package com.eatall.backend.config.metrics;

import io.micrometer.common.KeyValue;
import io.micrometer.common.KeyValues;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.stereotype.Component;

/**
 * http.server.requests 메트릭에 기본 태그(method, uri, status, outcome 등)에 더해
 * api_code, api_success, platform, app_version 태그를 붙인다.
 *
 * <p>값은 ApiResultAttributes에서 종류를 제한하므로 시계열 수가 무한히 늘지 않는다.
 */
@Component
public class ApiServerRequestObservationConvention extends DefaultServerRequestObservationConvention {

    @Override
    public KeyValues getLowCardinalityKeyValues(ServerRequestObservationContext context) {
        HttpServletRequest request = context.getCarrier();
        return super.getLowCardinalityKeyValues(context).and(
                KeyValue.of("api_code", ApiResultAttributes.code(request)),
                KeyValue.of("api_success", ApiResultAttributes.success(request)),
                KeyValue.of("platform", ApiResultAttributes.platform(request)),
                KeyValue.of("app_version", ApiResultAttributes.appVersion(request)));
    }
}
