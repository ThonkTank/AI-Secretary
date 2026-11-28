package de.thonktank.autosecretary.agent;

import java.net.URI;

public final class AgentGatewayUrl {
    private AgentGatewayUrl() { }

    public static String normalize(String raw) {
        try {
            String value = raw == null ? "" : raw.trim();
            while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
            URI uri = URI.create(value);
            boolean local = "localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
            if (uri.getHost() == null || uri.getUserInfo() != null || !("https".equals(uri.getScheme())
                    || local && "http".equals(uri.getScheme())) || uri.getQuery() != null
                    || uri.getFragment() != null)
                throw new IllegalArgumentException();
            return value;
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Bitte eine gültige HTTPS-Gateway-URL eingeben.");
        }
    }
}
