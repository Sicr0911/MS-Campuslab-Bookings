package com.campuslab.bookings.messaging;

import com.campuslab.bookings.config.KafkaTopicProperties;
import com.campuslab.bookings.dto.event.KafkaEventDTO;
import com.campuslab.bookings.dto.event.ReservaEventPayloadDTO;
import com.campuslab.bookings.model.EstadoReserva;
import com.campuslab.bookings.model.Reserva;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReservaKafkaEventPublisherTest {

    private KafkaTemplate<String, Object> kafkaTemplate;
    private ReservaKafkaEventPublisher publisher;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        kafkaTemplate = mock(KafkaTemplate.class);
        when(kafkaTemplate.send(anyString(), anyString(), any()))
                .thenReturn(new CompletableFuture<SendResult<String, Object>>());
        KafkaTopicProperties topic = new KafkaTopicProperties("bookings.events", 3, (short) 3, 2, 604800000L, "delete");
        publisher = new ReservaKafkaEventPublisher(kafkaTemplate, topic);
    }

    @AfterEach
    void limpiarSincronizacion() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void sinTransaccion_publicaDtoTipadoConIdDeReservaComoKey() {
        publisher.publicar("RESERVA_APROBADA", reserva());

        ArgumentCaptor<Object> valor = ArgumentCaptor.forClass(Object.class);
        verify(kafkaTemplate).send(eq("bookings.events"), eq("7"), valor.capture());

        KafkaEventDTO<ReservaEventPayloadDTO> evento = (KafkaEventDTO<ReservaEventPayloadDTO>) valor.getValue();
        assertThat(evento.type()).isEqualTo("RESERVA_APROBADA");
        assertThat(evento.eventId()).isNotBlank();
        assertThat(evento.correlationId()).isEqualTo("reserva-7");
        assertThat(evento.payload().reservaId()).isEqualTo(7L);
        assertThat(evento.payload().estado()).isEqualTo("APROBADA");
        assertThat(evento.payload().aprobadoPor()).isEqualTo(50L);
    }

    @Test
    void conTransaccion_soloPublicaDespuesDelCommit() {
        TransactionSynchronizationManager.initSynchronization();

        publisher.publicar("RESERVA_CREADA", reserva());
        verify(kafkaTemplate, never()).send(anyString(), anyString(), any());

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(kafkaTemplate).send(eq("bookings.events"), eq("7"), any());
    }

    @Test
    void transaccionRevertida_noPublica() {
        TransactionSynchronizationManager.initSynchronization();

        publisher.publicar("RESERVA_CREADA", reserva());
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(kafkaTemplate, never()).send(anyString(), anyString(), any());
    }

    private Reserva reserva() {
        Reserva reserva = new Reserva();
        reserva.setId(7L);
        reserva.setRecursoId(3L);
        reserva.setUsuarioSolicitanteId(20L);
        reserva.setEstado(EstadoReserva.APROBADA);
        reserva.setFechaInicio(LocalDateTime.of(2026, 12, 1, 10, 0));
        reserva.setFechaFin(LocalDateTime.of(2026, 12, 1, 12, 0));
        reserva.setAprobadoPor(50L);
        reserva.setFechaAprobacion(LocalDateTime.of(2026, 11, 28, 9, 0));
        return reserva;
    }
}
