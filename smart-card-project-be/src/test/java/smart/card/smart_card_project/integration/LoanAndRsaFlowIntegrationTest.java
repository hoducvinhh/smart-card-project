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
import smart.card.smart_card_project.entity.BorrowRecord;
import smart.card.smart_card_project.repository.BookRepository;
import smart.card.smart_card_project.repository.BorrowRecordRepository;
import smart.card.smart_card_project.repository.CardAuditLogRepository;
import smart.card.smart_card_project.repository.LoanChallengeRepository;
import smart.card.smart_card_project.repository.SmartCardRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
class LoanAndRsaFlowIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BorrowRecordRepository borrowRecordRepository;

    @Autowired
    private LoanChallengeRepository challengeRepository;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private SmartCardRepository smartCardRepository;

    @Autowired
    private CardAuditLogRepository auditLogRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
        borrowRecordRepository.deleteAll();
        challengeRepository.deleteAll();
        bookRepository.deleteAll();
        auditLogRepository.deleteAll();
        smartCardRepository.deleteAll();
    }

    @Test
    void testBookCrudRsaBorrowRenewOverdueReturnAndFinePayment() throws Exception {
        // 1. Admin login
        MvcResult loginResult = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin_test\",\"password\":\"AdminTestPassword123!\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String jwt = objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("accessToken").asText();

        // 2. Admin creates a book
        String bookCode = "BOOK-SC-01";
        String createBookJson = """
                {
                  "bookCode": "%s",
                  "title": "JavaCard & Smart Card Security",
                  "author": "Tran Van B",
                  "category": "Computer Science",
                  "totalQuantity": 2
                }
                """.formatted(bookCode);
        mockMvc.perform(post("/api/v1/admin/books")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBookJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookCode").value(bookCode))
                .andExpect(jsonPath("$.availableQuantity").value(2))
                .andExpect(jsonPath("$.status").value("AVAILABLE"));

        // Public book catalog works
        mockMvc.perform(get("/api/v1/books").param("keyword", "JavaCard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].bookCode").value(bookCode));

        // 3. Issue smart card (generates RSA-2048 keypair on jCardSim applet)
        String cardUid = "CARD-LOAN-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String createCardJson = """
                {
                  "cardUid": "%s",
                  "pin": "123456",
                  "readerCode": "RD100",
                  "fullName": "Le Thi C",
                  "dateOfBirth": "2002-09-01",
                  "studentId": "SV2024999",
                  "email": "c.le@university.edu.vn"
                }
                """.formatted(cardUid);
        mockMvc.perform(post("/api/v1/admin/cards")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createCardJson))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/admin/cards/" + cardUid + "/public-key")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.algorithm").value("RSA-2048-SHA256"))
                .andExpect(jsonPath("$.publicKeyBase64").isNotEmpty())
                .andExpect(jsonPath("$.fingerprint").isNotEmpty());

        // 4. Request BORROW challenge
        MvcResult challengeRes = mockMvc.perform(post("/api/v1/loans/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cardUid":"%s","action":"BORROW","targetRef":"%s"}
                                """.formatted(cardUid, bookCode)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonce").isNotEmpty())
                .andReturn();
        String challengeId = objectMapper.readTree(challengeRes.getResponse().getContentAsString()).get("challengeId").asText();

        // Wrong PIN fails and decrements tries on virtual card
        mockMvc.perform(post("/api/v1/loans/borrow")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cardUid":"%s","bookCode":"%s","pin":"000000","challengeId":"%s"}
                                """.formatted(cardUid, bookCode, challengeId)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.remainingAttempts").value(2));

        // Correct PIN signs payload on virtual card & verifies RSA signature
        MvcResult borrowRes = mockMvc.perform(post("/api/v1/loans/borrow")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cardUid":"%s","bookCode":"%s","pin":"123456","challengeId":"%s"}
                                """.formatted(cardUid, bookCode, challengeId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.signatureVerified").value(true))
                .andExpect(jsonPath("$.rsaAlgorithm").value("RSA-2048-SHA256"))
                .andExpect(jsonPath("$.signatureBase64").isNotEmpty())
                .andExpect(jsonPath("$.loan.status").value("BORROWED"))
                .andReturn();

        JsonNode borrowJson = objectMapper.readTree(borrowRes.getResponse().getContentAsString());
        UUID loanId = UUID.fromString(borrowJson.get("loan").get("id").asText());

        // Replay of the same challenge must be rejected
        mockMvc.perform(post("/api/v1/loans/borrow")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cardUid":"%s","bookCode":"%s","pin":"123456","challengeId":"%s"}
                                """.formatted(cardUid, bookCode, challengeId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHALLENGE_ALREADY_USED"));

        // Verify book availableQuantity decremented to 1
        mockMvc.perform(get("/api/v1/books/" + bookCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(1));

        // 5. Renew loan with PIN + RSA signature
        mockMvc.perform(post("/api/v1/loans/" + loanId + "/renew")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cardUid":"%s","pin":"123456"}
                                """.formatted(cardUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signatureVerified").value(true))
                .andExpect(jsonPath("$.loan.renewalCount").value(1));

        // 6. Simulate overdue loan (dueDate = 3 days ago) and return book -> computes fine = 3 * 5000 = 15000
        BorrowRecord record = borrowRecordRepository.findById(loanId).orElseThrow();
        record.setDueDate(OffsetDateTime.now().minusDays(2).minusHours(1));
        borrowRecordRepository.save(record);

        mockMvc.perform(post("/api/v1/loans/" + loanId + "/return")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cardUid":"%s","pin":"123456"}
                                """.formatted(cardUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signatureVerified").value(true))
                .andExpect(jsonPath("$.loan.status").value("OVERDUE_RETURNED"))
                .andExpect(jsonPath("$.loan.overdueDays").value(3))
                .andExpect(jsonPath("$.loan.fineAmount").value(15000))
                .andExpect(jsonPath("$.loan.fineStatus").value("UNPAID"));

        // Inventory restored to 2
        mockMvc.perform(get("/api/v1/books/" + bookCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(2));

        // 7. Borrowing while unpaid fine exists is blocked
        mockMvc.perform(post("/api/v1/loans/borrow")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cardUid":"%s","bookCode":"%s","pin":"123456"}
                                """.formatted(cardUid, bookCode)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNPAID_FINES_EXIST"));

        // Admin marks fine PAID -> borrowing succeeds again
        mockMvc.perform(post("/api/v1/admin/loans/" + loanId + "/pay-fine")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fineStatus").value("PAID"));

        mockMvc.perform(post("/api/v1/loans/borrow")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cardUid":"%s","bookCode":"%s","pin":"123456"}
                                """.formatted(cardUid, bookCode)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.signatureVerified").value(true));
    }
}
