package dev.vansham.mcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * A small, production-shaped MCP (Model Context Protocol) server.
 *
 * <p>Exposes read-only inventory tools to AI assistants over HTTP using
 * JSON-RPC 2.0. The protocol layer is hand-rolled on purpose: it is only a
 * few hundred lines, and writing it directly makes the request lifecycle
 * (auth -> dispatch -> validation -> audit) easy to follow and to harden.
 */
@SpringBootApplication
public class McpDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(McpDemoApplication.class, args);
    }
}
