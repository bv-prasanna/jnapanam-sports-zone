package com.jnapanam.sportszone.pricing;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class VenueBillingControllerContractTest {
    @Test void adminControllerDelegatesPolicyAndProfileOperations() {
        VenueBillingService billing = mock(VenueBillingService.class);
        PaymentTaxSnapshotService tax = mock(PaymentTaxSnapshotService.class);
        VenueBillingAdminController controller = new VenueBillingAdminController(billing, tax);
        var request = new VenueBillingAdminController.PurposeTaxRequest(
                new BigDecimal("18"), true, "29", false);

        assertEquals(Map.of("status", "SAVED"), controller.purpose("BOOKING", request));
        verify(tax).configure("BOOKING", new BigDecimal("18"), true, "29", false);
        assertEquals(Map.of("status", "SAVED"), controller.treatments(
                new PaymentTaxSnapshotService.Treatments("REVIEW_REQUIRED", "PAYMENT_TENDER", false, false)));
        verify(tax).configureTreatments(any());
        assertEquals(Map.of("status", "SAVED"), controller.profile(
                new VenueBillingService.BillingProfile("Arena", null, "Bengaluru", "29", "9983", "Owner")));
        verify(billing).updateProfile(any());
        assertEquals(Map.of(), controller.profile());
        verify(billing).profile();
        PreAuthorize policy = VenueBillingAdminController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(policy);
        assertTrue(policy.value().contains("SUPER_ADMIN"));
        assertTrue(policy.value().contains("ADMIN"));
    }

    @Test void adminInvoiceAndCreditNoteEndpointsDelegateExactIdentifiers() {
        VenueBillingService billing = mock(VenueBillingService.class);
        VenueBillingAdminController controller = new VenueBillingAdminController(
                billing, mock(PaymentTaxSnapshotService.class));
        UUID payment = UUID.randomUUID(), refund = UUID.randomUUID();
        var details = new VenueBillingService.InvoiceDetails(null, "29", "Bengaluru", "CGST_SGST", "29");
        Map<String,Object> invoice = Map.of("documentNumber", "JNZ26-00000001");
        Map<String,Object> note = Map.of("documentNumber", "JNZ26-00000002");
        when(billing.issueInvoice(payment, details)).thenReturn(invoice);
        when(billing.issueCreditNote(refund)).thenReturn(note);

        assertSame(invoice, controller.issue(payment, details));
        assertSame(note, controller.creditNote(refund));
        verify(billing).issueInvoice(payment, details);
        verify(billing).issueCreditNote(refund);
    }

    @Test void receiptControllerDerivesIdentityAndAdminPrivilegeFromAuthentication() {
        VenueBillingService billing = mock(VenueBillingService.class);
        VenueBillingReceiptController controller = new VenueBillingReceiptController(billing);
        UUID userId = UUID.randomUUID(), paymentId = UUID.randomUUID();
        Authentication customer = mock(Authentication.class);
        when(customer.getName()).thenReturn(userId.toString());
        when(customer.getAuthorities()).thenReturn(List.<GrantedAuthority>of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        Map<String,Object> customerReceipt = Map.of("status", "PAID");
        when(billing.receipt(userId, paymentId, false)).thenReturn(customerReceipt);

        assertSame(customerReceipt, controller.receipt(customer, paymentId));
        verify(billing).receipt(userId, paymentId, false);

        Authentication admin = mock(Authentication.class);
        when(admin.getName()).thenReturn(userId.toString());
        when(admin.getAuthorities()).thenReturn(List.<GrantedAuthority>of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        controller.receipt(admin, paymentId);
        verify(billing).receipt(userId, paymentId, true);

        Authentication superAdmin = mock(Authentication.class);
        when(superAdmin.getName()).thenReturn(userId.toString());
        when(superAdmin.getAuthorities()).thenReturn(List.<GrantedAuthority>of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));
        controller.receipt(superAdmin, paymentId);
        verify(billing).receipt(userId, paymentId, true);
    }

    @Test void receiptControllerScopesInvoiceRequestToAuthenticatedCustomer() {
        VenueBillingService billing = mock(VenueBillingService.class);
        VenueBillingReceiptController controller = new VenueBillingReceiptController(billing);
        UUID userId = UUID.randomUUID(), paymentId = UUID.randomUUID();
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(userId.toString());
        Map<String,Object> response = Map.of("status", "ISSUED");
        when(billing.requestOwnInvoice(userId, paymentId)).thenReturn(response);

        assertSame(response, controller.requestInvoice(auth, paymentId));
        verify(billing).requestOwnInvoice(userId, paymentId);
    }

    @Test void customerBillingProfileReadsAndUpsertsOnlyAuthenticatedUser() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        CustomerBillingProfileController controller = new CustomerBillingProfileController(jdbc);
        UUID userId = UUID.randomUUID();
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(userId.toString());
        when(jdbc.queryForList(contains("from customer_billing_profiles"), any(Object[].class)))
                .thenReturn(List.of(Map.of("recipientAddress", "Bengaluru", "stateCode", "29")));

        assertEquals("29", controller.mine(auth).get("stateCode"));
        verify(jdbc).queryForList(contains("from customer_billing_profiles"), org.mockito.AdditionalMatchers.aryEq(new Object[]{userId}));

        var details = new CustomerBillingProfileController.Details(" Bengaluru ", "29", "29ABCDE1234F1Z5");
        assertEquals(Map.of("status", "SAVED"), controller.update(auth, details));
        verify(jdbc).update(contains("insert into customer_billing_profiles"),
                eq(userId), eq("Bengaluru"), eq("29"), eq("29ABCDE1234F1Z5"));
    }

    @Test void customerBillingProfileReturnsEmptyForMissingProfileAndNormalizesOptionalGstin() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        CustomerBillingProfileController controller = new CustomerBillingProfileController(jdbc);
        UUID userId = UUID.randomUUID();
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(userId.toString());
        when(jdbc.queryForList(contains("from customer_billing_profiles"), any(Object[].class)))
                .thenReturn(List.of());

        assertEquals(Map.of(), controller.mine(auth));
        var details = new CustomerBillingProfileController.Details("Address", "29", " ");
        controller.update(auth, details);
        verify(jdbc).update(contains("insert into customer_billing_profiles"),
                eq(userId), eq("Address"), eq("29"), isNull());
    }
}
