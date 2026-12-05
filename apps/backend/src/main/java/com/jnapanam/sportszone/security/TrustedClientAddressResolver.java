package com.jnapanam.sportszone.security;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Resolves the client address only through explicitly trusted ingress CIDRs.
 * Forwarding headers from an untrusted peer are ignored.
 */
@Component
public final class TrustedClientAddressResolver {
    private final List<Cidr> trustedProxies;

    public TrustedClientAddressResolver(@Value("${app.security.trusted-proxy-cidrs:}") String configuredCidrs) {
        this.trustedProxies = parseCidrs(configuredCidrs);
    }

    public String resolve(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (!isTrusted(remote)) return safeAddress(remote);
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) return safeAddress(remote);

        String[] hops = forwarded.split(",");
        String current = remote;
        for (int i = hops.length - 1; i >= 0; i--) {
            if (!isTrusted(current)) break;
            String candidate = normalizeIp(hops[i].trim());
            if (candidate == null) return safeAddress(remote);
            current = candidate;
        }
        return safeAddress(current);
    }

    private boolean isTrusted(String value) {
        String ip = normalizeIp(value);
        return ip != null && trustedProxies.stream().anyMatch(cidr -> cidr.contains(ip));
    }

    private static String safeAddress(String value) {
        String normalized = normalizeIp(value);
        return normalized == null ? "unknown" : normalized;
    }

    private static List<Cidr> parseCidrs(String configured) {
        if (configured == null || configured.isBlank()) return List.of();
        List<Cidr> result = new ArrayList<>();
        for (String value : configured.split(",")) {
            String[] parts = value.trim().split("/", -1);
            String address = normalizeIp(parts[0]);
            if (address == null) throw new IllegalArgumentException("Invalid trusted proxy address");
            try {
                byte[] bytes = InetAddress.getByName(address).getAddress();
                int bits = parts.length == 1 ? bytes.length * 8 : Integer.parseInt(parts[1]);
                int minimumPrefix = bytes.length == 4 ? 8 : 16;
                if (parts.length > 2 || bits < minimumPrefix || bits > bytes.length * 8)
                    throw new IllegalArgumentException("Invalid or overly broad trusted proxy CIDR");
                result.add(new Cidr(bytes, bits));
            } catch (Exception failure) {
                throw new IllegalArgumentException("Invalid trusted proxy CIDR", failure);
            }
        }
        return List.copyOf(result);
    }

    private static String normalizeIp(String value) {
        if (value == null || value.isBlank() || !value.matches("[0-9a-fA-F:.]+")) return null;
        try { return InetAddress.getByName(value).getHostAddress(); }
        catch (Exception ignored) { return null; }
    }

    private record Cidr(byte[] network, int prefixBits) {
        boolean contains(String address) {
            try {
                byte[] candidate = InetAddress.getByName(address).getAddress();
                if (candidate.length != network.length) return false;
                int fullBytes = prefixBits / 8;
                int remainingBits = prefixBits % 8;
                for (int i = 0; i < fullBytes; i++) if (candidate[i] != network[i]) return false;
                if (remainingBits == 0) return true;
                int mask = 0xff << (8 - remainingBits);
                return (candidate[fullBytes] & mask) == (network[fullBytes] & mask);
            } catch (Exception ignored) { return false; }
        }
    }
}
