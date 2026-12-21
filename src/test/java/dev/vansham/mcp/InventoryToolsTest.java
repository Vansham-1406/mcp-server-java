package dev.vansham.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.vansham.mcp.tools.InventoryRepository;
import dev.vansham.mcp.tools.InventoryTools;
import dev.vansham.mcp.tools.McpTool;
import dev.vansham.mcp.tools.ToolException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryToolsTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private Map<String, McpTool> tools;

    @BeforeEach
    void setUp() {
        InventoryTools inventoryTools = new InventoryTools(new InventoryRepository(), mapper);
        tools = new java.util.HashMap<>();
        inventoryTools.tools().forEach(t -> tools.put(t.name(), t));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listProductsFiltersByCategory() throws Exception {
        Map<String, Object> result = (Map<String, Object>) tools.get("list_products")
                .call(mapper.readTree("{\"category\":\"audio\"}"));
        assertEquals(2, result.get("count"));
    }

    @Test
    void searchIsCaseInsensitive() throws Exception {
        Object result = tools.get("search_products").call(mapper.readTree("{\"query\":\"MONITOR\"}"));
        assertTrue(result.toString().contains("QHD Monitor"));
    }

    @Test
    void wrongArgumentTypeIsRejected() {
        assertThrows(ToolException.class, () ->
                tools.get("get_product").call(mapper.readTree("{\"sku\":123}")));
    }

    @Test
    void blankQueryIsRejected() {
        assertThrows(ToolException.class, () ->
                tools.get("search_products").call(mapper.readTree("{\"query\":\"  \"}")));
    }
}
