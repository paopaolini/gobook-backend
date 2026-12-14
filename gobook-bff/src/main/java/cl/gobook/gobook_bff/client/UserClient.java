package cl.gobook.gobook_bff.client;

import java.net.URI;

import org.springframework.web.client.RestClient;

/** Cliente interno BFF -> User Service (gobook.services.user.base-url). */
public class UserClient extends ServiceClient {

    public UserClient(RestClient restClient, URI baseUri) {
        super(restClient, baseUri);
    }
}
