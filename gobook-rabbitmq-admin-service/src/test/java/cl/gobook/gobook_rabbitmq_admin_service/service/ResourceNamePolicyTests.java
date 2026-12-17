package cl.gobook.gobook_rabbitmq_admin_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import cl.gobook.gobook_rabbitmq_admin_service.config.AdminProperties;

class ResourceNamePolicyTests {

    private final ResourceNamePolicy policy = new ResourceNamePolicy(new AdminProperties(
            "^gobook\\.[a-z0-9]+(\\.[a-z0-9-]+)*$", 120, List.of("gobook.reports", "gobook.notifications")));

    private void assertStatus(String name, HttpStatus status) {
        assertThatThrownBy(() -> policy.requireManageable(name)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.status()).isEqualTo(status));
    }

    @Test
    void acceptsDynamicGobookResources() {
        assertThatCode(() -> policy.requireManageable("gobook.demo.queue")).doesNotThrowAnyException();
        assertThatCode(() -> policy.requireManageable("gobook.reportsarchive")).doesNotThrowAnyException();
    }

    @Test
    void rejectsInvalidNames() {
        assertStatus("amq.direct", HttpStatus.BAD_REQUEST);
        assertStatus("", HttpStatus.BAD_REQUEST);
        assertStatus("gobook.", HttpStatus.BAD_REQUEST);
        assertStatus("gobook.Demo", HttpStatus.BAD_REQUEST);
        assertStatus("other.queue", HttpStatus.BAD_REQUEST);
        assertStatus("gobook." + "a".repeat(120), HttpStatus.BAD_REQUEST);
    }

    @Test
    void rejectsProtectedDomains() {
        assertStatus("gobook.reports", HttpStatus.FORBIDDEN);
        assertStatus("gobook.reports.generate.dlq", HttpStatus.FORBIDDEN);
        assertStatus("gobook.notifications.dispatch", HttpStatus.FORBIDDEN);
    }
}
