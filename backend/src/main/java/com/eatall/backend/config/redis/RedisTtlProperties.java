package com.eatall.backend.config.redis;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "redis.ttl")
@Getter
@Setter
public class RedisTtlProperties {
    private long refreshTokenDays;
    private long publicKeyMins;
}