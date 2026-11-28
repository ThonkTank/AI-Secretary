package de.thonktank.autosecretary.agent;

import static org.junit.Assert.*;
import org.junit.Test;

public final class AgentGatewayUrlTest {
    @Test public void productionRequiresHttpsAndRemovesTrailingSlash() {
        assertEquals("https://agent.example", AgentGatewayUrl.normalize(" https://agent.example/ "));
        assertThrows(IllegalArgumentException.class,
                () -> AgentGatewayUrl.normalize("http://agent.example"));
        assertThrows(IllegalArgumentException.class,
                () -> AgentGatewayUrl.normalize("https://agent.example?a=b"));
    }

    @Test public void turnPostsAuthenticatedUtf8ToTheConfiguredEndpoint() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        var received = new java.util.concurrent.atomic.AtomicReference<String>();
        server.createContext("/v1/agent/turn", exchange -> {
            try (exchange) {
                received.set(exchange.getRequestMethod() + " "
                        + exchange.getRequestHeaders().getFirst("Authorization") + " "
                        + new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                byte[] reply = "Grün".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, reply.length);
                exchange.getResponseBody().write(reply);
            }
        });
        server.start();
        try {
            var connection = new AgentConnectionStore.Connection(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "fixture-token");
            assertEquals("Grün", new UrlConnectionAgentGatewayClient().turn(connection, "Blätter"));
            assertEquals("POST Bearer fixture-token Blätter", received.get());
        } finally {
            server.stop(0);
        }
    }

    @Test public void localDevelopmentMayUsePlainHttp() {
        assertEquals("http://127.0.0.1:8080",
                AgentGatewayUrl.normalize("http://127.0.0.1:8080/"));
        assertEquals("http://localhost:8080",
                AgentGatewayUrl.normalize("http://localhost:8080"));
    }
}
