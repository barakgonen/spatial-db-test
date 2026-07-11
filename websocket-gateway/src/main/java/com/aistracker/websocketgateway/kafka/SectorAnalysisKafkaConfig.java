package com.aistracker.websocketgateway.kafka;

import com.aistracker.common.sector.SectorQueryAnalysis;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.support.serializer.JsonDeserializer;

import java.util.HashMap;
import java.util.Map;

/**
 * A second consumer/listener factory, since {@code sector-query-analysis} carries a different
 * payload type ({@link SectorQueryAnalysis}) than the default factory's {@code Track} messages -
 * Spring Kafka's default-type JsonDeserializer is per-factory, not per-listener. Uses a clean
 * properties map (not {@code kafkaProperties.buildConsumerProperties}) because that would carry
 * over the default factory's {@code spring.json.*} properties, and Spring Kafka's JsonDeserializer
 * refuses to be configured via both property keys and setters at once.
 */
@Configuration
public class SectorAnalysisKafkaConfig {

    @Bean
    public ConsumerFactory<String, SectorQueryAnalysis> sectorAnalysisConsumerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");

        JsonDeserializer<SectorQueryAnalysis> deserializer = new JsonDeserializer<>(SectorQueryAnalysis.class);
        deserializer.addTrustedPackages("com.aistracker.common.sector");
        deserializer.setUseTypeHeaders(false);
        return new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), deserializer);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, SectorQueryAnalysis> sectorAnalysisKafkaListenerContainerFactory(
            ConsumerFactory<String, SectorQueryAnalysis> sectorAnalysisConsumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, SectorQueryAnalysis> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(sectorAnalysisConsumerFactory);
        return factory;
    }
}
