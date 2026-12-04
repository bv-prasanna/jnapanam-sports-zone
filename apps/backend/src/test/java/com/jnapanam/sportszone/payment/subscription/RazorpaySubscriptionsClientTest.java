package com.jnapanam.sportszone.payment.subscription;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jnapanam.sportszone.common.exception.ConflictException;
import com.jnapanam.sportszone.payment.config.PaymentProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RazorpaySubscriptionsClientTest {
    private HttpClient http;
    private ObjectMapper json;

    private RazorpaySubscriptionsClient client(String provider, String keyId, String secret) {
        return new RazorpaySubscriptionsClient(
                new PaymentProperties(provider, keyId, secret, "webhook-secret", "INR"), json, http);
    }

    @BeforeEach
    void setUp() {
        http = mock(HttpClient.class);
        json = new ObjectMapper();
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }

    @Test
    void providerConfigurationRequiresRazorpayAndBothCredentials() {
        assertFalse(client("mock", "key", "secret").configured());
        assertFalse(client("razorpay", "", "secret").configured());
        assertFalse(client("razorpay", "key", " ").configured());
        assertTrue(client("RAZORPAY", "key", "secret").configured());
        assertEquals("key", client("razorpay", "key", "secret").key());
    }

    @Test
    void refusesNetworkRequestsWhenProviderIsNotConfigured() {
        var client = client("mock", "key", "secret");

        assertThrows(ConflictException.class, () -> client.plan("Monthly", 50000, "monthly", 1));
        assertThrows(ConflictException.class, () -> client.subscription("plan_1", 12, "reference"));
        assertThrows(ConflictException.class, () -> client.cancel("sub_1"));
        assertThrows(ConflictException.class, () -> client.subscriptionDetails("sub_1"));

        verifyNoInteractions(http);
    }

    @Test
    void planCreationUsesAuthenticatedHttpsPostAndReturnsProviderId() throws Exception {
        HttpResponse<String> providerResponse = response(200, "{\"id\":\"plan_123\"}");
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(providerResponse);
        var client = client("razorpay", "key_id", "secret");

        assertEquals("plan_123", client.plan("Monthly membership", 50000, "monthly", 1));

        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        assertEquals(URI.create("https://api.razorpay.com/v1/plans"), request.getValue().uri());
        assertEquals("POST", request.getValue().method());
        assertTrue(request.getValue().headers().firstValue("Authorization").orElseThrow()
                .startsWith("Basic " + Base64.getEncoder().encodeToString("key_id:secret".getBytes(StandardCharsets.UTF_8))));
        assertEquals("application/json", request.getValue().headers().firstValue("Content-Type").orElseThrow());
        assertTrue(request.getValue().timeout().orElseThrow().toSeconds() >= 18);
    }

    @Test
    void subscriptionCreationAndCancellationUseProviderEndpoints() throws Exception {
        HttpResponse<String> createdResponse = response(200, "{\"id\":\"sub_123\"}");
        HttpResponse<String> cancelledResponse = response(200, "{}");
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(createdResponse, cancelledResponse);
        var client = client("razorpay", "key_id", "secret");

        assertEquals("sub_123", client.subscription("plan_123", 12, "membership-1"));
        client.cancel("sub_123");

        ArgumentCaptor<HttpRequest> requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(2)).send(requests.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        assertEquals("/v1/subscriptions", requests.getAllValues().get(0).uri().getPath());
        assertEquals("/v1/subscriptions/sub_123/cancel", requests.getAllValues().get(1).uri().getPath());
        assertEquals("POST", requests.getAllValues().get(0).method());
        assertEquals("POST", requests.getAllValues().get(1).method());
    }

    @Test
    void subscriptionDetailsUsesGetAndParsesProviderJson() throws Exception {
        HttpResponse<String> providerResponse = response(200, "{\"id\":\"sub_123\",\"status\":\"active\"}");
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(providerResponse);

        var details = client("razorpay", "key_id", "secret").subscriptionDetails("sub_123");

        assertEquals("sub_123", details.path("id").asText());
        assertEquals("active", details.path("status").asText());
        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        assertEquals("GET", request.getValue().method());
        assertEquals("/v1/subscriptions/sub_123", request.getValue().uri().getPath());
    }

    @Test
    void providerRejectionMapsToSafeConflictWithoutLeakingResponseBody() throws Exception {
        HttpResponse<String> providerResponse = response(401, "{\"error\":\"secret details\"}");
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(providerResponse);

        var error = assertThrows(ConflictException.class,
                () -> client("razorpay", "key_id", "secret").plan("Monthly", 50000, "monthly", 1));

        assertTrue(error.getMessage().contains("401"));
        assertFalse(error.getMessage().contains("secret details"));
    }

    @Test
    void transportFailureMapsToRetryableProviderUnavailableConflict() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenThrow(new IOException("private transport details"));

        var error = assertThrows(ConflictException.class,
                () -> client("razorpay", "key_id", "secret").subscriptionDetails("sub_123"));

        assertTrue(error.getMessage().contains("unavailable"));
        assertFalse(error.getMessage().contains("private transport details"));
    }

    @Test
    void authorizationSignatureUsesHmacSha256WithServerSecret() throws Exception {
        String secret = "server-only-secret";
        String input = "payment_123|subscription_456";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expected = java.util.HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));

        assertEquals(expected, client("razorpay", "key_id", secret).sign(input));
        assertEquals(64, expected.length());
    }
}
