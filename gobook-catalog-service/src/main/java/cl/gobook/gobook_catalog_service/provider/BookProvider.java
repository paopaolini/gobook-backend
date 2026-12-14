package cl.gobook.gobook_catalog_service.provider;

import java.time.Instant;
import java.util.List;

/**
 * Abstracción del proveedor bibliográfico externo (ARCHITECTURE §13.1).
 * Desacopla la lógica de negocio de las particularidades de Open Library.
 */
public interface BookProvider {

    /**
     * Busca obras por título y/o autor.
     *
     * @throws ExternalProviderUnavailableException si el proveedor no responde a tiempo o falla
     */
    ExternalSearchPage search(String title, String author, int page, int size);

    /**
     * Obtiene los datos de una obra para importarla. Debe terminar antes de {@code deadline}.
     *
     * @throws ExternalWorkNotFoundException        si la obra no existe
     * @throws ExternalProviderUnavailableException si el proveedor no responde a tiempo o falla
     */
    ExternalWork fetchWork(String workId, Instant deadline);

    /** Resultado de búsqueda externo. Los campos ausentes quedan en null (no se inventan). */
    record ExternalBook(
            String externalId,
            String title,
            List<String> authorNames,
            Integer firstPublishYear,
            String coverUrl) {
    }

    record ExternalSearchPage(List<ExternalBook> items, long totalElements) {
    }

    /** Obra externa lista para importar. */
    record ExternalWork(
            String externalId,
            String title,
            String synopsis,
            Integer firstPublishYear,
            List<String> authorNames) {
    }
}
