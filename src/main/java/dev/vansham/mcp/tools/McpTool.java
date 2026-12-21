package dev.vansham.mcp.tools;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * One MCP tool. Implementations validate their own arguments and throw
 * {@link ToolException} with a model-friendly message on bad input.
 * All tools in this demo are read-only by design (least privilege).
 */
public interface McpTool {

    String name();

    String description();

    /** JSON Schema describing the arguments object, as advertised in tools/list. */
    JsonNode inputSchema();

    /** Executes the tool and returns the result payload (serialised as text content). */
    Object call(JsonNode arguments);
}
