package com.eatall.backend.config.redis;


public enum RedisKeyPrefix {
    RSA_PRIVATE("RSA:PRIVATE:"),
    REFRESH_TOKEN("JWT:REFRESH:"),
    LOGOUT("JWT:LOGOUT:"),
    ;

    private final String prefix;

    RedisKeyPrefix(String prefix) {
        this.prefix = prefix;
    }

    public String getPrefix() {
        return prefix;
    }

    public String with(String key) {
        return prefix + key;
    }
}
