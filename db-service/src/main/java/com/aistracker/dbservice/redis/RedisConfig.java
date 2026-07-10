package com.aistracker.dbservice.redis;

import com.aistracker.common.model.Track;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, Track> trackRedisTemplate(RedisConnectionFactory connectionFactory) {
        ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        // Target type is known statically (this template only ever stores Track), so no
        // polymorphic @class type hint is needed - avoids GenericJackson2JsonRedisSerializer
        // deserializing back to a raw LinkedHashMap when default typing isn't explicitly activated.
        Jackson2JsonRedisSerializer<Track> serializer = new Jackson2JsonRedisSerializer<>(objectMapper, Track.class);

        RedisTemplate<String, Track> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(serializer);
        template.afterPropertiesSet();
        return template;
    }
}
