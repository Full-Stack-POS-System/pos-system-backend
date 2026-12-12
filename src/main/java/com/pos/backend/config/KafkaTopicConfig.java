package com.pos.backend.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    public static final String PRODUCT_STOCK_TOPIC = "product-stock";

    @Bean
    public NewTopic productStockTopic() {
        return TopicBuilder.name(PRODUCT_STOCK_TOPIC)
            .partitions(1)
            .replicas(1)
            .build();
    }
}
