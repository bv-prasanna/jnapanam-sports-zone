package com.jnapanam.sportszone.pricing;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.common.exception.BadRequestException;
import com.jnapanam.sportszone.common.exception.ConflictException;
import com.jnapanam.sportszone.common.exception.NotFoundException;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class VenuePricingServiceValidationTest {
    private JdbcTemplate jdbc;
    private VenuePricingService service;

    @BeforeEach void setUp() {
        jdbc = mock(JdbcTemplate.class);
        service = new VenuePricingService(jdbc);
    }

    private VenuePricingService.PriceRuleInput price(
            VenuePriceCalculator.Scope scope, String target, VenuePriceCalculator.Adjustment adjustment,
            BigDecimal value, LocalDate from, LocalDate to, LocalTime start, LocalTime end) {
        return new VenuePricingService.PriceRuleInput("Peak price", scope, target, adjustment, value,
                10, from, to, start, end, Set.of(DayOfWeek.MONDAY));
    }

    private VenuePricingService.TaxRuleInput tax(
            VenuePriceCalculator.Scope scope, String target, BigDecimal rate, LocalDate from, LocalDate to) {
        return new VenuePricingService.TaxRuleInput("GST", scope, target, rate, false, from, to);
    }

    @Test void siteRulesCannotCarryTargetsAndTargetedRulesRequireValidTargets() {
        assertThrows(BadRequestException.class, () -> service.savePrice(null, price(
                VenuePriceCalculator.Scope.SITE, "court-1", VenuePriceCalculator.Adjustment.ADD_AMOUNT,
                BigDecimal.TEN, null, null, null, null)));
        assertThrows(BadRequestException.class, () -> service.savePrice(null, price(
                VenuePriceCalculator.Scope.FACILITY, null, VenuePriceCalculator.Adjustment.ADD_AMOUNT,
                BigDecimal.TEN, null, null, null, null)));
        assertThrows(BadRequestException.class, () -> service.savePrice(null, price(
                VenuePriceCalculator.Scope.FACILITY, "x".repeat(81), VenuePriceCalculator.Adjustment.ADD_AMOUNT,
                BigDecimal.TEN, null, null, null, null)));
        verifyNoInteractions(jdbc);
    }

    @Test void targetedRuleMustReferenceAnExistingSportFacilityOrSlot() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("NO_SUCH_FACILITY"))).thenReturn(false);
        assertThrows(BadRequestException.class, () -> service.savePrice(null, price(
                VenuePriceCalculator.Scope.FACILITY, "NO_SUCH_FACILITY",
                VenuePriceCalculator.Adjustment.ADD_AMOUNT, BigDecimal.TEN, null, null, null, null)));
        verify(jdbc).queryForObject(anyString(), eq(Boolean.class), eq("NO_SUCH_FACILITY"));
    }

    @Test void rejectsInvalidPriceDateTimeAndPercentageRanges() {
        assertThrows(BadRequestException.class, () -> service.savePrice(null, price(
                VenuePriceCalculator.Scope.SITE, null, VenuePriceCalculator.Adjustment.ADD_AMOUNT,
                BigDecimal.TEN, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9), null, null)));
        assertThrows(BadRequestException.class, () -> service.savePrice(null, price(
                VenuePriceCalculator.Scope.SITE, null, VenuePriceCalculator.Adjustment.ADD_AMOUNT,
                BigDecimal.TEN, null, null, LocalTime.of(10, 0), LocalTime.of(10, 0))));
        assertThrows(BadRequestException.class, () -> service.savePrice(null, price(
                VenuePriceCalculator.Scope.SITE, null, VenuePriceCalculator.Adjustment.DISCOUNT_PERCENT,
                new BigDecimal("100.01"), null, null, null, null)));
        assertThrows(BadRequestException.class, () -> service.savePrice(null, price(
                VenuePriceCalculator.Scope.SITE, null, VenuePriceCalculator.Adjustment.FIXED_PRICE,
                new BigDecimal("-1"), null, null, null, null)));
        verifyNoInteractions(jdbc);
    }

    @Test void rejectsInvalidTaxDateRangeAndRate() {
        assertThrows(BadRequestException.class, () -> service.saveTax(null, tax(
                VenuePriceCalculator.Scope.SITE, null, new BigDecimal("100.01"),
                null, null)));
        assertThrows(BadRequestException.class, () -> service.saveTax(null, tax(
                VenuePriceCalculator.Scope.SITE, null, new BigDecimal("18"),
                LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9))));
        verifyNoInteractions(jdbc);
    }

    @Test void overlappingActiveTaxRuleIsRejectedButDisjointRangesCanBeSaved() {
        UUID existingId = UUID.randomUUID();
        when(jdbc.queryForList(contains("from venue_tax_rules"), org.mockito.AdditionalMatchers.aryEq(new Object[]{"SITE", null}))).thenReturn(List.of(Map.of(
                "id", existingId.toString(),
                "effective_from", Date.valueOf("2026-12-01"),
                "effective_to", Date.valueOf("2026-12-31"))));
        assertThrows(ConflictException.class, () -> service.saveTax(null, tax(
                VenuePriceCalculator.Scope.SITE, null, new BigDecimal("18"),
                LocalDate.of(2026, 12, 15), LocalDate.of(2027, 1, 15))));

        when(jdbc.queryForList(contains("from venue_tax_rules"), org.mockito.AdditionalMatchers.aryEq(new Object[]{"SITE", null}))).thenReturn(List.of());
        assertDoesNotThrow(() -> service.saveTax(null, tax(
                VenuePriceCalculator.Scope.SITE, null, new BigDecimal("18"),
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 31))));
    }

    @Test void updatingMissingPriceOrTaxRuleReturnsNotFound() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        UUID missing = UUID.randomUUID();
        assertThrows(NotFoundException.class, () -> service.savePrice(missing, price(
                VenuePriceCalculator.Scope.SITE, null, VenuePriceCalculator.Adjustment.ADD_AMOUNT,
                BigDecimal.ONE, null, null, null, null)));
        when(jdbc.queryForList(contains("from venue_tax_rules"), org.mockito.AdditionalMatchers.aryEq(new Object[]{"SITE", null}))).thenReturn(List.of());
        assertThrows(NotFoundException.class, () -> service.saveTax(missing, tax(
                VenuePriceCalculator.Scope.SITE, null, new BigDecimal("18"), null, null)));
    }

    @Test void deactivationOnlyAllowsKnownRuleTablesAndExistingRules() {
        assertThrows(BadRequestException.class, () -> service.deactivate("venue_price_rules; drop table users", UUID.randomUUID()));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        assertThrows(NotFoundException.class, () -> service.deactivate("venue_price_rules", UUID.randomUUID()));
        assertThrows(NotFoundException.class, () -> service.deactivate("venue_tax_rules", UUID.randomUUID()));
    }

    @Test void priceAndTaxListsAreReadFromConfiguredRuleTables() {
        when(jdbc.queryForList(contains("from venue_price_rules"))).thenReturn(List.of(Map.of("id", "price-1")));
        when(jdbc.queryForList(contains("from venue_tax_rules"))).thenReturn(List.of(Map.of("id", "tax-1")));
        assertEquals("price-1", service.prices().get(0).get("id"));
        assertEquals("tax-1", service.taxes().get(0).get("id"));
    }
}
