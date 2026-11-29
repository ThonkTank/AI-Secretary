package de.thonktank.autosecretary.agent;

import java.io.IOException;

/** Generates one reply from a local conversation snapshot. */
public interface AgentInference {
    String turn(String requestJson) throws IOException;
}
