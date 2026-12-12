package com.pos.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "minio")
public record MinioProperties(
    boolean enabled,
    String endpoint,
    String accessKey,
    String secretKey,
    String bucket,
    String publicUrl
) {}
