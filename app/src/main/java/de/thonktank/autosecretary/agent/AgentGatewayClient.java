package de.thonktank.autosecretary.agent;

import java.io.IOException;

public interface AgentGatewayClient {
    String turn(AgentConnectionStore.Connection connection, String requestJson) throws IOException;
}
