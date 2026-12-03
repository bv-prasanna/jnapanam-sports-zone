package com.jnapanam.sportszone.payment.controller;

import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.payment.service.PaymentService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

class PaymentControllerTest {
    private PaymentService service;
    private PaymentController controller;

    @BeforeEach
    void setUp() {
        service = mock(PaymentService.class);
        controller = new PaymentController(service);
    }

    @Test
    void createVerifyMineAndReceiptUseTheAuthenticatedCustomerId() {
        UUID userId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn(userId.toString());

        controller.create(authentication, "checkout-attempt-1", null);
        controller.verify(authentication, null);
        controller.mine(authentication);
        controller.receipt(authentication, paymentId);

        verify(service).create(userId, "checkout-attempt-1", null);
        verify(service).verify(userId, null);
        verify(service).mine(userId);
        verify(service).one(userId, paymentId);
        verifyNoMoreInteractions(service);
    }
}
