package com.campuslab.bookings.messaging;

import com.campuslab.bookings.config.KafkaTopicProperties;
import com.campuslab.bookings.dto.event.KafkaEventDTO;
import com.campuslab.bookings.dto.event.ReservaEventPayloadDTO;
import com.campuslab.bookings.model.Reserva;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publica a Kafka (topico bookings.events) el historial completo del ciclo
 * de vida de una reserva: es la fuente de verdad que consumen
 * ms-campuslab-audit (timeline quien/que/cuando) y ms-campuslab-report
 * (KPIs). A diferencia de ReservaEventPublisher (RabbitMQ, que solo publica
 * las transiciones que disparan una notificacion), este metodo se llama en
 * CADA cambio de estado, incluida la creacion.
 *
 * <ul>
 *   <li>Key = id de la reserva: todos los eventos de una misma reserva van a
 *       la misma particion, asi Kafka garantiza su orden.</li>
 *   <li>Value = {@link KafkaEventDTO}&lt;{@link ReservaEventPayloadDTO}&gt;,
 *       serializado a JSON por el JsonSerializer de KafkaProducerConfig.</li>
 *   <li>Si hay una transaccion activa, el envio se difiere a despues del
 *       commit: si la transaccion se revierte, no se publica un evento de un
 *       cambio que nunca ocurrio.</li>
 *   <li>El envio es asincrono: un fallo del broker no bloquea ni revierte la
 *       operacion de negocio; se registra en el log al completarse el future
 *       (el productor ya reintenta internamente hasta delivery.timeout.ms).</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ReservaKafkaEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final KafkaTopicProperties topic;

    public void publicar(String type, Reserva reserva) {
        // La foto se toma ahora (no al commit) para publicar exactamente el estado de esta transicion.
        KafkaEventDTO<ReservaEventPayloadDTO> evento = KafkaEventDTO.of(
                type, "reserva-" + reserva.getId(), ReservaEventPayloadDTO.from(reserva));
        String key = String.valueOf(reserva.getId());

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    enviar(key, evento);
                }
            });
        } else {
            enviar(key, evento);
        }
    }

    private void enviar(String key, KafkaEventDTO<ReservaEventPayloadDTO> evento) {
        try {
            kafkaTemplate.send(topic.name(), key, evento).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("No fue posible publicar el evento {} de la reserva {} en {} (eventId={})",
                            evento.type(), key, topic.name(), evento.eventId(), ex);
                } else {
                    log.info("Evento {} publicado en {}-{}@{} (reservaId={}, eventId={})",
                            evento.type(), topic.name(), result.getRecordMetadata().partition(),
                            result.getRecordMetadata().offset(), key, evento.eventId());
                }
            });
        } catch (RuntimeException ex) {
            // Ej. serializacion fallida o metadata del broker no disponible antes de max.block.ms
            log.error("No fue posible enviar el evento {} de la reserva {} a {} (eventId={})",
                    evento.type(), key, topic.name(), evento.eventId(), ex);
        }
    }
}
