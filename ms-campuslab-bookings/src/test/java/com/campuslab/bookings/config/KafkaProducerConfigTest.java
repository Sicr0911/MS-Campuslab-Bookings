package com.campuslab.bookings.config;

import com.campuslab.bookings.dto.event.KafkaEventDTO;
import com.campuslab.bookings.dto.event.ReservaEventPayloadDTO;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Levanta solo la configuracion de Kafka (sin BD ni broker) y verifica que el
 * cliente productor y el topico quedan definidos como dice application.yml.
 */
class KafkaProducerConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, KafkaAutoConfiguration.class))
            .withUserConfiguration(KafkaProducerConfig.class)
            .withPropertyValues(
                    "spring.kafka.bootstrap-servers=localhost:29092",
                    // sin broker en los tests: que KafkaAdmin no intente crear el topico
                    "spring.kafka.admin.auto-create=false",
                    "spring.kafka.producer.acks=all",
                    "spring.kafka.producer.properties.enable.idempotence=true",
                    "campuslab.kafka.topic.name=bookings.events",
                    "campuslab.kafka.topic.partitions=3",
                    "campuslab.kafka.topic.replicas=3",
                    "campuslab.kafka.topic.min-insync-replicas=2",
                    "campuslab.kafka.topic.retention-ms=604800000",
                    "campuslab.kafka.topic.cleanup-policy=delete");

    @Test
    void declaraElTopicoConSusParametrosDeAdministracion() {
        runner.run(ctx -> {
            NewTopic topico = ctx.getBean(NewTopic.class);
            assertThat(topico.name()).isEqualTo("bookings.events");
            assertThat(topico.numPartitions()).isEqualTo(3);
            assertThat(topico.replicationFactor()).isEqualTo((short) 3);
            assertThat(topico.configs())
                    .containsEntry("retention.ms", "604800000")
                    .containsEntry("cleanup.policy", "delete")
                    .containsEntry("min.insync.replicas", "2");
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void productorUsaPropiedadesDelYmlYSerializaFechasEnIso() {
        runner.run(ctx -> {
            assertThat(ctx).hasSingleBean(KafkaTemplate.class);
            DefaultKafkaProducerFactory<String, Object> factory = ctx.getBean(DefaultKafkaProducerFactory.class);
            assertThat(factory.getConfigurationProperties())
                    .containsEntry(ProducerConfig.ACKS_CONFIG, "all")
                    .containsEntry("enable.idempotence", "true");

            KafkaEventDTO<ReservaEventPayloadDTO> evento = KafkaEventDTO.of("RESERVA_CREADA", "reserva-1",
                    new ReservaEventPayloadDTO(1L, 2L, 3L, "SOLICITADA",
                            LocalDateTime.of(2026, 12, 1, 10, 0), LocalDateTime.of(2026, 12, 1, 12, 0),
                            null, null, null));

            byte[] json = factory.getValueSerializerSupplier().get().serialize("bookings.events", evento);
            String texto = new String(json, StandardCharsets.UTF_8);

            assertThat(texto)
                    .contains("\"type\":\"RESERVA_CREADA\"")
                    .contains("\"reservaId\":1")
                    .contains("\"fechaInicio\":\"2026-12-01T10:00:00\"")
                    .doesNotContain("@class");
        });
    }
}
