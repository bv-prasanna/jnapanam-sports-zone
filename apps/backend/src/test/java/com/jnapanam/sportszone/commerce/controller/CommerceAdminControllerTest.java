package com.jnapanam.sportszone.commerce.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.commerce.dto.CommerceDtos.StatusRequest;
import com.jnapanam.sportszone.commerce.service.CommerceAdminService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;

class CommerceAdminControllerTest {
    private CommerceAdminService service;
    private CommerceAdminController controller;

    @BeforeEach
    void setUp() {
        service = mock(CommerceAdminService.class);
        controller = new CommerceAdminController(service);
    }

    @Test
    void readEndpointsDelegateToCommerceAdminService() {
        controller.settings();
        controller.categories();
        controller.products();
        controller.orders();

        verify(service).settings();
        verify(service).categories();
        verify(service).products();
        verify(service).orders();
        verifyNoMoreInteractions(service);
    }

    @Test
    void settingsAndCatalogueMutationsDelegateAndReturnExpectedHttpStatuses() {
        UUID categoryId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        when(service.category(null)).thenReturn(categoryId);
        when(service.product(null)).thenReturn(productId);
        when(service.variant(productId, null)).thenReturn(variantId);

        assertEquals(HttpStatus.NO_CONTENT, controller.settings(null).getStatusCode());
        var createdCategory = controller.category(null);
        assertEquals(categoryId, createdCategory.getBody().get("id"));
        assertEquals(HttpStatus.CREATED, createdCategory.getStatusCode());
        assertEquals(HttpStatus.NO_CONTENT, controller.category(categoryId, null).getStatusCode());
        var createdProduct = controller.product(null);
        assertEquals(productId, createdProduct.getBody().get("id"));
        assertEquals(HttpStatus.CREATED, createdProduct.getStatusCode());
        assertEquals(HttpStatus.NO_CONTENT, controller.product(productId, null).getStatusCode());
        assertEquals(variantId, controller.createVariant(productId, null).getBody().get("id"));
        assertEquals(HttpStatus.NO_CONTENT, controller.updateVariant(variantId, null).getStatusCode());

        verify(service).updateSettings(null);
        verify(service).category(null);
        verify(service).updateCategory(categoryId, null);
        verify(service).product(null);
        verify(service).updateProduct(productId, null);
        verify(service).variant(productId, null);
        verify(service).updateVariant(variantId, null);
    }

    @Test
    void stockAndOrderStatusActionsUseTheAuthenticatedActor() {
        UUID actorId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn(actorId.toString());

        assertEquals(HttpStatus.NO_CONTENT, controller.stock(authentication, variantId, null).getStatusCode());
        assertEquals(HttpStatus.NO_CONTENT, controller.status(authentication, orderId, new StatusRequest("PACKED")).getStatusCode());

        verify(service).stock(actorId, variantId, null);
        verify(service).orderStatus(actorId, orderId, "PACKED");
    }

    @Test
    void controllerAndMutationRolesAreExplicitlyRestricted() throws Exception {
        PreAuthorize controllerPolicy = CommerceAdminController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(controllerPolicy);
        assertEquals("hasAnyRole('SUPER_ADMIN','ADMIN','SHOP_KEEPER')", controllerPolicy.value());

        PreAuthorize settingsPolicy = CommerceAdminController.class.getDeclaredMethod(
                "settings", com.jnapanam.sportszone.commerce.dto.CommerceDtos.ShopSettingsRequest.class)
                .getAnnotation(PreAuthorize.class);
        assertEquals("hasRole('SUPER_ADMIN')", settingsPolicy.value());
    }
}
