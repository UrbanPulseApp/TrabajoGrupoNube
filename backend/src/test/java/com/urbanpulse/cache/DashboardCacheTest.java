package com.urbanpulse.cache;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.urbanpulse.dto.IncidentFilterRequest;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.UserRepository;
import com.urbanpulse.service.DashboardSummaryCalculator;
import com.urbanpulse.service.IncidentFilterResolver;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Indicators cached in a real Redis (ADR-38). The tests are not transactional, because the cache is
 * invalidated after the commit; every test uses its own category instead.
 */
@SpringBootTest(properties = "spring.cache.type=redis")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class DashboardCacheTest {

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private MeterRegistry meters;
    @Autowired
    private IncidentRepository incidentRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private DashboardSummaryCalculator calculator;
    @Autowired
    private IncidentFilterResolver filterResolver;
    @Autowired
    private TransactionTemplate transaction;

    private final String category = "CACHE-" + UUID.randomUUID();
    private User operator;
    private User technician;

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.redis.host", REDIS::getHost);
        registry.add("spring.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @BeforeEach
    void startWithAnEmptyCache() {
        redis.delete(keys());
        operator = createUser(Role.OPERATOR);
        technician = createUser(Role.TECHNICIAN);
    }

    @Test
    void shouldAnswerTheSecondRequestFromTheCache() throws Exception {
        report();
        double hits = gets("hit");
        double misses = gets("miss");

        JsonNode first = summary(operator, "");
        JsonNode second = summary(operator, "");

        assertThat(first.get("total").asInt()).isEqualTo(1);
        assertThat(second).isEqualTo(first);
        assertThat(gets("miss") - misses).isEqualTo(1);
        assertThat(gets("hit") - hits).isEqualTo(1);
    }

    @Test
    void shouldNotUseTheDatabaseWhenTheSummaryIsCached() {
        IncidentFilterRequest filters = new IncidentFilterRequest();
        filters.setCategory(List.of(category));
        long before = databaseConnections();
        calculator.calculate(filterResolver.resolve(filters), null);
        long connections = databaseConnections();
        assertThat(connections).isGreaterThan(before);

        calculator.calculate(filterResolver.resolve(filters), null);

        assertThat(databaseConnections()).isEqualTo(connections);
    }

    @Test
    void shouldShareTheEntryBetweenEquivalentFiltersAndOperators() throws Exception {
        summary(operator, "&status=REPORTED,VALIDATED&q=Bache");
        summary(createUser(Role.ADMIN), "&status=VALIDATED&status=REPORTED&q=%20bache%20");

        assertThat(keys()).hasSize(1);
    }

    @Test
    void shouldUseADifferentEntryForEachFilter() throws Exception {
        String[] filters = {"", "&status=REPORTED", "&district=NONE", "&q=bache", "&minReports=2",
                "&from=2026-01-01T00:00:00", "&to=2026-01-01T00:00:00", "&assignedToMe=true",
                // The text of a filter cannot pass for another filter.
                "&q=x%26minReports%3D2", "&q=x&minReports=2"};
        for (String filter : filters) {
            summary(operator, filter);
        }

        assertThat(keys()).hasSize(filters.length);
    }

    @Test
    void shouldStoreTheResponseAsPlainJson() throws Exception {
        report();
        JsonNode response = summary(operator, "");

        String stored = redis.opsForValue().get(keys().iterator().next());

        assertThat(objectMapper.readTree(stored)).isEqualTo(response);
    }

    @Test
    void shouldExpireAfterTheConfiguredTime() throws Exception {
        summary(operator, "");
        String key = keys().iterator().next();
        assertThat(redis.getExpire(key, TimeUnit.SECONDS)).isBetween(50L, 60L);

        redis.expire(key, 1, TimeUnit.MILLISECONDS);
        Thread.sleep(20);
        double misses = gets("miss");
        summary(operator, "");

        assertThat(gets("miss") - misses).isEqualTo(1);
    }

    @Test
    void shouldInvalidateAfterEveryChangeThatAffectsTheIndicators() throws Exception {
        assertThat(summary(operator, "").get("total").asInt()).isZero();

        String incidentId = report();
        assertThat(summary(operator, "").get("total").asInt()).isEqualTo(1);

        send(createUser(Role.CITIZEN), post("/api/reports"), reportJson(incidentId), 201);
        assertThat(summary(operator, "").at("/mostReported/0/reportCount").asInt()).isEqualTo(2);

        send(operator, patch("/api/incidents/" + incidentId), "{\"status\":\"VALIDATED\"}", 200);
        assertThat(summary(operator, "").at("/byStatus/VALIDATED").asInt()).isEqualTo(1);

        assertThat(summary(technician, "").at("/myAssignments/ACTIVE").asInt()).isZero();
        String assignment = send(operator, post("/api/incidents/" + incidentId + "/assignments"),
                "{\"department\":\"MOBILITY\",\"technicianId\":\"" + technician.getId() + "\"}", 201);
        assertThat(summary(operator, "").at("/byStatus/ASSIGNED").asInt()).isEqualTo(1);
        assertThat(summary(technician, "").at("/myAssignments/ACTIVE").asInt()).isEqualTo(1);

        String assignmentId = JsonPath.read(assignment, "$.id");
        send(operator, patch("/api/incidents/" + incidentId + "/assignments/" + assignmentId),
                "{\"status\":\"CANCELLED\"}", 200);
        assertThat(summary(technician, "").at("/myAssignments/CANCELLED").asInt()).isEqualTo(1);
    }

    @Test
    void shouldKeepTheCacheWhenTheChangeIsRolledBack() throws Exception {
        UUID incidentId = UUID.fromString(report());
        summary(operator, "");

        transaction.executeWithoutResult(status -> {
            incidentRepository.findById(incidentId).orElseThrow().setStatus(IncidentStatus.REJECTED);
            incidentRepository.flush();
            status.setRollbackOnly();
        });

        assertThat(keys()).hasSize(1);
    }

    @Test
    void shouldNotShareTheOwnAssignmentsBetweenTechnicians() throws Exception {
        String incidentId = report();
        send(operator, patch("/api/incidents/" + incidentId), "{\"status\":\"VALIDATED\"}", 200);
        send(operator, post("/api/incidents/" + incidentId + "/assignments"),
                "{\"department\":\"MOBILITY\",\"technicianId\":\"" + technician.getId() + "\"}", 201);
        User colleague = createUser(Role.TECHNICIAN);

        assertThat(summary(technician, "&assignedToMe=true").get("total").asInt()).isEqualTo(1);
        assertThat(summary(colleague, "&assignedToMe=true").get("total").asInt()).isZero();
        assertThat(summary(technician, "").at("/myAssignments/ACTIVE").asInt()).isEqualTo(1);
        assertThat(summary(colleague, "").at("/myAssignments/ACTIVE").asInt()).isZero();
        assertThat(summary(operator, "").get("myAssignments").isNull()).isTrue();
    }

    @Test
    void shouldIgnoreAnEntryThatCannotBeRead() throws Exception {
        report();
        summary(operator, "");
        redis.opsForValue().set(keys().iterator().next(), "written by another version");

        assertThat(summary(operator, "").get("total").asInt()).isEqualTo(1);
    }

    private JsonNode summary(User account, String filters) throws Exception {
        String url = "/api/dashboard/summary?category=" + category + filters;
        return objectMapper.readTree(mockMvc.perform(get(URI.create(url))
                        .with(user(account.getEmail()).roles(account.getRole().name())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
    }

    private String report() throws Exception {
        return JsonPath.read(send(createUser(Role.CITIZEN), post("/api/reports"), reportJson(null), 201),
                "$.incidentId");
    }

    private String reportJson(String targetIncidentId) {
        return "{\"title\":\"Bache\",\"description\":\"Hay un bache hondo\",\"category\":\"" + category
                + "\",\"latitude\":36.72,\"longitude\":-4.42"
                + (targetIncidentId == null ? "" : ",\"targetIncidentId\":\"" + targetIncidentId + "\"") + "}";
    }

    private String send(User account, MockHttpServletRequestBuilder request, String json, int expected)
            throws Exception {
        return mockMvc.perform(request.with(csrf())
                        .with(user(account.getEmail()).roles(account.getRole().name()))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    private Set<String> keys() {
        return redis.keys("*");
    }

    private long databaseConnections() {
        return meters.get("hikaricp.connections.acquire").timer().count();
    }

    private double gets(String result) {
        return meters.get("cache.gets").tag("result", result).functionCounter().count();
    }

    private User createUser(Role role) {
        User account = new User();
        account.setName("Cuenta de prueba");
        account.setEmail(role.name().toLowerCase() + "." + UUID.randomUUID() + "@urbanpulse.test");
        account.setRole(role);
        account.setActive(true);
        return userRepository.saveAndFlush(account);
    }
}
