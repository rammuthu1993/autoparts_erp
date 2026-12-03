package com.autoparts.erp.tax.controller;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.common.exception.GlobalExceptionHandler;
import com.autoparts.erp.settings.repository.AdminSettingsRepository;
import com.autoparts.erp.tax.dto.TaxRateResponse;
import com.autoparts.erp.tax.model.TaxRate;
import com.autoparts.erp.tax.repository.TaxRateRepository;
import com.autoparts.erp.tax.service.TaxRateService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class TaxRateControllerTest {

    private static final UUID CURRENT_RATE_UUID = UUID.fromString("a1000000-0000-4000-8000-000000000001");

    @Mock
    private TaxRateService taxRateService;
    @Mock
    private AdminSettingsRepository adminSettingsRepository;
    @Mock
    private TaxRateRepository taxRateRepository;
    @Mock
    private AuditLogService auditLogService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TaxRateController controller = new TaxRateController(
            taxRateService,
            adminSettingsRepository,
            taxRateRepository,
            auditLogService
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    }

    @Test
    void getsConfiguredDefaultWithoutRequestParametersOrBody() throws Exception {
        when(adminSettingsRepository.getDefaultProductTaxRateUuid()).thenReturn(CURRENT_RATE_UUID);
        when(taxRateService.findByUuid(CURRENT_RATE_UUID)).thenReturn(currentRate());

        mockMvc.perform(get("/api/v1/tax-rates/default-product-gst"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.uuid").value(CURRENT_RATE_UUID.toString()))
            .andExpect(jsonPath("$.gstRate").value(0));
    }

    @Test
    void safelyInitializesMissingSettingFromCurrentZeroRate() throws Exception {
        when(adminSettingsRepository.getDefaultProductTaxRateUuid()).thenReturn(null);
        when(taxRateRepository.findCurrentByGstRate(BigDecimal.ZERO, LocalDate.now()))
            .thenReturn(Optional.of(currentTaxRate()));
        when(taxRateService.findByUuid(CURRENT_RATE_UUID)).thenReturn(currentRate());

        mockMvc.perform(get("/api/v1/tax-rates/default-product-gst"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.uuid").value(CURRENT_RATE_UUID.toString()));

        verify(adminSettingsRepository).updateDefaultProductTaxRateUuid(CURRENT_RATE_UUID);
    }

    @Test
    void returnsMeaningfulConflictWhenNoDefaultOrCurrentZeroRateExists() throws Exception {
        when(adminSettingsRepository.getDefaultProductTaxRateUuid()).thenReturn(null);
        when(taxRateRepository.findCurrentByGstRate(BigDecimal.ZERO, LocalDate.now()))
            .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/tax-rates/default-product-gst"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(
                "No current 0% GST rate is available to initialize the default product GST. Configure a current GST rate first."
            ));
    }

    @Test
    void updatesDefaultUsingUuidOnlyPutBody() throws Exception {
        when(taxRateService.findByUuid(CURRENT_RATE_UUID)).thenReturn(currentRate());
        when(adminSettingsRepository.getDefaultProductTaxRateUuid()).thenReturn(null);

        mockMvc.perform(put("/api/v1/tax-rates/default-product-gst")
                .contentType("application/json")
                .content("{\"taxRateUuid\":\"" + CURRENT_RATE_UUID + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.uuid").value(CURRENT_RATE_UUID.toString()));

        verify(adminSettingsRepository).updateDefaultProductTaxRateUuid(CURRENT_RATE_UUID);
    }

    @Test
    void rejectsMalformedUuidAndMissingUuidRequestBodies() throws Exception {
        mockMvc.perform(put("/api/v1/tax-rates/default-product-gst")
                .contentType("application/json")
                .content("{\"taxRateUuid\":\"not-a-uuid\"}"))
            .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/tax-rates/default-product-gst")
                .contentType("application/json")
                .content("{}"))
            .andExpect(status().isBadRequest());
    }

    private TaxRateResponse currentRate() {
        return new TaxRateResponse(
            CURRENT_RATE_UUID,
            "GST 0%",
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            LocalDate.now(),
            null,
            true,
            "CURRENT",
            null,
            null,
            null
        );
    }

    private TaxRate currentTaxRate() {
        return new TaxRate(
            1L,
            CURRENT_RATE_UUID,
            "GST 0%",
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            LocalDate.now(),
            null,
            true,
            null,
            null,
            null
        );
    }
}
