package com.autoparts.erp.ai;

import com.autoparts.erp.ai.enums.AnswerFocus;
import com.autoparts.erp.ai.enums.IntentType;
import com.autoparts.erp.ai.model.AiUser;
import com.autoparts.erp.ai.model.ConversationState;
import com.autoparts.erp.ai.model.ExecutionOutcome;
import com.autoparts.erp.ai.model.ToolInvocation;
import com.autoparts.erp.ai.model.ToolResult;
import com.autoparts.erp.ai.provider.LlmProviderService;
import com.autoparts.erp.ai.rag.RagService;
import com.autoparts.erp.ai.repository.ConversationRepository;
import com.autoparts.erp.ai.repository.MessageRepository;
import com.autoparts.erp.ai.security.AiSecurityService;
import com.autoparts.erp.ai.service.AiOrchestrator;
import com.autoparts.erp.ai.service.ConversationContextResolver;
import com.autoparts.erp.ai.service.ConversationMemoryService;
import com.autoparts.erp.ai.service.ConversationService;
import com.autoparts.erp.ai.service.QuestionUnderstandingService;
import com.autoparts.erp.ai.service.ResponseService;
import com.autoparts.erp.ai.service.ToolExecutionService;
import com.autoparts.erp.ai.service.ToolSelectionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.autoparts.erp.ai.model.Citation;
class ContextAwareFollowUpTest {

    private ConversationRepository conversationRepository;
    private MessageRepository messageRepository;
    private ConversationService conversationService;
    private ConversationContextResolver contextResolver;
    private QuestionUnderstandingService understandingService;
    private ToolSelectionService toolSelectionService;
    private ToolExecutionService executionService;
    private RagService ragService;
    private LlmProviderService llmProvider;
    private ResponseService responseService;
    private AiOrchestrator orchestrator;
    private ObjectMapper objectMapper;
    private AiUser adminUser;

    @BeforeEach
    void setUp() {
        conversationRepository = mock(ConversationRepository.class);
        messageRepository = mock(MessageRepository.class);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        conversationService = new ConversationService(conversationRepository, messageRepository, null);
        contextResolver = new ConversationContextResolver();
        understandingService = new QuestionUnderstandingService();
        toolSelectionService = new ToolSelectionService();
        executionService = mock(ToolExecutionService.class);
        ragService = mock(RagService.class);
        llmProvider = mock(LlmProviderService.class);
        AiSecurityService securityService = new AiSecurityService(mock(NamedParameterJdbcTemplate.class));
        responseService = new ResponseService(securityService);
        orchestrator = new AiOrchestrator(
                securityService, conversationService, contextResolver, understandingService,
                toolSelectionService, executionService, ragService, llmProvider, responseService, objectMapper
        );
        adminUser = new AiUser("admin", Set.of("ROLE_ADMIN"));
    }

    @Test
    void initialLookupAndFocusedProductFollowUpsIncludingCacheReuseAndComparison() {
        UUID convId = UUID.randomUUID();
        Map<String, Object> searchRow = Map.of(
                "product_code", "DFS87",
                "part_no", "CHA324E",
                "name", "CHAIN LUPE",
                "brand", "Bajaj Genuine Parts",
                "category", "Body Parts & Mirrors",
                "selling_price", new BigDecimal("120.00"),
                "purchase_price", new BigDecimal("110.00"),
                "unit", "PCS"
        );
        Map<String, Object> stockRow = Map.ofEntries(
                Map.entry("product_code", "DFS87"),
                Map.entry("part_no", "CHA324E"),
                Map.entry("name", "CHAIN LUPE"),
                Map.entry("qty", 9),
                Map.entry("minimum_stock", 2),
                Map.entry("quarantine_qty", 0),
                Map.entry("scrap_qty", 0),
                Map.entry("available_qty", 9),
                Map.entry("unit", "PCS"),
                Map.entry("selling_price", new BigDecimal("120.00")),
                Map.entry("purchase_price", new BigDecimal("110.00"))
        );

        when(executionService.executeAll(anyList(), eq(adminUser), any()))
                .thenReturn(List.of(new ExecutionOutcome(
                        new ToolInvocation("PRODUCT_SEARCH", "cha324e", null, null, "", 20),
                        new ToolResult("PRODUCT_SEARCH", "PRODUCT", "Active product catalogue results", List.of(searchRow)),
                        null
                )))
                .thenReturn(List.of(new ExecutionOutcome(
                        new ToolInvocation("STOCK_LOOKUP", "DFS87", null, null, "", 20),
                        new ToolResult("STOCK_LOOKUP", "PRODUCT", "Exact product stock and pricing details", List.of(stockRow)),
                        null
                )));

        // 1. Initial product lookup
        var r1 = orchestrator.handle(convId, "Find the product CHA324E.", adminUser, () -> false);
        assertTrue(r1.text().contains("CHAIN LUPE"));

        // 2. Quantity follow-up triggers fresh STOCK_LOOKUP & focused answer
        var r2 = orchestrator.handle(convId, "How many quantity available?", adminUser, () -> false);
        assertTrue(r2.text().contains("CHAIN LUPE (DFS87)"));
        assertTrue(r2.text().contains("9 PCS available"));
        assertFalse(r2.text().contains("Bajaj Genuine Parts"));

        // 3. Purchase price, selling price, minimum stock, and comparison answered from context without extra DB queries!
        var r3 = orchestrator.handle(convId, "What is its purchase price?", adminUser, () -> false);
        assertTrue(r3.text().contains("110"));

        var r4 = orchestrator.handle(convId, "What is its selling price?", adminUser, () -> false);
        assertTrue(r4.text().contains("120"));

        var r5 = orchestrator.handle(convId, "What is the minimum stock?", adminUser, () -> false);
        assertTrue(r5.text().contains("2 PCS"));

        var r6 = orchestrator.handle(convId, "Compare available quantity with minimum stock.", adminUser, () -> false);
        assertTrue(r6.text().contains("Excess above minimum: 7 PCS"));

        // 17. Complete details request
        var r7 = orchestrator.handle(convId, "Show complete product details.", adminUser, () -> false);
        assertTrue(r7.text().contains("Quarantine qty"));

        // 18. Only 2 DB tool executions occurred across 7 turns (initial search + fresh stock lookup)
        verify(executionService, times(2)).executeAll(anyList(), eq(adminUser), any());
    }

    @Test
    void multiProductFollowUpExecutesForAllEntitiesAndAmbiguousSingularRequestsClarification() {
        UUID convId = UUID.randomUUID();
        List<Map<String, Object>> fastMovingRows = List.of(
                Map.of("product_code", "DFS87", "name", "CHAIN LUPE"),
                Map.of("product_code", "BP-002", "name", "BRAKE PAD")
        );
        when(executionService.executeAll(anyList(), eq(adminUser), any()))
                .thenReturn(List.of(new ExecutionOutcome(
                        new ToolInvocation("PRODUCTS_MOVEMENTS", "", null, null, "", 20),
                        new ToolResult("PRODUCTS_MOVEMENTS", "SALES", "Fast moving products", fastMovingRows),
                        null
                )))
                .thenReturn(List.of(
                        new ExecutionOutcome(
                                new ToolInvocation("STOCK_LOOKUP", "DFS87", null, null, "", 20),
                                new ToolResult("STOCK_LOOKUP", "PRODUCT", "Stock", List.of(Map.of("product_code", "DFS87", "name", "CHAIN LUPE", "purchase_price", new BigDecimal("110.00"), "unit", "PCS"))),
                                null
                        ),
                        new ExecutionOutcome(
                                new ToolInvocation("STOCK_LOOKUP", "BP-002", null, null, "", 20),
                                new ToolResult("STOCK_LOOKUP", "PRODUCT", "Stock", List.of(Map.of("product_code", "BP-002", "name", "BRAKE PAD", "purchase_price", new BigDecimal("250.00"), "unit", "SET"))),
                                null
                        )
                ));

        orchestrator.handle(convId, "Show fast-moving products last 7 days.", adminUser, () -> false);

        // 10. Ambiguous singular reference asks for clarification
        var clarify = orchestrator.handle(convId, "What is its purchase price?", adminUser, () -> false);
        assertTrue(clarify.text().contains("multiple items"));
        assertTrue(clarify.text().contains("DFS87"));

        // 6. Plural follow-up fetches purchase prices for all products
        var multiPrices = orchestrator.handle(convId, "Show their purchase prices.", adminUser, () -> false);
        assertTrue(multiPrices.text().contains("CHAIN LUPE (DFS87)"));
        assertTrue(multiPrices.text().contains("BRAKE PAD (BP-002)"));
        assertTrue(multiPrices.text().contains("110"));
        assertTrue(multiPrices.text().contains("250"));
    }

    @Test
    void customerBalancesDateModificationAndSalesComparisonFollowUps() {
        var custState = new ConversationState("CUSTOMER_TOP", "CUSTOMER", "", null, null, 20, "");
        var balanceUnderstanding = understandingService.understand("What are their outstanding balances?", custState);
        assertEquals(AnswerFocus.OUTSTANDING_BALANCE, balanceUnderstanding.answerFocus());
        assertEquals("CUSTOMER_BALANCES", toolSelectionService.selectTools("What are their outstanding balances?", balanceUnderstanding, custState).get(0).toolName());

        var dateModUnderstanding = understandingService.understand("What about last month?", custState);
        var dateInv = toolSelectionService.selectTools("What about last month?", dateModUnderstanding, custState).get(0);
        assertNotNull(dateInv.dateFrom());
        assertNotNull(dateInv.dateTo());

        var salesState = new ConversationState("SALES_SUMMARY", "SALES", "", null, null, 20, "");
        var cmpUnderstanding = understandingService.understand("Compare with yesterday.", salesState);
        assertEquals(2, toolSelectionService.selectTools("Compare with yesterday.", cmpUnderstanding, salesState).size());

        var invoiceState = new ConversationState("SALES_INVOICE_SEARCH", "SALES", "INV/26-27/00003", null, null, 20, "INV/26-27/00003");
        var itemsUnderstanding = understandingService.understand("how many products sell for above invoice?", invoiceState);
        assertTrue(itemsUnderstanding.followUp());
        var itemsInv = toolSelectionService.selectTools("how many products sell for above invoice?", itemsUnderstanding, invoiceState).get(0);
        assertEquals("SALES_INVOICE_ITEMS", itemsInv.toolName());
        assertEquals("INV/26-27/00003", itemsInv.searchTerm());

        var reportsState = new ConversationState("REPORTS_OVERVIEW", "REPORTS", "", null, null, 20, "");
        var purchaseMonthUnderstanding = understandingService.understand("this month total purchase?", reportsState);
        assertFalse(purchaseMonthUnderstanding.followUp());
        var purchaseMonthInv = toolSelectionService.selectTools("this month total purchase?", purchaseMonthUnderstanding, reportsState).get(0);
        assertEquals("PURCHASE_SUMMARY", purchaseMonthInv.toolName());
        assertNotNull(purchaseMonthInv.dateFrom());
        assertNotNull(purchaseMonthInv.dateTo());

        var fastMovingUnderstanding = understandingService.understand("show fast-moving last 7 days", ConversationState.empty());
        assertEquals(IntentType.BUSINESS, fastMovingUnderstanding.intent());
        var fastMovingInv = toolSelectionService.selectTools("show fast-moving last 7 days", fastMovingUnderstanding, ConversationState.empty()).get(0);
        assertEquals("PRODUCTS_MOVEMENTS", fastMovingInv.toolName());
        assertNotNull(fastMovingInv.dateFrom());
        assertNotNull(fastMovingInv.dateTo());
    }

    @Test
    @SuppressWarnings("unchecked")
    void persistsAndRestoresMemoryAcrossRestartAndIsolatesUsers() {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        AtomicReference<String> storedJson = new AtomicReference<>();
        AtomicReference<String> storedOwner = new AtomicReference<>();

        when(jdbc.update(anyString(), any(MapSqlParameterSource.class))).thenAnswer(inv -> {
            MapSqlParameterSource params = inv.getArgument(1);
            storedJson.set(String.valueOf(params.getValue("memoryState")));
            storedOwner.set(String.valueOf(params.getValue("owner")));
            return 1;
        });
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class))).thenAnswer(inv -> {
            MapSqlParameterSource params = inv.getArgument(1);
            if (storedJson.get() != null && params.getValue("owner").equals(storedOwner.get())) {
                return List.of(storedJson.get());
            }
            return List.of();
        });

        UUID convId = UUID.randomUUID();
        ConversationMemoryService memory1 = new ConversationMemoryService(jdbc, objectMapper, Duration.ofDays(30));
        ConversationService service1 = new ConversationService(conversationRepository, messageRepository, memory1);
        service1.updateState(
                convId, "userA", "STOCK_LOOKUP", "PRODUCT", "DFS87", null, null, 20,
                "DFS87", AnswerFocus.AVAILABLE_QUANTITY, "How many?", "9 PCS", IntentType.BUSINESS,
                List.of("DFS87"), List.of(Map.of("product_code", "DFS87", "available_qty", 9))
        );

        // Simulate application restart with fresh ConversationMemoryService & ConversationService
        ConversationMemoryService memory2 = new ConversationMemoryService(jdbc, objectMapper, Duration.ofDays(30));
        ConversationService service2 = new ConversationService(conversationRepository, messageRepository, memory2);

        ConversationState restoredForUserA = service2.getState(convId, "userA");
        assertEquals("DFS87", restoredForUserA.lastEntityToken());
        assertEquals(AnswerFocus.AVAILABLE_QUANTITY, restoredForUserA.lastAnswerFocus());

        // 16. Context isolation between users
        ConversationState isolatedForUserB = service2.getState(convId, "userB");
        assertNull(isolatedForUserB.lastToolName());

        // 11. Missing conversation memory returns empty state safely
        assertNull(service2.getState(null, "userA").lastToolName());

        // 15. Unauthorized conversation access rejected
        when(conversationRepository.exists(convId, "userB")).thenReturn(false);
        assertThrows(IllegalArgumentException.class, () -> service2.requireOwned(convId, "userB"));
    }

    @Test
    void handlesFailedToolExecutionAndEmptyResultsHonesty() {
        UUID convId = UUID.randomUUID();

        // 13. Failed tool execution
        when(executionService.executeAll(anyList(), eq(adminUser), any()))
                .thenReturn(List.of(new ExecutionOutcome(
                        new ToolInvocation("PRODUCT_SEARCH", "NONEXISTENT", null, null, "", 20),
                        null,
                        "The requested ERP data is temporarily unavailable."
                )))
                .thenReturn(List.of(new ExecutionOutcome(
                        new ToolInvocation("PRODUCT_SEARCH", "NONEXISTENT", null, null, "", 20),
                        new ToolResult("PRODUCT_SEARCH", "PRODUCT", "Active product catalogue results", List.of()),
                        null
                )));

        var failed = orchestrator.handle(convId, "Find product NONEXISTENT", adminUser, () -> false);
        assertTrue(failed.text().contains("temporarily unavailable"));

        // 14. Empty results
        var empty = orchestrator.handle(convId, "Find product NONEXISTENT", adminUser, () -> false);
        assertTrue(empty.text().contains("No records found"));
    }

    @Test
    void hybridSemanticFallbackRoutesNovelPhrasingAndIgnoresNonJson() {
        UUID convId = UUID.randomUUID();
        when(llmProvider.complete(eq("intent_classifier"), anyString(), anyString(), any()))
                .thenReturn("{\"intent\":\"BUSINESS\",\"toolName\":\"LOW_STOCK\",\"searchTerm\":\"\"}");
        when(executionService.executeAll(anyList(), eq(adminUser), any()))
                .thenReturn(List.of(new ExecutionOutcome(
                        new ToolInvocation("LOW_STOCK", "", null, null, "", 20),
                        new ToolResult("LOW_STOCK", "PRODUCT", "Products at or below minimum stock", List.of(
                                Map.of("product_code", "DFS87", "name", "CHAIN LUPE", "available_qty", 1, "minimum_stock", 2)
                        )),
                        null
                )));

        var result = orchestrator.handle(convId, "Which items need reordering soon?", adminUser, () -> false);
        assertTrue(result.text().contains("DFS87"));
        assertNotNull(conversationService.getConversationSummary(convId, "admin"));
    }

    @Test
    void persistsMessageCitationsAndHandlesFeedback() {
        UUID convId = UUID.randomUUID();
        var citation = new Citation(
                UUID.randomUUID(), "WARRANTY_POLICY", "Warranty Policy", 1, "Returns", 2, "14 days return"
        );
        conversationService.saveAssistantMessage(convId, "14 days return [D1].", List.of(citation));
        verify(messageRepository).saveMessage(eq(convId), eq("ASSISTANT"), eq("14 days return [D1]."), eq(List.of(citation)));

        when(conversationRepository.exists(convId, "admin")).thenReturn(true);
        when(messageRepository.updateFeedback(convId, 10L, "admin", "UP")).thenReturn(1);
        conversationService.submitFeedback(convId, 10L, "admin", "UP");
        verify(messageRepository).updateFeedback(convId, 10L, "admin", "UP");

        when(messageRepository.updateFeedback(convId, 999L, "admin", "DOWN")).thenReturn(0);
        assertThrows(IllegalArgumentException.class, () -> conversationService.submitFeedback(convId, 999L, "admin", "DOWN"));
    }
}
