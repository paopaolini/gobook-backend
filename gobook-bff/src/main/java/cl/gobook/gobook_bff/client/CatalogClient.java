package cl.gobook.gobook_bff.client;

import java.net.URI;

import org.springframework.web.client.RestClient;

/** Cliente interno BFF -> Catalog Service (gobook.services.catalog.base-url). */
public class CatalogClient extends ServiceClient {

    public CatalogClient(RestClient restClient, URI baseUri) {
        super(restClient, baseUri);
    }
}
