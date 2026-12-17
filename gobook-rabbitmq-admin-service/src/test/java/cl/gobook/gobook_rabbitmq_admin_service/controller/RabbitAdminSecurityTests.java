package cl.gobook.gobook_rabbitmq_admin_service.controller;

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

import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.QueueInfoResponse;
import cl.gobook.gobook_rabbitmq_admin_service.security.SecurityConfig;
import cl.gobook.gobook_rabbitmq_admin_service.security.TestJwtDecoderConfig;
import cl.gobook.gobook_rabbitmq_admin_service.security.TestJwtFactory;
import cl.gobook.gobook_rabbitmq_admin_service.service.ApiException;
import cl.gobook.gobook_rabbitmq_admin_service.service.RabbitAdminService;
import cl.gobook.gobook_rabbitmq_admin_service.service.RabbitManagementQueryService;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.BindingSummary;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.ExchangeSummary;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.QueueSummary;

/** JWT, scope, rol ADMIN y validación de DTO de la API de administración (sin broker). */
@WebMvcTest(
        controllers = RabbitAdminController.class,
        properties = {
                "gobook.security.cognito.issuer-uri=" + TestJwtFactory.ISSUER,
                "gobook.security.cognito.client-id=" + TestJwtFactory.CLIENT_ID,
                "gobook.security.cognito.required-scope=" + TestJwtFactory.API_SCOPE
        })
@Import({SecurityConfig.class, TestJwtDecoderConfig.class})
class RabbitAdminSecurityTests {

    private static final String BASE = "/api/v1/admin/rabbitmq";
    private static final String QUEUE_JSON = "{\"name\":\"gobook.demo.queue\",\"type\":\"quorum\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RabbitAdminService service;

    @MockitoBean
    private RabbitManagementQueryService queries;

    private static MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder builder, String token) {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(post(BASE + "/queues").contentType(MediaType.APPLICATION_JSON).content(QUEUE_JSON))
                .andExpect(status().isUnauthorized());
        verify(service, never()).createQueue(any(), any());
    }

    @Test
    void readerIsForbidden() throws Exception {
        mockMvc.perform(withToken(post(BASE + "/queues"), TestJwtFactory.validReaderToken()).content(QUEUE_JSON))
                .andExpect(status().isForbidden());
        verify(service, never()).createQueue(any(), any());
    }

    @Test
    void adminWithoutApiScopeIsForbidden() throws Exception {
        String token = TestJwtFactory.accessToken(c -> c
                .claim("cognito:groups", List.of("ADMIN")).claim("scope", "openid email"));
        mockMvc.perform(withToken(post(BASE + "/queues"), token).content(QUEUE_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    void idTokenIsRejected() throws Exception {
        String token = TestJwtFactory.accessToken(c -> c
                .claim("cognito:groups", List.of("ADMIN")).claim("token_use", "id"));
        mockMvc.perform(withToken(post(BASE + "/queues"), token).content(QUEUE_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminCreatesQueueAndActorIsTakenFromToken() throws Exception {
        when(service.createQueue(eq(TestJwtFactory.SUBJECT), any()))
                .thenReturn(new QueueInfoResponse("gobook.demo.queue", 0, 0));
        mockMvc.perform(withToken(post(BASE + "/queues"), TestJwtFactory.validAdminToken()).content(QUEUE_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("gobook.demo.queue"));
    }

    @Test
    void invalidDtoIsRejectedBeforeReachingTheService() throws Exception {
        String admin = TestJwtFactory.validAdminToken();
        mockMvc.perform(withToken(post(BASE + "/queues"), admin).content("{\"name\":\"amq.evil\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mockMvc.perform(withToken(post(BASE + "/queues"), admin)
                .content("{\"name\":\"gobook.demo\",\"type\":\"stream\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withToken(post(BASE + "/exchanges"), admin)
                .content("{\"name\":\"gobook.demo.x\",\"type\":\"x-custom\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withToken(post(BASE + "/bindings"), admin)
                .content("{\"exchange\":\"gobook.demo.x\"}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).createQueue(any(), any());
        verify(service, never()).createExchange(any(), any());
        verify(service, never()).createBinding(any(), any());
    }

    @Test
    void protectedResourceDeletionIsForbidden() throws Exception {
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "PROTECTED_RESOURCE", "protected"))
                .when(service).deleteQueue(any(), eq("gobook.reports.generate"), eq(true), eq(true));
        mockMvc.perform(withToken(delete(BASE + "/queues/gobook.reports.generate"), TestJwtFactory.validAdminToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROTECTED_RESOURCE"));
    }

    @Test
    void queueDeletionDefaultsToIfUnusedAndIfEmpty() throws Exception {
        mockMvc.perform(withToken(delete(BASE + "/queues/gobook.demo.queue"), TestJwtFactory.validAdminToken()))
                .andExpect(status().isNoContent());
        verify(service).deleteQueue(TestJwtFactory.SUBJECT, "gobook.demo.queue", true, true);
    }

    @Test
    void listingsRequireTokenScopeAndAdminRole() throws Exception {
        for (String path : List.of("/queues", "/exchanges", "/bindings")) {
            mockMvc.perform(get(BASE + path)).andExpect(status().isUnauthorized());
            mockMvc.perform(withToken(get(BASE + path), TestJwtFactory.validReaderToken()))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(get(BASE + path), TestJwtFactory.accessToken(c -> c
                    .claim("cognito:groups", List.of("ADMIN")).claim("scope", "openid email"))))
                    .andExpect(status().isForbidden());
        }
        verify(queries, never()).listQueues();
        verify(queries, never()).listExchanges();
        verify(queries, never()).listBindings();
    }

    @Test
    void adminListsQueuesExchangesAndBindings() throws Exception {
        String admin = TestJwtFactory.validAdminToken();
        when(queries.listQueues()).thenReturn(List.of(
                new QueueSummary("gobook.reports.generate", "quorum", true, 0, 1, true)));
        when(queries.listExchanges()).thenReturn(List.of(
                new ExchangeSummary("gobook.demo.x", "direct", true, false)));
        when(queries.listBindings()).thenReturn(List.of(
                new BindingSummary("gobook.demo.x", "gobook.demo.queue", "queue", "demo", false)));

        mockMvc.perform(withToken(get(BASE + "/queues"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("gobook.reports.generate"))
                .andExpect(jsonPath("$[0].protectedResource").value(true));
        mockMvc.perform(withToken(get(BASE + "/exchanges"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("direct"));
        mockMvc.perform(withToken(get(BASE + "/bindings"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].routingKey").value("demo"));
    }

    @Test
    void brokerUnavailableIsReportedWithoutInternalDetails() throws Exception {
        when(queries.listQueues()).thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "MANAGEMENT_UNAVAILABLE", "Broker management API unavailable."));
        mockMvc.perform(withToken(get(BASE + "/queues"), TestJwtFactory.validAdminToken()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MANAGEMENT_UNAVAILABLE"));
    }

    @Test
    void unknownRoutesAreDenied() throws Exception {
        mockMvc.perform(withToken(get("/api/v1/other"), TestJwtFactory.validAdminToken()))
                .andExpect(status().isForbidden());
    }
}
