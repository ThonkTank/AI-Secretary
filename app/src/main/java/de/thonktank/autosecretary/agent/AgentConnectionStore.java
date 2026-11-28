package de.thonktank.autosecretary.agent;

public interface AgentConnectionStore {
    final class Connection {
        public final String endpoint;
        public final String token;

        public Connection(String endpoint, String token) {
            this.endpoint = endpoint;
            this.token = token;
        }
    }

    String endpoint();
    Connection connection();
    void save(String endpoint, String token);
}
