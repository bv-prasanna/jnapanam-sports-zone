package com.jnapanam.sportszone.payment.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jnapanam.sportszone.common.exception.BadRequestException;
import com.jnapanam.sportszone.payment.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

class PaymentWebhookControllerTest {
    private PaymentService service;
    private ObjectMapper json;
    private PaymentWebhookController controller;

    @BeforeEach
    void setUp() {
        service = mock(PaymentService.class);
        json = new ObjectMapper();
        controller = new PaymentWebhookController(service, json);
    }

    @Test
    void parsesPayloadAndForwardsProviderEventAndSignature() throws Exception {
        String body = "{\"id\":\"evt_123\",\"event\":\"payment.failed\"}";

        controller.razorpay("evt_123", "signed-payload", body);

        var payload = org.mockito.ArgumentCaptor.forClass(JsonNode.class);
        verify(service).webhook(eq("evt_123"), eq("signed-payload"), eq(body), payload.capture());
        assertEquals("evt_123", payload.getValue().path("id").asText());
        assertEquals("payment.failed", payload.getValue().path("event").asText());
    }

    @Test
    void rejectsMalformedJsonBeforeCallingPaymentService() {
        assertThrows(BadRequestException.class,
                () -> controller.razorpay("evt_bad", "signature", "{invalid"));
        verifyNoInteractions(service);
    }

    @Test
    void webhookEndpointReturnsNoContentAfterProcessing() throws Exception {
        ResponseStatus status = PaymentWebhookController.class.getDeclaredMethod(
                "razorpay", String.class, String.class, String.class).getAnnotation(ResponseStatus.class);
        assertNotNull(status);
        assertEquals(HttpStatus.NO_CONTENT, status.value());
    }
}
