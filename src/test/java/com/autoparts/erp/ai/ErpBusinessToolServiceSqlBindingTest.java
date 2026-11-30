package com.autoparts.erp.ai;

import com.autoparts.erp.ai.business.BusinessOperation;
import com.autoparts.erp.ai.business.BusinessQueryPlan;
import com.autoparts.erp.ai.business.ErpBusinessToolService;
import com.autoparts.erp.ai.security.AiUserContext;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ErpBusinessToolServiceSqlBindingTest {

    @Test
    void salesSummaryExplicitlyTypesNullableDateParametersForPostgres() {
        NamedParameterJdbcTemplate readOnlyJdbc = mock(NamedParameterJdbcTemplate.class);
        NamedParameterJdbcTemplate authorizationJdbc = mock(NamedParameterJdbcTemplate.class);
        when(authorizationJdbc.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of(Map.of("code", "SALES.VIEW")));
        when(readOnlyJdbc.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());

        ErpBusinessToolService service = new ErpBusinessToolService(readOnlyJdbc, authorizationJdbc);
        service.execute(new BusinessQueryPlan(
                BusinessOperation.SALES_SUMMARY, "", null, null, "", 20
        ), new AiUserContext("admin", Set.of()));

        org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(readOnlyJdbc).queryForList(sql.capture(), any(MapSqlParameterSource.class));
        assertTrue(sql.getValue().contains("CAST(:fromDate AS date) IS NULL"));
        assertTrue(sql.getValue().contains("CAST(:toDate AS date) IS NULL"));
    }

    @Test
    void purchasePaymentSummaryExplicitlyTypesNullablePaymentMethodParameter() {
        NamedParameterJdbcTemplate readOnlyJdbc = mock(NamedParameterJdbcTemplate.class);
        NamedParameterJdbcTemplate authorizationJdbc = mock(NamedParameterJdbcTemplate.class);
        when(authorizationJdbc.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of(Map.of("code", "PURCHASES.PAYMENT_VIEW")));
        when(readOnlyJdbc.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());

        ErpBusinessToolService service = new ErpBusinessToolService(readOnlyJdbc, authorizationJdbc);
        service.execute(new BusinessQueryPlan(
                BusinessOperation.PURCHASE_PAYMENT_SUMMARY, "", null, null, "", 20
        ), new AiUserContext("admin", Set.of()));

        org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(readOnlyJdbc).queryForList(sql.capture(), any(MapSqlParameterSource.class));
        assertTrue(sql.getValue().contains("CAST(:paymentMethod AS varchar) IS NULL"));
        assertTrue(sql.getValue().contains("CAST(:fromDate AS date) IS NULL"));
        assertTrue(sql.getValue().contains("CAST(:toDate AS date) IS NULL"));
    }
}
