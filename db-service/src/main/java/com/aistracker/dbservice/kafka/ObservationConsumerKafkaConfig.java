package com.aistracker.dbservice.kafka;

import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;

import java.util.Map;

/**
 * A dedicated container factory for {@link ObservationConsumer}, built from the same
 * {@code spring.kafka.consumer.*} properties (group-id, JSON deserializer default type, etc via
 * {@code KafkaProperties.buildConsumerProperties()}) Spring Boot's own auto-configured factory
 * would use, but with manual offset acknowledgment instead of the default post-poll auto-commit -
 * with db-write-batch on, an observation can sit buffered in memory for a while before it's
 * actually written, so its offset must only be committed once that write lands.
 *
 * <p>This can't just override the auto-configured {@code kafkaListenerContainerFactory} bean by
 * requesting Spring Boot's default {@code ConsumerFactory<Object, Object>}: that bean is created
 * with {@code @ConditionalOnMissingBean(ConsumerFactory.class)}, a type-erasure-based check, and
 * {@code CameraQueryEventKafkaConfig} already registers its own differently-typed
 * {@code ConsumerFactory<String, CameraQueryEvent>} bean elsewhere in this service - so Spring
 * Boot silently skips creating the default one at all. Building our own factory from scratch
 * sidesteps that entirely.
 */
@Configuration
public class ObservationConsumerKafkaConfig {

    @Bean
    public ConsumerFactory<Object, Object> observationConsumerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> props = kafkaProperties.buildConsumerProperties();
        return new DefaultKafkaConsumerFactory<>(props);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<Object, Object> observationConsumerContainerFactory(
            ConsumerFactory<Object, Object> observationConsumerFactory) {
        ConcurrentKafkaListenerContainerFactory<Object, Object> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(observationConsumerFactory);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL);
        return factory;
    }
}
