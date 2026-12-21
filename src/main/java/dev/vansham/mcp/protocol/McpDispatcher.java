package dev.vansham.mcp.protocol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.vansham.mcp.audit.AuditLogger;
import dev.vansham.mcp.tools.McpTool;
import dev.vansham.mcp.tools.ToolException;
import dev.vansham.mcp.tools.ToolRegistry;
import org.springframework.stereotype.Component;

/**
 * MCP method dispatch over JSON-RPC 2.0.
 *
 * <p>Supported methods: {@code initialize}, {@code notifications/initialized}
 * (no response), {@code ping}, {@code tools/list}, {@code tools/call}.
 * Unknown methods get a proper JSON-RPC -32601, never a stack trace.
 */
@Component
public class McpDispatcher {

    static final String PROTOCOL_VERSION = "2024-11-05";

    private final ToolRegistry registry;
    private final AuditLogger audit;
    private final ObjectMapper mapper;

    public McpDispatcher(ToolRegistry registry, AuditLogger audit, ObjectMapper mapper) {
        this.registry = registry;
        this.audit = audit;
        this.mapper = mapper;
    }

    /**
     * Handles one JSON-RPC request.
     *
     * @return the response envelope, or {@code null} for notifications
     *         (requests without an id), which must not be answered.
     */
    public JsonNode dispatch(JsonNode request) {
        if (request == null || !request.isObject() || !request.hasNonNull("method")) {
            return JsonRpc.error(mapper, null, JsonRpc.INVALID_REQUEST,
                    "Invalid request: expected a JSON-RPC object with a method");
        }

        JsonNode id = request.get("id");
        boolean isNotification = id == null || id.isNull();
        String method = request.get("method").asText();
        JsonNode params = request.get("params");

        try {
            JsonNode result = switch (method) {
                case "initialize" -> initializeResult();
                case "notifications/initialized" -> null;
                case "ping" -> mapper.createObjectNode();
                case "tools/list" -> toolsList();
                case "tools/call" -> toolsCall(params);
                default -> null;
            };

            if (result == null && !method.equals("notifications/initialized")) {
                return isNotification ? null
                        : JsonRpc.error(mapper, id, JsonRpc.METHOD_NOT_FOUND,
                                "Method not found: " + method);
            }
            return isNotification ? null : JsonRpc.result(mapper, id, result);
        } catch (InvalidParamsException e) {
            return isNotification ? null
                    : JsonRpc.error(mapper, id, JsonRpc.INVALID_PARAMS, e.getMessage());
        } catch (Exception e) {
            // Never leak internals to the client; details belong in server logs.
            return isNotification ? null
                    : JsonRpc.error(mapper, id, JsonRpc.INTERNAL_ERROR, "Internal error");
        }
    }

    private JsonNode initializeResult() {
        ObjectNode result = mapper.createObjectNode();
        result.put("protocolVersion", PROTOCOL_VERSION);

        ObjectNode capabilities = result.putObject("capabilities");
        capabilities.putObject("tools").put("listChanged", false);

        ObjectNode serverInfo = result.putObject("serverInfo");
        serverInfo.put("name", "mcp-demo-java");
        serverInfo.put("version", "1.0.0");
        return result;
    }

    private JsonNode toolsList() {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode tools = result.putArray("tools");
        for (McpTool tool : registry.all()) {
            ObjectNode entry = tools.addObject();
            entry.put("name", tool.name());
            entry.put("description", tool.description());
            entry.set("inputSchema", tool.inputSchema());
        }
        return result;
    }

    private JsonNode toolsCall(JsonNode params) {
        if (params == null || !params.hasNonNull("name")) {
            throw new InvalidParamsException("tools/call requires params.name");
        }
        String name = params.get("name").asText();
        JsonNode arguments = params.hasNonNull("arguments")
                ? params.get("arguments")
                : mapper.createObjectNode();

        McpTool tool = registry.find(name).orElse(null);
        if (tool == null) {
            throw new InvalidParamsException("Unknown tool: " + name
                    + ". Call tools/list to see available tools.");
        }

        long started = System.nanoTime();
        try {
            Object payload = tool.call(arguments);
            long durationMs = (System.nanoTime() - started) / 1_000_000;
            audit.toolCall(name, arguments.toString(), durationMs, true, "ok");
            return toolResult(mapper.writeValueAsString(payload), false);
        } catch (ToolException e) {
            long durationMs = (System.nanoTime() - started) / 1_000_000;
            audit.toolCall(name, arguments.toString(), durationMs, false, e.getMessage());
            // Tool errors go back as results with isError=true so the model
            // can read the message and correct its next call.
            return toolResult(e.getMessage(), true);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialise tool result", e);
        }
    }

    private JsonNode toolResult(String text, boolean isError) {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode content = result.putArray("content");
        ObjectNode block = content.addObject();
        block.put("type", "text");
        block.put("text", text);
        result.put("isError", isError);
        return result;
    }

    /** params were structurally wrong -> JSON-RPC -32602. */
    static class InvalidParamsException extends RuntimeException {
        InvalidParamsException(String message) {
            super(message);
        }
    }
}
