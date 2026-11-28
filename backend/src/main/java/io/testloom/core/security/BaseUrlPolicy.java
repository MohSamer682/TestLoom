package io.testloom.core.security;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;

/**
 * Validates the base URL of an OpenAI-compatible endpoint. Unless the operator allows it,
 * private and loopback addresses are refused so a user cannot make the server call internal services.
 */
public final class BaseUrlPolicy {

    private BaseUrlPolicy() {
    }

    // Resolves the host once. A DNS answer that changes before the call (rebinding) is not caught;
    // pin the resolved address in the HTTP client before exposing TestLoom publicly.
    public static URI check(String raw, boolean allowPrivate) {
        URI uri;
        try {
            uri = new URI(raw == null ? "" : raw.trim());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("The base URL is not a valid address.");
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")) || uri.getHost() == null) {
            throw new IllegalArgumentException("The base URL must start with http:// or https://.");
        }
        if (!allowPrivate) {
            try {
                for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
                    if (isPrivate(address)) {
                        throw new IllegalArgumentException("This address is on a private network. Set TESTLOOM_ALLOW_PRIVATE_BASE_URLS=true to use a local model server.");
                    }
                }
            } catch (UnknownHostException e) {
                throw new IllegalArgumentException("The host " + uri.getHost() + " could not be found.");
            }
        }
        String text = uri.toString();
        return URI.create(text.endsWith("/") ? text.substring(0, text.length() - 1) : text);
    }

    private static boolean isPrivate(InetAddress a) {
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress() || a.isMulticastAddress()) {
            return true;
        }
        byte[] b = a.getAddress();
        boolean carrierNat = b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64;    // 100.64.0.0/10
        boolean uniqueLocal = b.length == 16 && (b[0] & 0xfe) == 0xfc;                        // fc00::/7
        return carrierNat || uniqueLocal;
    }
}
