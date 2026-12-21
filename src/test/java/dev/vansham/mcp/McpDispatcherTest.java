package dev.vansham.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.vansham.mcp.audit.AuditLogger;
import dev.vansham.mcp.protocol.McpDispatcher;
import dev.vansham.mcp.tools.InventoryRepository;
import dev.vansham.mcp.tools.InventoryTools;
import dev.vansham.mcp.tools.ToolRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpDispatcherTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private McpDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        InventoryTools tools = new InventoryTools(new InventoryRepository(), mapper);
        dispatcher = new McpDispatcher(new ToolRegistry(tools), new AuditLogger(), mapper);
    }

    private JsonNode rpc(String json) throws Exception {
        return dispatcher.dispatch(mapper.readTree(json));
    }

    @Test
    void initializeReturnsProtocolVersionAndServerInfo() throws Exception {
        JsonNode response = rpc("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}
                """);
        assertEquals("2024-11-05", response.at("/result/protocolVersion").asText());
        assertEquals("mcp-demo-java", response.at("/result/serverInfo/name").asText());
    }

    @Test
    void toolsListAdvertisesAllFourToolsWithSchemas() throws Exception {
        JsonNode response = rpc("""
                {"jsonrpc":"2.0","id":2,"method":"tools/list"}
                """);
        JsonNode tools = response.at("/result/tools");
        assertEquals(4, tools.size());
        assertEquals("list_products", tools.get(0).get("name").asText());
        assertEquals("object", tools.get(0).at("/inputSchema/type").asText());
    }

    @Test
    void toolsCallReturnsProductAsTextContent() throws Exception {
        JsonNode response = rpc("""
                {"jsonrpc":"2.0","id":3,"method":"tools/call",
                 "params":{"name":"get_product","arguments":{"sku":"KB-1001"}}}
                """);
        assertEquals(false, response.at("/result/isError").asBoolean());
        String text = response.at("/result/content/0/text").asText();
        assertTrue(text.contains("Mechanical Keyboard"), text);
    }

    @Test
    void unknownSkuIsToolErrorNotProtocolError() throws Exception {
        JsonNode response = rpc("""
                {"jsonrpc":"2.0","id":4,"method":"tools/call",
                 "params":{"name":"get_product","arguments":{"sku":"NOPE-1"}}}
                """);
        assertTrue(response.at("/result/isError").asBoolean());
        assertTrue(response.at("/result/content/0/text").asText().contains("list_products"));
    }

    @Test
    void missingRequiredArgumentIsToolError() throws Exception {
        JsonNode response = rpc("""
                {"jsonrpc":"2.0","id":5,"method":"tools/call",
                 "params":{"name":"search_products","arguments":{}}}
                """);
        assertTrue(response.at("/result/isError").asBoolean());
    }

    @Test
    void unknownToolIsInvalidParams() throws Exception {
        JsonNode response = rpc("""
                {"jsonrpc":"2.0","id":6,"method":"tools/call",
                 "params":{"name":"delete_everything","arguments":{}}}
                """);
        assertEquals(-32602, response.at("/error/code").asInt());
    }

    @Test
    void unknownMethodIsMethodNotFound() throws Exception {
        JsonNode response = rpc("""
                {"jsonrpc":"2.0","id":7,"method":"resources/list"}
                """);
        assertEquals(-32601, response.at("/error/code").asInt());
    }

    @Test
    void notificationGetsNoResponse() throws Exception {
        JsonNode response = rpc("""
                {"jsonrpc":"2.0","method":"notifications/initialized"}
                """);
        assertNull(response);
    }

    @Test
    void lowStockThresholdIsValidated() throws Exception {
        JsonNode response = rpc("""
                {"jsonrpc":"2.0","id":8,"method":"tools/call",
                 "params":{"name":"low_stock_report","arguments":{"threshold":-5}}}
                """);
        assertTrue(response.at("/result/isError").asBoolean());
    }
}
