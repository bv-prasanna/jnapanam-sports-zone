package com.jnapanam.sportszone.commerce.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.commerce.service.CommerceAdminService;
import com.jnapanam.sportszone.commerce.service.ShopCounterService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;

class ShopCounterControllerTest {
    private ShopCounterService service;
    private CommerceAdminService commerce;
    private ShopCounterController controller;

    @BeforeEach
    void setUp() {
        service = mock(ShopCounterService.class);
        commerce = mock(CommerceAdminService.class);
        controller = new ShopCounterController(service, commerce);
    }

    @Test
    void readEndpointsDelegateToTheCorrectServices() {
        UUID orderId = UUID.randomUUID();
        UUID saleId = UUID.randomUUID();

        controller.orders();
        controller.products();
        controller.sales();
        controller.orderItems(orderId);
        controller.saleItems(saleId);
        controller.returns();

        verify(commerce).orders();
        verify(commerce).products();
        verify(service).sales();
        verify(service).orderItems(orderId);
        verify(service).saleItems(saleId);
        verify(service).returns();
        verifyNoMoreInteractions(service, commerce);
    }

    @Test
    void salesPaymentsFulfilmentAndReturnActionsUseTheAuthenticatedActor() {
        UUID actorId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn(actorId.toString());

        controller.sale(authentication, null);
        controller.collect(authentication, orderId, null);
        controller.fulfil(authentication, orderId);
        controller.createReturn(authentication, null);
        controller.approve(authentication, returnId);
        controller.reject(authentication, returnId);
        controller.complete(authentication, returnId);

        verify(service).sale(actorId, null);
        verify(service).collectOrderPayment(actorId, orderId, null);
        verify(service).fulfil(actorId, orderId);
        verify(service).createReturn(actorId, null);
        verify(service).approveRefund(actorId, returnId);
        verify(service).rejectRefund(actorId, returnId);
        verify(service).completeRefund(actorId, returnId);
    }

    @Test
    void counterAccessAndRefundApprovalRolesAreRestricted() throws Exception {
        PreAuthorize policy = ShopCounterController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(policy);
        assertEquals("hasAnyRole('SUPER_ADMIN','ADMIN','SHOP_KEEPER')", policy.value());

        for (String method : new String[] {"approve", "reject", "complete"}) {
            PreAuthorize methodPolicy = ShopCounterController.class.getDeclaredMethod(
                    method, Authentication.class, UUID.class).getAnnotation(PreAuthorize.class);
            assertNotNull(methodPolicy);
            assertEquals("hasAnyRole('SUPER_ADMIN','ADMIN')", methodPolicy.value());
        }
    }
}
