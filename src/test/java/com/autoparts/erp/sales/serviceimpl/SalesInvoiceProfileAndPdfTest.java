package com.autoparts.erp.sales.serviceimpl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.auth.service.PermissionService;
import com.autoparts.erp.cashregister.service.CashRegisterService;
import com.autoparts.erp.customer.repository.CustomerRepository;
import com.autoparts.erp.dailyclosing.repository.DailyClosingRepository;
import com.autoparts.erp.inventory.service.InventoryService;
import com.autoparts.erp.sales.dto.SalesProductResponse;
import com.autoparts.erp.sales.dto.SalesResponse;
import com.autoparts.erp.sales.enums.SalesPaymentStatus;
import com.autoparts.erp.sales.enums.SalesReturnStatus;
import com.autoparts.erp.sales.enums.SalesStatus;
import com.autoparts.erp.sales.enums.SupplyType;
import com.autoparts.erp.sales.model.Sales;
import com.autoparts.erp.sales.model.SalesProduct;
import com.autoparts.erp.sales.repository.SalesCancellationRepository;
import com.autoparts.erp.sales.repository.SalesRepository;
import com.autoparts.erp.sales.repository.SalesReturnRepository;
import com.autoparts.erp.settings.dto.BusinessProfileSettingsDto;
import com.autoparts.erp.settings.dto.InvoiceSettingsDto;
import com.autoparts.erp.settings.repository.AdminSettingsRepository;
import com.autoparts.erp.tax.repository.ProductTaxMappingRepository;
import com.autoparts.erp.tax.repository.TaxRateRepository;

@ExtendWith(MockitoExtension.class)
class SalesInvoiceProfileAndPdfTest {

    @Mock private SalesRepository salesRepository;
    @Mock private InventoryService inventoryService;
    @Mock private ProductTaxMappingRepository productTaxMappingRepository;
    @Mock private TaxRateRepository taxRateRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private CashRegisterService cashRegisterService;
    @Mock private AuditLogService auditLogService;
    @Mock private SalesReturnRepository salesReturnRepository;
    @Mock private SalesCancellationRepository salesCancellationRepository;
    @Mock private DailyClosingRepository dailyClosingRepository;
    @Mock private CurrentUserService currentUserService;
    @Mock private PermissionService permissionService;
    @Mock private AdminSettingsRepository adminSettingsRepository;

    private SalesServiceImpl service;
    private SalesInvoicePdfService pdfService;

    @BeforeEach
    void setUp() {
        service = new SalesServiceImpl(
            salesRepository,
            inventoryService,
            productTaxMappingRepository,
            taxRateRepository,
            customerRepository,
            cashRegisterService,
            auditLogService,
            salesReturnRepository,
            salesCancellationRepository,
            dailyClosingRepository,
            currentUserService,
            permissionService
        );
        service.setAdminSettingsRepository(adminSettingsRepository);
        pdfService = new SalesInvoicePdfService();

        lenient().when(salesRepository.findPaymentsBySaleId(anyLong())).thenReturn(List.of());
        lenient().when(salesReturnRepository.findReturnsBySaleId(anyLong())).thenReturn(List.of());
        lenient().when(adminSettingsRepository.getInvoiceSettings()).thenReturn(
            new InvoiceSettingsDto(
                UUID.randomUUID(), "INV-", 6, "ANNUAL_FY", "A4", 2, true, true,
                "1. Goods once sold cannot be returned without bill.\n2. Subject to Chennai jurisdiction.",
                "Thank you for your business!", Instant.now()
            )
        );
    }

    private Sales sampleSale(Long id, UUID uuid, SalesStatus status, BigDecimal totalTax) {
        return new Sales(
            id, uuid, "INV-2026-0001", 10L, "ABC Motors", "9876543210",
            LocalDate.of(2026, 12, 3),
            new BigDecimal("1000.00"), BigDecimal.ZERO, new BigDecimal("1000.00"),
            totalTax.divide(BigDecimal.valueOf(2)), totalTax.divide(BigDecimal.valueOf(2)),
            BigDecimal.ZERO, totalTax, new BigDecimal("1000.00").add(totalTax),
            BigDecimal.ZERO, new BigDecimal("1000.00").add(totalTax),
            status, SalesPaymentStatus.UNPAID, "Deliver before 5 PM",
            OffsetDateTime.now(), OffsetDateTime.now()
        );
    }

    private List<SalesProduct> sampleProducts(Long saleId, int count) {
        List<SalesProduct> list = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            list.add(new SalesProduct(
                (long) i, UUID.randomUUID(), saleId, (long) (100 + i), UUID.randomUUID(),
                "BP-" + String.format("%04d", i),
                "Brake Pad Heavy Duty Set #" + i + " for Commercial Axle Assembly",
                BigDecimal.ONE, "PCS", new BigDecimal("1000.00"), BigDecimal.ZERO,
                new BigDecimal("1000.00"), "87083000", new BigDecimal("18.00"),
                new BigDecimal("9.00"), new BigDecimal("9.00"), BigDecimal.ZERO,
                new BigDecimal("90.00"), new BigDecimal("90.00"), BigDecimal.ZERO,
                new BigDecimal("180.00"), new BigDecimal("1180.00"), null
            ));
        }
        return list;
    }

    private BusinessProfileSettingsDto completeProfile(String legalName, String gstin) {
        return new BusinessProfileSettingsDto(
            UUID.randomUUID(), "Muthu Auto Spares", legalName, gstin, "AABCU9603R",
            "45 Mount Road, Guindy", "45 Mount Road, Guindy", "Chennai", "Tamil Nadu",
            "33", "600032", "044-22345678", "billing@muthuautospares.in",
            null, "INR", "Asia/Kolkata", Instant.now()
        );
    }

    @Test
    void completedInvoiceUsesPersistedSellerSnapshotRatherThanMutatedLiveProfile() {
        UUID saleUuid = UUID.randomUUID();
        Sales sale = sampleSale(1L, saleUuid, SalesStatus.COMPLETED, new BigDecimal("180.00"));
        SalesResponse.SellerProfileSnapshot snapshot = new SalesResponse.SellerProfileSnapshot(
            "Muthu Auto Spares", "Muthu Auto Spares Pvt Ltd", "33AABCU9603R1ZM",
            "AABCU9603R", "45 Mount Road, Guindy", "45 Mount Road", "Chennai",
            "Tamil Nadu", "33", "600032", "044-22345678", "billing@muthuautospares.in",
            null, "SNAPSHOT", OffsetDateTime.now()
        );

        when(salesRepository.findByUuid(saleUuid)).thenReturn(Optional.of(sale));
        when(salesRepository.findProductsBySaleIds(List.of(1L))).thenReturn(Map.of(1L, sampleProducts(1L, 1)));
        when(salesRepository.findSellerSnapshot(1L)).thenReturn(Optional.of(snapshot));
        lenient().when(adminSettingsRepository.getBusinessProfile()).thenReturn(
            completeProfile("Changed Legal Name Later", "29AABCU9603R1ZP")
        );

        SalesResponse response = service.findByUuid(saleUuid);

        assertNotNull(response.sellerProfile());
        assertEquals("SNAPSHOT", response.sellerProfile().source());
        assertEquals("Muthu Auto Spares Pvt Ltd", response.sellerProfile().legalName());
        assertEquals("33AABCU9603R1ZM", response.sellerProfile().gstin());
        assertNotNull(response.invoiceValidation());
        assertTrue(response.invoiceValidation().sellerProfileComplete());
        assertTrue(response.invoiceValidation().gstTaxInvoiceEligible());
        assertEquals("TAX INVOICE", response.invoiceValidation().documentTitle());
        assertTrue(response.invoiceValidation().missingSellerFields().isEmpty());
    }

    @Test
    void draftInvoiceUsesLiveProfileAndMarksAsProForma() {
        UUID saleUuid = UUID.randomUUID();
        Sales draft = sampleSale(2L, saleUuid, SalesStatus.DRAFT, new BigDecimal("180.00"));
        when(salesRepository.findByUuid(saleUuid)).thenReturn(Optional.of(draft));
        when(salesRepository.findProductsBySaleIds(List.of(2L))).thenReturn(Map.of(2L, sampleProducts(2L, 1)));
        when(adminSettingsRepository.getBusinessProfile()).thenReturn(
            completeProfile("Muthu Auto Spares Pvt Ltd", "33AABCU9603R1ZM")
        );

        SalesResponse response = service.findByUuid(saleUuid);

        assertNotNull(response.sellerProfile());
        assertEquals("LIVE", response.sellerProfile().source());
        assertEquals("PRO FORMA / DRAFT INVOICE", response.invoiceValidation().documentTitle());
        assertTrue(response.invoiceValidation().sellerProfileComplete());
        verify(salesRepository, never()).findSellerSnapshot(2L);
    }

    @Test
    void legacyCompletedInvoiceWithoutSnapshotFallsBackToLiveProfile() {
        UUID saleUuid = UUID.randomUUID();
        Sales sale = sampleSale(3L, saleUuid, SalesStatus.COMPLETED, new BigDecimal("180.00"));
        when(salesRepository.findByUuid(saleUuid)).thenReturn(Optional.of(sale));
        when(salesRepository.findProductsBySaleIds(List.of(3L))).thenReturn(Map.of(3L, sampleProducts(3L, 1)));
        when(salesRepository.findSellerSnapshot(3L)).thenReturn(Optional.empty());
        when(adminSettingsRepository.getBusinessProfile()).thenReturn(
            completeProfile("Muthu Auto Spares Pvt Ltd", "33AABCU9603R1ZM")
        );

        SalesResponse response = service.findByUuid(saleUuid);

        assertEquals("LIVE_FALLBACK", response.sellerProfile().source());
        assertEquals("TAX INVOICE", response.invoiceValidation().documentTitle());
    }

    @Test
    void incompleteSellerProfileReportsMissingFieldsAndBlocksGstTaxInvoiceEligibility() {
        UUID saleUuid = UUID.randomUUID();
        Sales sale = sampleSale(4L, saleUuid, SalesStatus.COMPLETED, new BigDecimal("180.00"));
        BusinessProfileSettingsDto incomplete = new BusinessProfileSettingsDto(
            UUID.randomUUID(), "Muthu Auto Spares", "", "", "",
            "", "", "Chennai", "", "", "", "", "", null, "INR", "Asia/Kolkata", Instant.now()
        );
        when(salesRepository.findByUuid(saleUuid)).thenReturn(Optional.of(sale));
        when(salesRepository.findProductsBySaleIds(List.of(4L))).thenReturn(Map.of(4L, sampleProducts(4L, 1)));
        when(salesRepository.findSellerSnapshot(4L)).thenReturn(Optional.empty());
        when(adminSettingsRepository.getBusinessProfile()).thenReturn(incomplete);

        SalesResponse response = service.findByUuid(saleUuid);

        assertFalse(response.invoiceValidation().sellerProfileComplete());
        assertFalse(response.invoiceValidation().gstTaxInvoiceEligible());
        assertTrue(response.invoiceValidation().missingSellerFields().contains("Seller GSTIN"));
        assertTrue(response.invoiceValidation().missingSellerFields().contains("Registered address"));
        assertTrue(response.invoiceValidation().missingSellerFields().contains("State"));
        assertTrue(response.invoiceValidation().missingSellerFields().contains("State code"));
    }

    @Test
    void generatesMultiPageSelectableTextPdfFor1_10_50_100_And_200Lines() throws Exception {
        int[] lineCounts = {1, 10, 50, 100, 200};
        int previousPages = 0;

        for (int count : lineCounts) {
            SalesResponse sale = buildPdfSalesResponse(count);
            byte[] pdfBytes = pdfService.generateInvoicePdf(sale);
            assertNotNull(pdfBytes);
            assertTrue(pdfBytes.length > 1000, "PDF should be non-empty for " + count + " lines");

            try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
                int pages = doc.getNumberOfPages();
                if (count == 1) {
                    assertEquals(1, pages, "1 line item should fit on 1 page");
                } else if (count >= 50) {
                    assertTrue(pages >= 2, count + " line items should span multiple pages");
                    assertTrue(pages >= previousPages, "Page count should grow with more items");
                }
                previousPages = pages;

                String text = new PDFTextStripper().getText(doc);
                assertTrue(text.contains("Muthu Auto Spares"), "PDF should contain seller name");
                assertTrue(text.contains("33AABCU9603R1ZM"), "PDF should contain seller GSTIN");
                assertTrue(text.contains("INV-2026-0001"), "PDF should contain invoice number");
                assertTrue(text.contains("Part No."), "PDF should contain Part No. column header");
                assertFalse(text.contains("87083000"), "PDF should not contain HSN code");
                assertTrue(text.contains("PN-0001"), "PDF should contain first partNo");
                assertTrue(text.contains("BP-0001"), "PDF should contain first product");
                assertTrue(text.contains("BP-" + String.format("%04d", count)), "PDF should contain last product");
                assertTrue(text.contains("Page " + pages + " of " + pages), "PDF should stamp Page X of N footer");
            }
        }
    }

    @Test
    void paginatesOversizedProductDescriptionsAndLongInvoiceFooterContent() throws Exception {
        String longDescription = "Brake assembly specification ".repeat(180);
        String longTerms = "Warranty and return conditions apply as stated in the signed purchase agreement. ".repeat(180);
        String longNotes = "Customer delivery and installation instructions. ".repeat(80);
        SalesResponse sale = buildPdfSalesResponse(1, longDescription, longNotes, longTerms);

        byte[] pdfBytes = pdfService.generateInvoicePdf(sale);
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            assertTrue(doc.getNumberOfPages() >= 3, "Oversized item and footer content should continue onto additional pages");
            String text = new PDFTextStripper().getText(doc);
            assertTrue(text.contains("Brake assembly specification"));
            assertTrue(text.contains("Warranty and return conditions"));
            assertTrue(text.contains("Customer delivery and installation instructions"));
            assertTrue(text.contains("Authorized Signatory"));
            assertTrue(text.contains("Page " + doc.getNumberOfPages() + " of " + doc.getNumberOfPages()));
        }
    }

    private SalesResponse buildPdfSalesResponse(int count) {
        return buildPdfSalesResponse(count,
            null,
            "Deliver before 5 PM",
            "1. Goods once sold cannot be returned without bill.");
    }

    private SalesResponse buildPdfSalesResponse(int count, String description, String notes, String terms) {
        List<SalesProductResponse> products = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            products.add(new SalesProductResponse(
                UUID.randomUUID(), UUID.randomUUID(),
                "BP-" + String.format("%04d", i),
                "PN-" + String.format("%04d", i),
                description != null ? description : "Brake Pad Heavy Duty Set #" + i + " for Commercial Axle Assembly",
                BigDecimal.ONE, "PCS", new BigDecimal("1000.00"), BigDecimal.ZERO,
                new BigDecimal("1000.00"), "87083000", new BigDecimal("18.00"),
                new BigDecimal("9.00"), new BigDecimal("9.00"), BigDecimal.ZERO,
                new BigDecimal("90.00"), new BigDecimal("90.00"), BigDecimal.ZERO,
                new BigDecimal("180.00"), new BigDecimal("1180.00")
            ));
        }
        BigDecimal subtotal = BigDecimal.valueOf(1000L * count);
        BigDecimal tax = BigDecimal.valueOf(180L * count);
        BigDecimal halfTax = BigDecimal.valueOf(90L * count);
        BigDecimal grandTotal = subtotal.add(tax);

        return new SalesResponse(
            UUID.randomUUID(), "INV-2026-0001", UUID.randomUUID(), "ABC Motors",
            "9876543210", "33AABCU9603R1ZM", SupplyType.INTRA_STATE, "Tamil Nadu",
            "12 Anna Salai, Chennai", "12 Anna Salai, Chennai", "PO-88", "Immediate",
            LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 3),
            subtotal, BigDecimal.ZERO, subtotal, halfTax, halfTax, BigDecimal.ZERO,
            tax, grandTotal, BigDecimal.ZERO, BigDecimal.ZERO, grandTotal,
            SalesStatus.COMPLETED, SalesPaymentStatus.UNPAID, SalesReturnStatus.NO_RETURNS,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            notes, null, products, List.of(),
            OffsetDateTime.now(), OffsetDateTime.now(),
            new SalesResponse.SellerProfileSnapshot(
                "Muthu Auto Spares", "Muthu Auto Spares Pvt Ltd", "33AABCU9603R1ZM",
                "AABCU9603R", "45 Mount Road, Guindy", "45 Mount Road", "Chennai",
                "Tamil Nadu", "33", "600032", "044-22345678", "billing@muthuautospares.in",
                null, "SNAPSHOT", OffsetDateTime.now()
            ),
            new SalesResponse.InvoiceDocumentSettings(
                "A4", 2, true, true,
                terms,
                "Thank you for your business!"
            ),
            new SalesResponse.InvoiceValidationStatus(true, true, "TAX INVOICE", List.of())
        );
    }
}
