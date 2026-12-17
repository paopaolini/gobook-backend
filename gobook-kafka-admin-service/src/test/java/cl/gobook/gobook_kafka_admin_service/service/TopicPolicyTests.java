package cl.gobook.gobook_kafka_admin_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import cl.gobook.gobook_kafka_admin_service.config.KafkaAdminProperties;

/** Reglas de nombres, protección y coherencia con el tamaño del clúster (sin Kafka). */
class TopicPolicyTests {

    static final KafkaAdminProperties PROPERTIES = new KafkaAdminProperties(
            "^gobook\\.[a-z0-9]+(\\.[a-z0-9-]+)*$", 120, 12, (short) 3, 2, 2592000000L, 5000,
            List.of("gobook.reading.events", "gobook.review.events"), List.of(".dlt"));

    private final TopicPolicy policy = new TopicPolicy(PROPERTIES);

    private static String code(Runnable action) {
        try {
            action.run();
            return "OK";
        } catch (ApiException e) {
            return e.status().value() + " " + e.code();
        }
    }

    @Test
    void businessInternalAndDeadLetterTopicsAreProtected() {
        assertThat(code(() -> policy.requireManageable("gobook.reading.events"))).isEqualTo("403 PROTECTED_TOPIC");
        assertThat(code(() -> policy.requireManageable("gobook.review.events.dlt"))).isEqualTo("403 PROTECTED_TOPIC");
        assertThat(code(() -> policy.requireManageable("__consumer_offsets"))).isEqualTo("403 PROTECTED_TOPIC");
        assertThat(code(() -> policy.requireManageable("gobook.demo.topic"))).isEqualTo("OK");
    }

    @Test
    void namesOutsideTheAllowedPatternAreRejected() {
        assertThat(code(() -> policy.requireManageable("orders"))).isEqualTo("400 INVALID_NAME");
        assertThat(code(() -> policy.requireManageable("gobook.Demo"))).isEqualTo("400 INVALID_NAME");
        assertThat(code(() -> policy.requireReadableName("../etc"))).isEqualTo("400 INVALID_NAME");
        assertThat(code(() -> policy.requireReadableName("__consumer_offsets"))).isEqualTo("OK");
    }

    @Test
    void parametersMustFitTheClusterSize() {
        assertThat(code(() -> policy.requireConsistent(3, (short) 3, 2, null, 3))).isEqualTo("OK");
        assertThat(code(() -> policy.requireConsistent(3, (short) 3, 2, null, 1)))
                .isEqualTo("400 REPLICATION_EXCEEDS_BROKERS");
        assertThat(code(() -> policy.requireConsistent(3, (short) 2, 3, null, 3))).isEqualTo("400 INVALID_MIN_ISR");
        assertThat(code(() -> policy.requireConsistent(13, (short) 3, 2, null, 3)))
                .isEqualTo("400 INVALID_PARTITIONS");
        assertThatThrownBy(() -> policy.requireConsistent(3, (short) 3, 2, 9_999_999_999L, 3))
                .isInstanceOf(ApiException.class).hasMessageContaining("Retention");
    }
}
