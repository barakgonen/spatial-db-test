package com.aistracker.websocketgateway.kafka;

import com.aistracker.common.sector.RadarZoneAnalysis;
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

/** A fourth consumer/listener factory, for {@link RadarZoneAnalysis} - see {@link SectorAnalysisKafkaConfig} for why each payload type needs its own. */
@Configuration
public class RadarZoneAnalysisKafkaConfig {

    @Bean
    public ConsumerFactory<String, RadarZoneAnalysis> radarZoneAnalysisConsumerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");

        JsonDeserializer<RadarZoneAnalysis> deserializer = new JsonDeserializer<>(RadarZoneAnalysis.class);
        deserializer.addTrustedPackages("com.aistracker.common.sector");
        deserializer.setUseTypeHeaders(false);
        return new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), deserializer);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, RadarZoneAnalysis> radarZoneAnalysisKafkaListenerContainerFactory(
            ConsumerFactory<String, RadarZoneAnalysis> radarZoneAnalysisConsumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, RadarZoneAnalysis> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(radarZoneAnalysisConsumerFactory);
        return factory;
    }
}
