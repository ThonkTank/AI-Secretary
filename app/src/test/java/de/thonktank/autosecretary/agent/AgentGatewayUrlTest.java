package de.thonktank.autosecretary.agent;

import static org.junit.Assert.*;
import org.junit.Test;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.FutureTask;

public final class AgentGatewayUrlTest {
    @Test public void productionRequiresHttpsAndRemovesTrailingSlash() {
        assertEquals("https://agent.example", AgentGatewayUrl.normalize(" https://agent.example/ "));
        assertThrows(IllegalArgumentException.class,
                () -> AgentGatewayUrl.normalize("http://agent.example"));
        assertThrows(IllegalArgumentException.class,
                () -> AgentGatewayUrl.normalize("https://agent.example?a=b"));
    }

    @Test public void turnPostsAuthenticatedUtf8ToTheConfiguredEndpoint() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(5000);
            var request = new FutureTask<>(() -> {
                try (var socket = server.accept()) {
                    socket.setSoTimeout(5000);
                    var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    var lines = new ArrayList<String>();
                    String line;
                    while ((line = reader.readLine()) != null && !line.isEmpty()) lines.add(line);
                    lines.add(reader.readLine());
                    socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n"
                            + "Connection: close\r\n\r\nGrün").getBytes(StandardCharsets.UTF_8));
                    return lines;
                }
            });
            new Thread(request, "gateway-fixture").start();
            var connection = new AgentConnectionStore.Connection(
                    "http://127.0.0.1:" + server.getLocalPort(), "fixture-token");
            assertEquals("Grün", new UrlConnectionAgentGatewayClient().turn(connection, "Blätter\n"));
            var lines = request.get();
            assertEquals("POST /v1/agent/turn HTTP/1.1", lines.get(0));
            assertTrue(lines.contains("Authorization: Bearer fixture-token"));
            assertEquals("Blätter", lines.get(lines.size() - 1));
        }
    }

    @Test public void localDevelopmentMayUsePlainHttp() {
        assertEquals("http://127.0.0.1:8080",
                AgentGatewayUrl.normalize("http://127.0.0.1:8080/"));
        assertEquals("http://localhost:8080",
                AgentGatewayUrl.normalize("http://localhost:8080"));
    }
}
