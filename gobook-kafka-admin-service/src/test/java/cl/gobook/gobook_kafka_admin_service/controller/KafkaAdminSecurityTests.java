package cl.gobook.gobook_kafka_admin_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.ConsumerGroupDetails;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.PartitionOffset;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.TopicDetails;
import cl.gobook.gobook_kafka_admin_service.security.SecurityConfig;
import cl.gobook.gobook_kafka_admin_service.security.TestJwtDecoderConfig;
import cl.gobook.gobook_kafka_admin_service.security.TestJwtFactory;
import cl.gobook.gobook_kafka_admin_service.service.ApiException;
import cl.gobook.gobook_kafka_admin_service.service.KafkaAdminService;

/** JWT, scope, rol ADMIN y validación de DTO de la API de administración Kafka (sin broker). */
@WebMvcTest(
        controllers = KafkaAdminController.class,
        properties = {
                "gobook.security.cognito.issuer-uri=" + TestJwtFactory.ISSUER,
                "gobook.security.cognito.client-id=" + TestJwtFactory.CLIENT_ID,
                "gobook.security.cognito.required-scope=" + TestJwtFactory.API_SCOPE
        })
@Import({SecurityConfig.class, TestJwtDecoderConfig.class})
class KafkaAdminSecurityTests {

    private static final String BASE = "/api/v1/admin/kafka";
    private static final String TOPIC_JSON = "{\"name\":\"gobook.demo.topic\",\"partitions\":3}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KafkaAdminService service;

    private static MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder builder, String token) {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(BASE + "/topics")).andExpect(status().isUnauthorized());
        verify(service, never()).listTopics();
    }

    @Test
    void readerIsForbidden() throws Exception {
        mockMvc.perform(withToken(post(BASE + "/topics"), TestJwtFactory.validReaderToken()).content(TOPIC_JSON))
                .andExpect(status().isForbidden());
        verify(service, never()).createTopic(any(), any());
    }

    @Test
    void adminWithoutApiScopeIsForbidden() throws Exception {
        String token = TestJwtFactory.accessToken(c -> c
                .claim("cognito:groups", List.of("ADMIN")).claim("scope", "openid email"));
        mockMvc.perform(withToken(get(BASE + "/consumer-groups"), token)).andExpect(status().isForbidden());
    }

    @Test
    void idTokenAndUntrustedSignatureAreRejected() throws Exception {
        String idToken = TestJwtFactory.accessToken(c -> c
                .claim("cognito:groups", List.of("ADMIN")).claim("token_use", "id"));
        mockMvc.perform(withToken(get(BASE + "/topics"), idToken)).andExpect(status().isUnauthorized());
        mockMvc.perform(withToken(get(BASE + "/topics"), TestJwtFactory.tokenSignedByUntrustedKey()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminCreatesTopicAndActorIsTakenFromToken() throws Exception {
        when(service.createTopic(eq(TestJwtFactory.SUBJECT), any())).thenReturn(new TopicDetails(
                "gobook.demo.topic", false, false, 3, 3, List.of(), Map.of("min.insync.replicas", "2")));
        mockMvc.perform(withToken(post(BASE + "/topics"), TestJwtFactory.validAdminToken()).content(TOPIC_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("gobook.demo.topic"))
                .andExpect(jsonPath("$.replicationFactor").value(3));
    }

    @Test
    void invalidDtoIsRejectedBeforeReachingTheService() throws Exception {
        String admin = TestJwtFactory.validAdminToken();
        mockMvc.perform(withToken(post(BASE + "/topics"), admin).content("{\"name\":\"__evil\",\"partitions\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mockMvc.perform(withToken(post(BASE + "/topics"), admin)
                .content("{\"name\":\"gobook.demo\",\"partitions\":0}")).andExpect(status().isBadRequest());
        mockMvc.perform(withToken(post(BASE + "/topics"), admin)
                .content("{\"name\":\"gobook.demo\",\"partitions\":3,\"replicationFactor\":5}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withToken(post(BASE + "/topics"), admin)
                .content("{\"name\":\"gobook.demo\",\"partitions\":3,\"cleanupPolicy\":\"forever\"}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).createTopic(any(), any());
    }

    @Test
    void protectedTopicDeletionIsForbidden() throws Exception {
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "PROTECTED_TOPIC", "protected"))
                .when(service).deleteTopic(any(), eq("gobook.reading.events"));
        mockMvc.perform(withToken(delete(BASE + "/topics/gobook.reading.events"), TestJwtFactory.validAdminToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROTECTED_TOPIC"));
    }

    @Test
    void adminDeletesDemoTopicAndReadsGroupOffsets() throws Exception {
        String admin = TestJwtFactory.validAdminToken();
        mockMvc.perform(withToken(delete(BASE + "/topics/gobook.demo.topic"), admin))
                .andExpect(status().isNoContent());
        verify(service).deleteTopic(TestJwtFactory.SUBJECT, "gobook.demo.topic");

        when(service.describeConsumerGroup("gobook-analytics-reading")).thenReturn(new ConsumerGroupDetails(
                "gobook-analytics-reading", "STABLE", 3, 2,
                List.of(new PartitionOffset("gobook.reading.events", 0, 5, 7, 2))));
        mockMvc.perform(withToken(get(BASE + "/consumer-groups/gobook-analytics-reading"), admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalLag").value(2))
                .andExpect(jsonPath("$.offsets[0].committedOffset").value(5));
    }

    @Test
    void unknownRoutesAreDenied() throws Exception {
        mockMvc.perform(withToken(get("/api/v1/other"), TestJwtFactory.validAdminToken()))
                .andExpect(status().isForbidden());
    }
}
