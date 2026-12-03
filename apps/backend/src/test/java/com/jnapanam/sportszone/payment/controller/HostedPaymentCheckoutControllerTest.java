package com.jnapanam.sportszone.payment.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jnapanam.sportszone.common.exception.BadRequestException;
import com.jnapanam.sportszone.common.exception.NotFoundException;
import com.jnapanam.sportszone.payment.dto.PaymentResponse;
import com.jnapanam.sportszone.payment.dto.VerifyPaymentRequest;
import com.jnapanam.sportszone.payment.model.PaymentPurpose;
import com.jnapanam.sportszone.payment.model.PaymentStatus;
import com.jnapanam.sportszone.payment.service.PaymentService;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.core.Authentication;

class HostedPaymentCheckoutControllerTest {
    private JdbcTemplate jdbc;
    private PaymentService payments;
    private HostedPaymentCheckoutController controller;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        payments = mock(PaymentService.class);
        controller = new HostedPaymentCheckoutController(jdbc, payments, new ObjectMapper());
    }

    @Test
    void createsShortLivedOpaqueSessionOnlyForEligibleRazorpayOrders() {
        UUID userId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        when(payments.one(userId, paymentId)).thenReturn(order(paymentId, "RAZORPAY", PaymentStatus.CREATED));

        var result = controller.create(paymentId, authentication(userId));

        assertTrue(result.get("path").matches("/api/v1/public/payments/checkout/[A-Za-z0-9_-]{43}"));
        verify(jdbc).update(contains("INSERT INTO payment_checkout_sessions"), anyString(),
                eq(paymentId), eq(userId), any(java.sql.Timestamp.class));
    }

    @Test
    void refusesOrdersThatAreNotEligibleForHostedRazorpayCheckout() {
        UUID userId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        when(payments.one(userId, paymentId)).thenReturn(order(paymentId, "OTHER", PaymentStatus.CREATED));

        assertThrows(BadRequestException.class, () -> controller.create(paymentId, authentication(userId)));
        verifyNoInteractions(jdbc);
    }

    @Test
    void servesNoStoreHtmlWithSecureHeadersForAnActivePendingSession() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        String token = "A".repeat(43);
        stubSession(paymentId, userId);
        when(payments.one(userId, paymentId)).thenReturn(order(paymentId, "RAZORPAY", PaymentStatus.CREATED));

        var response = controller.page(token);

        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getHeaders().getCacheControl().contains("no-store"));
        assertEquals("no-referrer", response.getHeaders().getFirst("Referrer-Policy"));
        assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
        assertTrue(response.getBody().contains("Secure payment through Razorpay"));
        assertTrue(response.getBody().contains("rzp_test_checkout"));
        assertTrue(response.getBody().contains("Payment verification pending"));
        verify(payments).one(userId, paymentId);
    }

    @Test
    void refusesMalformedOrExpiredSessionTokens() {
        assertThrows(NotFoundException.class, () -> controller.page("not-a-session"));
        verifyNoInteractions(jdbc, payments);
    }

    @Test
    void verifiesHostedPaymentAndDeletesSessionOnlyAfterPaidStatus() {
        UUID userId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        String token = "B".repeat(43);
        stubSession(paymentId, userId);
        PaymentResponse paid = order(paymentId, "RAZORPAY", PaymentStatus.PAID);
        when(payments.verify(eq(userId), any(VerifyPaymentRequest.class))).thenReturn(paid);

        PaymentResponse result = controller.verify(token,
                new HostedPaymentCheckoutController.CheckoutVerification("pay_123", "signature"));

        assertEquals(PaymentStatus.PAID, result.status());
        verify(payments).verify(eq(userId), argThat(request ->
                request.paymentOrderId().equals(paymentId)
                        && request.providerPaymentId().equals("pay_123")
                        && request.signature().equals("signature")));
        verify(jdbc).update(contains("DELETE FROM payment_checkout_sessions"), anyString());
    }

    @Test
    void rejectsMissingVerificationFieldsWithoutCallingPaymentService() {
        UUID userId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        stubSession(paymentId, userId);

        assertThrows(BadRequestException.class, () -> controller.verify("C".repeat(43),
                new HostedPaymentCheckoutController.CheckoutVerification(" ", "signature")));
        verify(payments, never()).verify(any(), any());
    }

    private void stubSession(UUID paymentId, UUID userId) {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    ResultSetExtractor<?> extractor = invocation.getArgument(1);
                    ResultSet resultSet = mock(ResultSet.class);
                    when(resultSet.next()).thenReturn(true);
                    when(resultSet.getObject(1)).thenReturn(paymentId);
                    when(resultSet.getObject(2)).thenReturn(userId);
                    return extractor.extractData(resultSet);
                });
    }

    private static Authentication authentication(UUID userId) {
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn(userId.toString());
        return authentication;
    }

    private static PaymentResponse order(UUID id, String provider, PaymentStatus status) {
        return new PaymentResponse(id, PaymentPurpose.BOOKING, UUID.randomUUID(), "RCP-1",
                1000, 0, null, 0, 1000, "INR", provider, "order_123", null,
                status, "rzp_test_checkout", 0, null, null, null, Instant.now());
    }
}
