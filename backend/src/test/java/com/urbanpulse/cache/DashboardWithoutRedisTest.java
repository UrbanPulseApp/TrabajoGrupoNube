package com.urbanpulse.cache;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The worst failure of Redis: it accepts the connection and never answers. The indicators come from
 * PostgreSQL after a short wait and nothing else notices (ADR-38).
 */
@SpringBootTest(properties = "spring.cache.type=redis")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class DashboardWithoutRedisTest {

    private static final ServerSocket SILENT_SERVER = silentServer();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.redis.host", () -> "127.0.0.1");
        registry.add("spring.redis.port", SILENT_SERVER::getLocalPort);
    }

    @AfterAll
    static void closeServer() throws IOException {
        SILENT_SERVER.close();
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void shouldAnswerFromTheDatabaseAndWarn(CapturedOutput output) throws Exception {
        String category = "NO-REDIS-" + UUID.randomUUID();
        assertTimeout(Duration.ofSeconds(3), () -> mockMvc.perform(post("/api/reports").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Bache\",\"description\":\"Hay un bache hondo\",\"category\":\""
                                + category + "\",\"latitude\":36.72,\"longitude\":-4.42}"))
                .andExpect(status().isCreated()));

        assertTimeout(Duration.ofSeconds(3), () -> mockMvc.perform(get("/api/dashboard/summary")
                        .param("category", category))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(1))));

        assertThat(output).contains("WARN").contains("Redis cache unavailable");
    }

    /** The healthcheck of the container uses it: without Redis the monolith is still healthy. */
    @Test
    void shouldStayHealthy() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("UP")));
    }

    private static ServerSocket silentServer() {
        try {
            return new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
