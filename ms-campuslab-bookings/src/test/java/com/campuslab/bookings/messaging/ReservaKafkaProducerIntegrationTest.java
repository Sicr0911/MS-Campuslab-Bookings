package com.campuslab.bookings.messaging;

import com.campuslab.bookings.config.KafkaProducerConfig;
import com.campuslab.bookings.model.EstadoReserva;
import com.campuslab.bookings.model.Reserva;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.test.condition.EmbeddedKafkaCondition;
import org.springframework.kafka.test.context.EmbeddedKafka;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Prueba de integracion REAL del productor de bookings contra un cluster
 * Kafka embebido de 3 brokers, con la misma configuracion que application.yml.
 */
@EmbeddedKafka(count = 3)
class ReservaKafkaProducerIntegrationTest {

    @Test
    void creaElTopicoConSusParametrosYPublicaElEvento() {
        String brokers = EmbeddedKafkaCondition.getBroker().getBrokersAsString();

        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, KafkaAutoConfiguration.class))
                .withUserConfiguration(KafkaProducerConfig.class)
                .withBean(ReservaKafkaEventPublisher.class)
                .withPropertyValues(
                        "spring.kafka.bootstrap-servers=" + brokers,
                        "spring.kafka.producer.acks=all",
                        "spring.kafka.producer.compression-type=lz4",
                        "spring.kafka.producer.properties.enable.idempotence=true",
                        "campuslab.kafka.topic.name=bookings.events",
                        "campuslab.kafka.topic.partitions=3",
                        "campuslab.kafka.topic.replicas=3",
                        "campuslab.kafka.topic.min-insync-replicas=2",
                        "campuslab.kafka.topic.retention-ms=604800000",
                        "campuslab.kafka.topic.cleanup-policy=delete")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();

                    // 1) KafkaAdmin creo el topico al arrancar, con los parametros declarados
                    try (AdminClient admin = AdminClient.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, brokers))) {
                        TopicDescription desc = admin.describeTopics(List.of("bookings.events"))
                                .allTopicNames().get().get("bookings.events");
                        ConfigResource recurso = new ConfigResource(ConfigResource.Type.TOPIC, "bookings.events");
                        Config config = admin.describeConfigs(List.of(recurso)).all().get().get(recurso);

                        System.out.println("[EVIDENCIA] bookings.events: particiones=" + desc.partitions().size()
                                + " replicas=" + desc.partitions().get(0).replicas().size()
                                + " retention.ms=" + config.get("retention.ms").value()
                                + " cleanup.policy=" + config.get("cleanup.policy").value()
                                + " min.insync.replicas=" + config.get("min.insync.replicas").value());

                        assertThat(desc.partitions()).hasSize(3);
                        assertThat(desc.partitions().get(0).replicas()).hasSize(3);
                        assertThat(config.get("retention.ms").value()).isEqualTo("604800000");
                        assertThat(config.get("cleanup.policy").value()).isEqualTo("delete");
                        assertThat(config.get("min.insync.replicas").value()).isEqualTo("2");
                    }

                    // 2) Publicar dos transiciones de la misma reserva
                    ReservaKafkaEventPublisher publisher = ctx.getBean(ReservaKafkaEventPublisher.class);
                    Reserva reserva = reserva(EstadoReserva.SOLICITADA);
                    publisher.publicar("RESERVA_CREADA", reserva);
                    reserva.setEstado(EstadoReserva.APROBADA);
                    reserva.setAprobadoPor(50L);
                    publisher.publicar("RESERVA_APROBADA", reserva);

                    // 3) Leerlas como lo haria audit/report
                    List<ConsumerRecord<String, String>> recibidos = leer(brokers, 2);
                    for (ConsumerRecord<String, String> r : recibidos) {
                        System.out.println("[EVIDENCIA] recibido " + r.topic() + "-" + r.partition() + "@" + r.offset()
                                + " key=" + r.key() + " headers=" + r.headers().toArray().length + " value=" + r.value());
                    }

                    assertThat(recibidos).allSatisfy(r -> {
                        assertThat(r.key()).isEqualTo("7");
                        assertThat(r.headers().lastHeader("__TypeId__")).isNull();
                        assertThat(r.value()).contains("\"fechaInicio\":\"2026-12-01T10:00:00\"");
                    });
                    // misma key -> misma particion -> orden garantizado
                    assertThat(recibidos).extracting(ConsumerRecord::partition).containsOnly(recibidos.get(0).partition());
                    assertThat(recibidos.get(0).value()).contains("\"type\":\"RESERVA_CREADA\"", "\"estado\":\"SOLICITADA\"");
                    assertThat(recibidos.get(1).value()).contains("\"type\":\"RESERVA_APROBADA\"", "\"aprobadoPor\":50");
                });
    }

    private static List<ConsumerRecord<String, String>> leer(String brokers, int esperados) {
        List<ConsumerRecord<String, String>> leidos = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, brokers,
                ConsumerConfig.GROUP_ID_CONFIG, "it-lector",
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of("bookings.events"));
            await().atMost(Duration.ofSeconds(30)).until(() -> {
                consumer.poll(Duration.ofMillis(500)).forEach(leidos::add);
                return leidos.size() >= esperados;
            });
        }
        return leidos;
    }

    private static Reserva reserva(EstadoReserva estado) {
        Reserva r = new Reserva();
        r.setId(7L);
        r.setRecursoId(3L);
        r.setUsuarioSolicitanteId(20L);
        r.setEstado(estado);
        r.setFechaInicio(LocalDateTime.of(2026, 12, 1, 10, 0));
        r.setFechaFin(LocalDateTime.of(2026, 12, 1, 12, 0));
        return r;
    }
}
