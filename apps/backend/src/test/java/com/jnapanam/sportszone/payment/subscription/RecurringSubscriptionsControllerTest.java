package com.jnapanam.sportszone.payment.subscription;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jnapanam.sportszone.common.exception.BadRequestException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ResponseStatus;

class RecurringSubscriptionsControllerTest {
    private RecurringSubscriptionService service;
    private RecurringSubscriptionsController controller;

    @BeforeEach
    void setUp() {
        service = mock(RecurringSubscriptionService.class);
        controller = new RecurringSubscriptionsController(service, new ObjectMapper());
    }

    @Test
    void adminAndPublicReadEndpointsDelegateWithCorrectVisibility() {
        List<Map<String, Object>> rows = List.of(Map.of("title", "Monthly"));
        when(service.offerings(true)).thenReturn(rows);
        when(service.offerings(false)).thenReturn(rows);
        when(service.configuration()).thenReturn(Map.of("enabled", false, "providerConfigured", true));
        when(service.all()).thenReturn(rows);
        when(service.charges(null, true)).thenReturn(rows);

        assertEquals(rows, controller.adminOfferings());
        assertEquals(rows, controller.publicOfferings());
        assertEquals(Map.of("enabled", false, "providerConfigured", true), controller.configuration());
        assertEquals(rows, controller.all());
        assertEquals(rows, controller.adminCharges());

        verify(service).offerings(true);
        verify(service).offerings(false);
        verify(service).configuration();
        verify(service).all();
        verify(service).charges(null, true);
    }

    @Test
    void authenticatedCustomerEndpointsAlwaysUseAuthenticationSubject() {
        UUID owner = UUID.randomUUID(), agreement = UUID.randomUUID();
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(owner.toString());
        List<Map<String, Object>> rows = List.of(Map.of("id", agreement));
        when(service.mine(owner)).thenReturn(rows);
        when(service.charges(owner, false)).thenReturn(rows);
        when(service.start(eq(owner), any(), eq(""))).thenReturn(
                new RecurringSubscriptionService.StartResult(agreement, "https://checkout.test", "CREATED"));

        assertEquals(rows, controller.mine(auth));
        assertEquals(rows, controller.ownCharges(auth));
        assertEquals(new RecurringSubscriptionService.StartResult(agreement,
                "https://checkout.test", "CREATED"),
                controller.start(auth, new RecurringSubscriptionService.StartRequest(
                        UUID.randomUUID(), UUID.randomUUID(), true)));

        verify(service).mine(owner);
        verify(service).charges(owner, false);
        verify(service).start(eq(owner), any(), eq(""));
    }

    @Test
    void adminMutationsAndCustomerCancellationDelegateToService() {
        UUID offering = UUID.randomUUID(), agreement = UUID.randomUUID();
        var request = new RecurringSubscriptionService.OfferingRequest(
                "MEMBERSHIP", UUID.randomUUID(), "Monthly", 50000, "monthly", 1, 12);
        Map<String, Object> created = Map.of("id", offering);
        when(service.configure(request)).thenReturn(created);

        assertEquals(created, controller.create(request));
        controller.available(offering, new RecurringSubscriptionsController.EnableRequest(true));

        Authentication auth = mock(Authentication.class);
        UUID owner = UUID.randomUUID();
        when(auth.getName()).thenReturn(owner.toString());
        controller.cancel(auth, agreement);
        controller.cancelAdmin(agreement);

        verify(service).configure(request);
        verify(service).setEnabled(offering, true);
        verify(service).cancel(owner, agreement, false);
        verify(service).cancel(null, agreement, true);
    }

    @Test
    void checkoutPageIsNoStoreAndCarriesSecurityHeadersAndOnlyPublicCheckoutOptions() throws Exception {
        when(service.checkout("opaque-token")).thenReturn(Map.of(
                "key", "rzp_test_public", "subscriptionId", "sub_123",
                "title", "Monthly membership", "amountPaise", 50000, "period", "monthly"));

        ResponseEntity<String> response = controller.checkout("opaque-token");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("no-store", response.getHeaders().getCacheControl());
        assertEquals("no-referrer", response.getHeaders().getFirst("Referrer-Policy"));
        assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
        assertTrue(response.getHeaders().getFirst("Content-Security-Policy").contains("https://checkout.razorpay.com"));
        assertTrue(response.getBody().contains("rzp_test_public"));
        assertTrue(response.getBody().contains("sub_123"));
        assertTrue(response.getBody().contains("Monthly membership"));
        verify(service).checkout("opaque-token");
    }

    @Test
    void verificationDelegatesValidProofAndRejectsMissingBody() {
        var proof = new RecurringSubscriptionsController.VerifyRequest("pay_12345", "sub_123", "signature");
        controller.verify("opaque-token", proof);

        verify(service).verifiedAuthorization("opaque-token", "pay_12345", "sub_123", "signature");
        assertThrows(BadRequestException.class, () -> controller.verify("opaque-token", null));
    }

    @Test
    void mutationEndpointsDeclareStableHttpStatusCodes() throws Exception {
        assertStatus("create", new Class<?>[]{RecurringSubscriptionService.OfferingRequest.class}, HttpStatus.CREATED);
        assertStatus("available", new Class<?>[]{UUID.class, RecurringSubscriptionsController.EnableRequest.class}, HttpStatus.NO_CONTENT);
        assertStatus("start", new Class<?>[]{Authentication.class, RecurringSubscriptionService.StartRequest.class}, HttpStatus.CREATED);
        assertStatus("cancel", new Class<?>[]{Authentication.class, UUID.class}, HttpStatus.NO_CONTENT);
        assertStatus("cancelAdmin", new Class<?>[]{UUID.class}, HttpStatus.NO_CONTENT);
        assertStatus("verify", new Class<?>[]{String.class, RecurringSubscriptionsController.VerifyRequest.class}, HttpStatus.NO_CONTENT);
    }

    private void assertStatus(String methodName, Class<?>[] parameterTypes, HttpStatus expected) throws Exception {
        Method method = RecurringSubscriptionsController.class.getMethod(methodName, parameterTypes);
        ResponseStatus annotation = method.getAnnotation(ResponseStatus.class);
        assertNotNull(annotation, methodName + " must declare an explicit response status");
        assertEquals(expected, annotation.value(), methodName + " response status");
    }
}
