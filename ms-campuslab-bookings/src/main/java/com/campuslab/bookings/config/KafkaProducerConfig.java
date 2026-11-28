package com.campuslab.bookings.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;

/**
 * Cliente productor de Kafka de bookings.
 *
 * <ul>
 *   <li>Las propiedades del productor (bootstrap servers, acks=all,
 *       idempotencia, compresion, timeouts...) vienen de spring.kafka.* en
 *       application.yml.</li>
 *   <li>Key: StringSerializer (id de la reserva, garantiza orden por reserva).
 *       Value: JsonSerializer con el ObjectMapper de Spring, asi las fechas
 *       salen en ISO-8601 y no como arreglos/numeros; sin headers de tipo
 *       porque los consumidores son otros servicios con sus propios DTO.</li>
 *   <li>Declara el topico bookings.events con sus particiones, replicas,
 *       retencion y cleanup policy: KafkaAdmin lo crea al arrancar si no
 *       existe (y si existe con menos particiones, las aumenta).</li>
 * </ul>
 */
@Configuration
@EnableConfigurationProperties(KafkaTopicProperties.class)
public class KafkaProducerConfig {

    @Bean
    public ProducerFactory<String, Object> kafkaProducerFactory(KafkaProperties kafkaProperties,
                                                                ObjectMapper objectMapper) {
        JsonSerializer<Object> valueSerializer = new JsonSerializer<>(objectMapper);
        valueSerializer.setAddTypeInfo(false);
        return new DefaultKafkaProducerFactory<>(
                kafkaProperties.buildProducerProperties(null),
                new StringSerializer(),
                valueSerializer);
    }

    @Bean
    public KafkaTemplate<String, Object> kafkaTemplate(ProducerFactory<String, Object> kafkaProducerFactory) {
        return new KafkaTemplate<>(kafkaProducerFactory);
    }

    @Bean
    public NewTopic bookingsEventsTopic(KafkaTopicProperties topic) {
        return TopicBuilder.name(topic.name())
                .partitions(topic.partitions())
                .replicas(topic.replicas())
                .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(topic.retentionMs()))
                .config(TopicConfig.CLEANUP_POLICY_CONFIG, topic.cleanupPolicy())
                .config(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(topic.minInsyncReplicas()))
                .build();
    }
}
