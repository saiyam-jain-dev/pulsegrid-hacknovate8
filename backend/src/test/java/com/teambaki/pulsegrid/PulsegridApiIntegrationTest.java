package com.teambaki.pulsegrid;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
class PulsegridApiIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
            .apply(springSecurity())
            .build();
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        String body = objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", password));
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return json.get("token").asText();
    }

    @Test
    void unauthenticatedTriageRequestReturns401() throws Exception {
        mockMvc.perform(get("/api/triage"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void endToEndIdempotentTriageRbacAndRagFlow() throws Exception {
        String responderToken = loginAndGetToken("responder@pulsegrid.org", "Pulse@123");
        String reviewerToken = loginAndGetToken("reviewer@pulsegrid.org", "Pulse@123");

        String payload = """
            {
              "clientEventId": "evt-test-9001",
              "patientName": "Ramesh Kumar",
              "symptoms": "Severe breathlessness, SpO2 85%",
              "severity": "CRITICAL",
              "neededItem": "oxygen_cylinders",
              "quantity": 5,
              "location": "Delhi"
            }
            """;

        // First sync creates (201)
        MvcResult created = mockMvc.perform(post("/api/triage")
                .header("Authorization", "Bearer " + responderToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.idempotentReplay").value(false))
            .andReturn();

        long caseId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        // Duplicate retry returns 200 with idempotentReplay=true
        mockMvc.perform(post("/api/triage")
                .header("Authorization", "Bearer " + responderToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.idempotentReplay").value(true));

        // RESPONDER cannot approve/dispatch -> 403 Forbidden
        mockMvc.perform(patch("/api/triage/" + caseId + "/status")
                .header("Authorization", "Bearer " + responderToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"DISPATCHED\"}"))
            .andExpect(status().isForbidden());

        // REVIEWER can dispatch -> 200 OK
        mockMvc.perform(patch("/api/triage/" + caseId + "/status")
                .header("Authorization", "Bearer " + reviewerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"DISPATCHED\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DISPATCHED"));

        // Match hubs for 5 oxygen_cylinders in Delhi -> Noida Sector 62 (18 qty) before closer AIIMS (3 qty)
        mockMvc.perform(get("/api/hubs/match")
                .param("itemName", "oxygen_cylinders")
                .param("city", "Delhi")
                .param("qty", "5")
                .header("Authorization", "Bearer " + responderToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].name").value("Noida Sector 62 Relief Hub"))
            .andExpect(jsonPath("$[0].canFulfillFully").value(true));

        // Grounded RAG query works even without external worker running
        mockMvc.perform(post("/api/sops/query")
                .header("Authorization", "Bearer " + responderToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\": \"What should we do when SpO2 is below 90 percent?\", \"topK\": 2}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.structuredTriage.grounded").value(true))
            .andExpect(jsonPath("$.structuredTriage.recommendedSeverity").value("CRITICAL"));
    }
}
