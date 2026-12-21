package dev.vansham.mcp.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** HTTP transport for MCP: one POST endpoint speaking JSON-RPC 2.0. */
@RestController
public class McpController {

    private final McpDispatcher dispatcher;

    public McpController(McpDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @PostMapping(value = "/mcp", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<JsonNode> mcp(@RequestBody JsonNode request) {
        JsonNode response = dispatcher.dispatch(request);
        // Notifications get 202 Accepted with no body, per JSON-RPC convention.
        return response == null
                ? ResponseEntity.accepted().build()
                : ResponseEntity.ok(response);
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok", "server", "mcp-demo-java");
    }
}
