package com.campuslab.bookings.dto.event;

import com.campuslab.bookings.model.Reserva;

import java.time.LocalDateTime;

/**
 * Payload tipado de los eventos que bookings publica en el topico
 * bookings.events: una foto del estado de la reserva en el momento de la
 * transicion. Lo consumen ms-campuslab-audit (timeline) y
 * ms-campuslab-report (KPIs), que declaran un DTO equivalente.
 */
public record ReservaEventPayloadDTO(
        Long reservaId,
        Long recursoId,
        Long usuarioSolicitanteId,
        String estado,
        LocalDateTime fechaInicio,
        LocalDateTime fechaFin,
        Long aprobadoPor,
        LocalDateTime fechaAprobacion,
        String motivoCancelacion
) {

    public static ReservaEventPayloadDTO from(Reserva reserva) {
        return new ReservaEventPayloadDTO(
                reserva.getId(),
                reserva.getRecursoId(),
                reserva.getUsuarioSolicitanteId(),
                reserva.getEstado() != null ? reserva.getEstado().name() : null,
                reserva.getFechaInicio(),
                reserva.getFechaFin(),
                reserva.getAprobadoPor(),
                reserva.getFechaAprobacion(),
                reserva.getMotivoCancelacion());
    }
}
