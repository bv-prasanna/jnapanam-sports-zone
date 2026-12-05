package com.jnapanam.sportszone.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class TrustedClientAddressResolverTest {
    @Test void trustsForwardedChainOnlyWhenImmediatePeerIsInConfiguredIngressRange() {
        var resolver = new TrustedClientAddressResolver("10.0.0.0/24");
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.2");
        request.addHeader("X-Forwarded-For", "198.51.100.23, 10.0.0.1");
        assertEquals("198.51.100.23", resolver.resolve(request));
    }

    @Test void ignoresSpoofedForwardingHeaderFromUntrustedPeer() {
        var resolver = new TrustedClientAddressResolver("10.0.0.0/24");
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.8");
        request.addHeader("X-Forwarded-For", "198.51.100.23");
        assertEquals("203.0.113.8", resolver.resolve(request));
    }

    @Test void rejectsMalformedForwardingChainAndFallsBackToIngressPeer() {
        var resolver = new TrustedClientAddressResolver("10.0.0.0/24");
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.2");
        request.addHeader("X-Forwarded-For", "spoofed.example");
        assertEquals("10.0.0.2", resolver.resolve(request));
    }

    @Test void supportsIpv6TrustedProxyRanges() {
        var resolver = new TrustedClientAddressResolver("2001:db8:abcd::/48");
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("2001:db8:abcd::2");
        request.addHeader("X-Forwarded-For", "2001:db8:ffff::1");
        assertEquals("2001:db8:ffff:0:0:0:0:1", resolver.resolve(request));
    }

    @Test void rejectsInvalidTrustedProxyConfigurationAtStartup() {
        assertThrows(IllegalArgumentException.class,
                () -> new TrustedClientAddressResolver("not-a-cidr"));
        assertThrows(IllegalArgumentException.class,
                () -> new TrustedClientAddressResolver("0.0.0.0/0"));
    }
}
