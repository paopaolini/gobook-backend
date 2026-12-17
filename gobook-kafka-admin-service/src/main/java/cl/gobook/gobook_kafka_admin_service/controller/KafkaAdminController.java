package cl.gobook.gobook_kafka_admin_service.controller;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.ConsumerGroupDetails;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.ConsumerGroupSummary;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.CreateTopicRequest;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.TopicDetails;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.TopicSummary;
import cl.gobook.gobook_kafka_admin_service.service.KafkaAdminService;

/**
 * API REST de administración Kafka (solo ADMIN con scope gobook-api/access, ver SecurityConfig).
 * El actor auditado es el claim sub del access token, nunca un dato del cliente.
 */
@RestController
@RequestMapping("/api/v1/admin/kafka")
public class KafkaAdminController {

    private final KafkaAdminService service;

    public KafkaAdminController(KafkaAdminService service) {
        this.service = service;
    }

    @GetMapping("/topics")
    public List<TopicSummary> listTopics() {
        return service.listTopics();
    }

    @PostMapping("/topics")
    @ResponseStatus(HttpStatus.CREATED)
    public TopicDetails createTopic(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateTopicRequest request) {
        return service.createTopic(jwt.getSubject(), request);
    }

    @GetMapping("/topics/{name}")
    public TopicDetails describeTopic(@PathVariable String name) {
        return service.describeTopic(name);
    }

    @DeleteMapping("/topics/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTopic(@AuthenticationPrincipal Jwt jwt, @PathVariable String name) {
        service.deleteTopic(jwt.getSubject(), name);
    }

    @GetMapping("/consumer-groups")
    public List<ConsumerGroupSummary> listConsumerGroups() {
        return service.listConsumerGroups();
    }

    @GetMapping("/consumer-groups/{groupId}")
    public ConsumerGroupDetails describeConsumerGroup(@PathVariable String groupId) {
        return service.describeConsumerGroup(groupId);
    }
}
