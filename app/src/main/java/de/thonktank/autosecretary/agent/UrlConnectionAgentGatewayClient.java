package de.thonktank.autosecretary.agent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Small non-streaming transport. The OpenAI key stays behind this authenticated gateway. */
public final class UrlConnectionAgentGatewayClient implements AgentGatewayClient {
    private static final int MAX_RESPONSE_BYTES = 1_048_576;

    @Override public String turn(AgentConnectionStore.Connection connection,
                                 String requestJson) throws IOException {
        String endpoint = AgentGatewayUrl.normalize(connection.endpoint) + "/v1/agent/turn";
        HttpURLConnection http = (HttpURLConnection) new URL(endpoint).openConnection();
        try {
            http.setInstanceFollowRedirects(false);
            http.setRequestMethod("POST");
            http.setConnectTimeout(15_000);
            http.setReadTimeout(90_000);
            http.setDoOutput(true);
            http.setRequestProperty("Authorization", "Bearer " + connection.token);
            http.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] body = requestJson.getBytes(StandardCharsets.UTF_8);
            http.setFixedLengthStreamingMode(body.length);
            try (var output = http.getOutputStream()) { output.write(body); }
            int status = http.getResponseCode();
            InputStream input = status >= 200 && status < 300
                    ? http.getInputStream() : http.getErrorStream();
            String response = readBounded(input);
            if (status < 200 || status >= 300)
                throw new IOException("Gateway antwortet mit HTTP " + status);
            return response;
        } finally {
            http.disconnect();
        }
    }

    private static String readBounded(InputStream input) throws IOException {
        if (input == null) return "";
        try (input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (output.size() + read > MAX_RESPONSE_BYTES)
                    throw new IOException("Gateway response is too large");
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
