package com.aistracker.memoryservice.sector;

import com.aistracker.common.sector.CameraQueryEvent;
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
 * A second consumer/listener factory for {@link CameraQueryEvent}, since the default factory's
 * default type is {@code TrackObservation}. Uses a clean properties map, not
 * {@code kafkaProperties.buildConsumerProperties}, because that would carry over the default
 * factory's {@code spring.json.*} properties and Spring Kafka's JsonDeserializer refuses to be
 * configured via both properties and setters at once. {@code auto-offset-reset=latest}: on
 * restart there's no reason to replay stale query events, only react to fresh ones.
 */
@Configuration
public class CameraQueryEventKafkaConfig {

    @Bean
    public ConsumerFactory<String, CameraQueryEvent> cameraQueryEventConsumerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "memory-service-camera-query");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");

        JsonDeserializer<CameraQueryEvent> deserializer = new JsonDeserializer<>(CameraQueryEvent.class);
        deserializer.addTrustedPackages("com.aistracker.common.sector");
        deserializer.setUseTypeHeaders(false);
        return new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), deserializer);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, CameraQueryEvent> cameraQueryEventKafkaListenerContainerFactory(
            ConsumerFactory<String, CameraQueryEvent> cameraQueryEventConsumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, CameraQueryEvent> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(cameraQueryEventConsumerFactory);
        return factory;
    }
}
