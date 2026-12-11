package com.campuslab.bookings.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Parametros de administracion del topico bookings.events
 * (campuslab.kafka.topic.* en application.yml). Se usan para declararlo con
 * un NewTopic (ver KafkaProducerConfig) y coinciden con los que crea
 * infra/kafka/docker-compose.yml.
 *
 * @param name              nombre del topico
 * @param partitions        particiones: paralelismo maximo de cada consumer group
 * @param replicas          factor de replicacion (no puede superar la cantidad de brokers)
 * @param minInsyncReplicas replicas que deben confirmar una escritura con acks=all
 * @param retentionMs       cuanto tiempo se conservan los eventos
 * @param cleanupPolicy     delete (historial por tiempo) o compact (ultimo valor por key)
 */
@ConfigurationProperties(prefix = "campuslab.kafka.topic")
public record KafkaTopicProperties(
        String name,
        int partitions,
        short replicas,
        int minInsyncReplicas,
        long retentionMs,
        String cleanupPolicy
) {
}
