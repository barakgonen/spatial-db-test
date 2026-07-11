package com.aistracker.queryresultsmanager;

import com.aistracker.common.sector.RadarZoneResultMessage;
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

/** A third consumer/listener factory, for {@link RadarZoneResultMessage} - see {@link CameraFovKafkaConfig} for why each payload type needs its own. */
@Configuration
public class RadarZoneKafkaConfig {

    @Bean
    public ConsumerFactory<String, RadarZoneResultMessage> radarZoneConsumerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");

        JsonDeserializer<RadarZoneResultMessage> deserializer = new JsonDeserializer<>(RadarZoneResultMessage.class);
        deserializer.addTrustedPackages("com.aistracker.common.sector");
        deserializer.setUseTypeHeaders(false);
        return new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), deserializer);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, RadarZoneResultMessage> radarZoneKafkaListenerContainerFactory(
            ConsumerFactory<String, RadarZoneResultMessage> radarZoneConsumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, RadarZoneResultMessage> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(radarZoneConsumerFactory);
        return factory;
    }
}
