package com.jnapanam.sportszone.payment.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.payment.service.PaymentService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

class AdminPaymentControllerTest {
    private PaymentService service;
    private AdminPaymentController controller;

    @BeforeEach
    void setUp() {
        service = mock(PaymentService.class);
        controller = new AdminPaymentController(service);
    }

    @Test
    void listsPaymentsAndRefundsAndDelegatesRefundAndVoidActions() {
        UUID paymentId = UUID.randomUUID();

        controller.all();
        controller.refunds(paymentId);
        controller.refund(paymentId, null);
        controller.voidPayment(paymentId, null);

        verify(service).all();
        verify(service).refunds(paymentId);
        verify(service).refund(paymentId, null);
        verify(service).voidPayment(paymentId, null);
        verifyNoMoreInteractions(service);
    }

    @Test
    void paymentAdministrationAndVoidActionHaveExplicitRolePolicies() throws Exception {
        PreAuthorize classPolicy = AdminPaymentController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(classPolicy);
        assertEquals("hasAnyRole('SUPER_ADMIN','ADMIN')", classPolicy.value());

        PreAuthorize voidPolicy = AdminPaymentController.class.getDeclaredMethod(
                "voidPayment", UUID.class,
                com.jnapanam.sportszone.payment.dto.VoidPaymentRequest.class)
                .getAnnotation(PreAuthorize.class);
        assertNotNull(voidPolicy);
        assertEquals("hasRole('SUPER_ADMIN')", voidPolicy.value());
    }
}
