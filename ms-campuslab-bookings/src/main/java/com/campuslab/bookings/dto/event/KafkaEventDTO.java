package com.campuslab.bookings.dto.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Sobre comun de los eventos publicados en Kafka, con payload tipado. Mantiene
 * el mismo formato JSON que ya consumian audit y report
 * (type, eventId, timestamp, traceId, correlationId, payload), por lo que el
 * cambio a DTO tipado no rompe a los consumidores.
 *
 * @param <T> tipo del payload (ej. {@link ReservaEventPayloadDTO})
 */
public record KafkaEventDTO<T>(
        String type,
        String eventId,
        Instant timestamp,
        String traceId,
        String correlationId,
        T payload
) {

    public static <T> KafkaEventDTO<T> of(String type, String correlationId, T payload) {
        return new KafkaEventDTO<>(
                type,
                UUID.randomUUID().toString(),
                Instant.now(),
                UUID.randomUUID().toString(),
                correlationId,
                payload);
    }
}
