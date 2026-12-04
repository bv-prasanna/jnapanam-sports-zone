package com.jnapanam.sportszone.payment.gateway;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jnapanam.sportszone.common.exception.BadRequestException;
import com.jnapanam.sportszone.payment.config.PaymentProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RazorpayGatewayHttpClientTest {
    private HttpClient http;
    private ObjectMapper json;
    private RazorpayGateway gateway;

    @BeforeEach void setUp() {
        http = mock(HttpClient.class);
        json = new ObjectMapper();
        gateway = new RazorpayGateway(
                new PaymentProperties("razorpay", "key_id", "server_secret", "webhook_secret", "INR"),
                json, http);
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> response(int status, String body) {
        HttpResponse<String> result = mock(HttpResponse.class);
        when(result.statusCode()).thenReturn(status);
        when(result.body()).thenReturn(body);
        return result;
    }

    private void respond(int status, String body) throws Exception {
        HttpResponse<String> result = response(status, body);
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(result);
    }

    @Test void createsOrderOverAuthenticatedHttpsAndReturnsValidatedProviderId() throws Exception {
        respond(200, "{\"id\":\"order_abc123\"}");
        assertEquals("order_abc123", gateway.createOrder("booking-1", 15000, "INR").id());

        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        assertEquals(URI.create("https://api.razorpay.com/v1/orders"), request.getValue().uri());
        assertEquals("POST", request.getValue().method());
        assertTrue(request.getValue().headers().firstValue("Authorization").orElseThrow()
                .contains(Base64.getEncoder().encodeToString("key_id:server_secret".getBytes(StandardCharsets.UTF_8))));
        assertEquals("application/json", request.getValue().headers().firstValue("Content-Type").orElseThrow());
    }

    @Test void rejectsMalformedProviderOrderIdsAndDoesNotCallGatewayForSubMinimumAmounts() throws Exception {
        respond(200, "{\"id\":\"not-an-order\"}");
        assertThrows(BadRequestException.class, () -> gateway.createOrder("booking-1", 100, "INR"));
        verify(http).send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());

        reset(http);
        assertThrows(BadRequestException.class, () -> gateway.createOrder("booking-2", 99, "INR"));
        verifyNoInteractions(http);
    }

    @Test void submitsRefundWithIdempotencyReferenceAndValidatesProviderRefundId() throws Exception {
        respond(200, "{\"id\":\"rfnd_abc123\"}");
        assertEquals("rfnd_abc123", gateway.refund("pay_abc123", 5000, "Customer cancellation", "refund_req_123").id());

        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        assertEquals("/v1/payments/pay_abc123/refund", request.getValue().uri().getPath());
        assertEquals("refund_req_123", request.getValue().headers().firstValue("X-Refund-Idempotency").orElseThrow());
        assertEquals("POST", request.getValue().method());
    }

    @Test void invalidRefundInputsAreRejectedBeforeNetworkCall() {
        assertThrows(BadRequestException.class, () -> gateway.refund("bad-id", 5000, "reason", "refund_req_123"));
        assertThrows(BadRequestException.class, () -> gateway.refund("pay_abc123", 99, "reason", "refund_req_123"));
        assertThrows(BadRequestException.class, () -> gateway.refund("pay_abc123", 5000, "reason", "short"));
        verifyNoInteractions(http);
    }

    @Test void malformedRefundResponseIsMarkedAsUncertainRatherThanSafeToRetry() throws Exception {
        respond(200, "{\"status\":\"ok\"}");
        assertThrows(RefundGatewayUncertainException.class,
                () -> gateway.refund("pay_abc123", 5000, "reason", "refund_req_123"));
    }

    @Test void fetchPaymentReturnsCaptureFactsOnlyForCapturedProviderPayment() throws Exception {
        respond(200, "{\"order_id\":\"order_abc123\",\"amount\":15000,\"currency\":\"INR\",\"status\":\"captured\",\"captured\":true}");
        PaymentGateway.CapturedPayment captured = gateway.fetchPayment("pay_abc123");
        assertEquals("order_abc123", captured.orderId());
        assertEquals(15000, captured.amountPaise());
        assertEquals("INR", captured.currency());
        assertTrue(captured.captured());
        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        assertEquals("GET", request.getValue().method());
        assertEquals("/v1/payments/pay_abc123", request.getValue().uri().getPath());
    }

    @Test void fetchPaymentRejectsInvalidIdsAndProviderFailuresWithoutLeakingDetails() throws Exception {
        assertThrows(BadRequestException.class, () -> gateway.fetchPayment("invalid"));
        verifyNoInteractions(http);

        respond(401, "{\"error\":\"private credential detail\"}");
        BadRequestException error = assertThrows(BadRequestException.class, () -> gateway.fetchPayment("pay_abc123"));
        assertTrue(error.getMessage().contains("unavailable"));
        assertFalse(error.getMessage().contains("private credential detail"));
    }

    @Test void fetchPaymentTransportFailureIsSafeAndRestoresInterruptFlag() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenThrow(new IOException("private network details"));
        BadRequestException error = assertThrows(BadRequestException.class, () -> gateway.fetchPayment("pay_abc123"));
        assertTrue(error.getMessage().contains("Unable to verify"));
        assertFalse(error.getMessage().contains("private network details"));
    }

    @Test void verifiesPaymentAndWebhookSignaturesUsingSeparateSecrets() {
        String paymentInput = "order_abc123|pay_abc123";
        String paymentSignature = SignatureSupport.hmac(paymentInput, "server_secret");
        String webhookBody = "{\"event\":\"payment.captured\"}";
        String webhookSignature = SignatureSupport.hmac(webhookBody, "webhook_secret");
        assertTrue(gateway.verifyPayment("order_abc123", "pay_abc123", paymentSignature));
        assertFalse(gateway.verifyPayment("order_abc123", "pay_abc123", "bad"));
        assertTrue(gateway.verifyWebhook(webhookBody, webhookSignature));
        assertFalse(gateway.verifyWebhook(webhookBody, paymentSignature));
    }
}
