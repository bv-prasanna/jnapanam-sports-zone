package com.jnapanam.sportszone.commerce.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.commerce.dto.CommerceDtos.CancelRequest;
import com.jnapanam.sportszone.commerce.service.CommerceService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;

class CommerceControllerTest {
    private CommerceService service;
    private CommerceController controller;

    @BeforeEach
    void setUp() {
        service = mock(CommerceService.class);
        controller = new CommerceController(service);
    }

    @Test
    void publicCatalogueEndpointsDelegateToCommerceService() {
        UUID productId = UUID.randomUUID();

        controller.settings();
        controller.categories();
        controller.products("SPORTS");
        controller.product(productId);

        verify(service).settings();
        verify(service).categories();
        verify(service).products("SPORTS");
        verify(service).product(productId);
        verifyNoMoreInteractions(service);
    }

    @Test
    void authenticatedCustomerEndpointsUseTheAuthenticatedUserId() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Authentication authentication = authenticated(userId);

        controller.cart(authentication);
        controller.loyaltyQuote(authentication);
        controller.put(authentication, null);
        controller.remove(authentication, variantId);
        var checkout = controller.checkout(authentication, null);
        controller.orders(authentication);
        controller.cancel(authentication, orderId, new CancelRequest("Customer requested cancellation"));

        assertEquals(HttpStatus.CREATED, checkout.getStatusCode());
        verify(service).cart(userId);
        verify(service).loyaltyQuote(userId);
        verify(service).putCart(userId, null);
        verify(service).removeCart(userId, variantId);
        verify(service).checkout(userId, null);
        verify(service).orders(userId);
        verify(service).cancel(userId, orderId, "Customer requested cancellation");
        verifyNoMoreInteractions(service);
    }

    @Test
    void cartAndCheckoutRejectMissingOrUnauthenticatedPrincipals() {
        assertThrows(AccessDeniedException.class, () -> controller.cart(null));
        Authentication authentication = mock(Authentication.class);
        when(authentication.isAuthenticated()).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> controller.orders(authentication));
        verifyNoInteractions(service);
    }

    private static Authentication authenticated(UUID userId) {
        Authentication authentication = mock(Authentication.class);
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getName()).thenReturn(userId.toString());
        return authentication;
    }
}
