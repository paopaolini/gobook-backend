package cl.gobook.gobook_reading_service.enums;

/**
 * Estados de un informe de lectura asíncrono (tabla reading_reports, V3).
 *
 * PENDING: solicitud confirmada por el broker, en cola.
 * PUBLISH_FAILED: la publicación posterior al commit falló o quedó incierta;
 * el usuario puede reintentarla (estado visible, nunca PENDING permanente).
 * COMPLETED / FAILED: estados terminales.
 */
public enum ReportStatus {
    PENDING,
    PUBLISH_FAILED,
    COMPLETED,
    FAILED;

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED;
    }
}
