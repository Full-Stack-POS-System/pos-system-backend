package com.pos.backend;

import com.pos.backend.config.BakongProperties;
import com.pos.backend.config.MeakeaProperties;
import com.pos.backend.config.MinioProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties({BakongProperties.class, MeakeaProperties.class, MinioProperties.class})
public class PosBackendApplication {
    public static void main(String[] args) {
        SpringApplication.run(PosBackendApplication.class, args);
    }
}
