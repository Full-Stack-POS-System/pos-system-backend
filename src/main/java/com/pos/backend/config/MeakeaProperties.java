package com.pos.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "meakea")
public record MeakeaProperties(
    String gatewayUrl,
    String appId,
    String tenantAppKey,
    String jwksUrl,
    boolean enforceAuth
) {}
