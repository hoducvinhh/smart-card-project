package smart.card.smart_card_project.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import smart.card.smart_card_project.repository.CardAuditLogRepository;
import smart.card.smart_card_project.repository.SmartCardRepository;
import smart.card.smart_card_project.smartcard.JCardSimCardManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
class AdminAndMobileFlowIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SmartCardRepository smartCardRepository;

    @Autowired
    private CardAuditLogRepository auditLogRepository;

    @Autowired
    private JCardSimCardManager jCardSimCardManager;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
        auditLogRepository.deleteAll();
        smartCardRepository.deleteAll();
    }

    @Test
    void testFullAdminCrudSoftDeleteRestoreAutoLockResetPinAndAuditLogs() throws Exception {
        // 1. Accessing protected admin endpoint without JWT returns 401
        mockMvc.perform(get("/api/v1/admin/cards"))
                .andExpect(status().isUnauthorized());

        // 2. Admin login and obtain JWT
        MvcResult loginResult = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin_test\",\"password\":\"AdminTestPassword123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        JsonNode loginJson = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String jwt = loginJson.get("accessToken").asText();

        String cardUid = "CARD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String avatarBase64 = Base64.getEncoder().encodeToString("FAKEPNG_DATA_12345".getBytes(StandardCharsets.UTF_8));

        // 3. Create card with encrypted profile + avatar
        String createBody = """
                {
                  "cardUid": "%s",
                  "pin": "123456",
                  "readerCode": "RD001",
                  "fullName": "Nguyen Van A",
                  "dateOfBirth": "2003-05-15",
                  "studentId": "SV2024001",
                  "email": "a.nguyen@example.edu.vn",
                  "avatarBase64": "%s",
                  "avatarContentType": "image/png"
                }
                """.formatted(cardUid, avatarBase64);

        mockMvc.perform(post("/api/v1/admin/cards")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cardUid").value(cardUid))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.profile.fullName").value("Nguyen Van A"))
                .andExpect(jsonPath("$.avatarBase64").value(avatarBase64));

        // Check jCardSim simulator status endpoint
        mockMvc.perform(get("/api/v1/admin/cards/" + cardUid + "/simulator")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.installedOnSimulator").value(true))
                .andExpect(jsonPath("$.triesRemaining").value(3));

        // 4. Admin updates card profile
        String updateBody = """
                {
                  "readerCode": "RD001",
                  "fullName": "Nguyen Van A Updated",
                  "dateOfBirth": "2003-05-15",
                  "studentId": "SV2024001",
                  "email": "a.updated@example.edu.vn",
                  "removeAvatar": false
                }
                """;
        mockMvc.perform(put("/api/v1/admin/cards/" + cardUid)
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.fullName").value("Nguyen Van A Updated"))
                .andExpect(jsonPath("$.avatarBase64").value(avatarBase64));

        // 5. Soft delete card -> Mobile verify-pin rejected (403 CARD_DISABLED)
        mockMvc.perform(delete("/api/v1/admin/cards/" + cardUid)
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));

        mockMvc.perform(post("/api/v1/mobile/cards/" + cardUid + "/verify-pin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pin\":\"123456\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CARD_DISABLED"));

        // 6. Restore card -> evict simulator from RAM to simulate backend restart -> Mobile still restores EEPROM & verifies PIN
        mockMvc.perform(post("/api/v1/admin/cards/" + cardUid + "/restore")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        jCardSimCardManager.evictFromMemory(cardUid);
        assertFalse(jCardSimCardManager.hasActiveSimulator(cardUid));

        mockMvc.perform(post("/api/v1/mobile/cards/" + cardUid + "/verify-pin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pin\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.fullName").value("Nguyen Van A Updated"))
                .andExpect(jsonPath("$.avatarBase64").value(avatarBase64));

        assertTrue(jCardSimCardManager.hasActiveSimulator(cardUid));

        // 7. Mobile wrong PIN 3 times -> auto-locked (423 CARD_LOCKED)
        mockMvc.perform(post("/api/v1/mobile/cards/" + cardUid + "/verify-pin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pin\":\"000000\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.remainingAttempts").value(2));

        mockMvc.perform(post("/api/v1/mobile/cards/" + cardUid + "/verify-pin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pin\":\"000000\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.remainingAttempts").value(1));

        mockMvc.perform(post("/api/v1/mobile/cards/" + cardUid + "/verify-pin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pin\":\"000000\"}"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("CARD_LOCKED"));

        // 8. Admin reset PIN -> Mobile works with new PIN and preserves all data & avatar
        mockMvc.perform(post("/api/v1/admin/cards/" + cardUid + "/reset-pin")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPin\":\"654321\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.pinAttemptsRemaining").value(3));

        mockMvc.perform(post("/api/v1/mobile/cards/" + cardUid + "/verify-pin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pin\":\"654321\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.fullName").value("Nguyen Van A Updated"))
                .andExpect(jsonPath("$.avatarBase64").value(avatarBase64));

        // 9. Mobile change PIN -> old PIN rejected, new PIN succeeds
        mockMvc.perform(put("/api/v1/mobile/cards/" + cardUid + "/change-pin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPin\":\"654321\",\"newPin\":\"112233\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(post("/api/v1/mobile/cards/" + cardUid + "/verify-pin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pin\":\"654321\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/mobile/cards/" + cardUid + "/verify-pin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pin\":\"112233\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.email").value("a.updated@example.edu.vn"));

        // 10. Audit logs contain ADMIN_WEB & USER_MOBILE events and never leak plaintext PINs
        MvcResult auditResult = mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .param("cardUid", cardUid)
                        .param("size", "50")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(greaterThanOrEqualTo(8))))
                .andReturn();

        String auditJson = auditResult.getResponse().getContentAsString();
        assertFalse(auditJson.contains("123456"));
        assertFalse(auditJson.contains("654321"));
        assertFalse(auditJson.contains("112233"));
    }
}
