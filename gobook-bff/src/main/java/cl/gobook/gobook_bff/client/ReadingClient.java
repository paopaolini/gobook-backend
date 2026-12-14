package cl.gobook.gobook_bff.client;

import java.net.URI;

import org.springframework.web.client.RestClient;

/** Cliente interno BFF -> Reading Service (gobook.services.reading.base-url). */
public class ReadingClient extends ServiceClient {

    public ReadingClient(RestClient restClient, URI baseUri) {
        super(restClient, baseUri);
    }
}
