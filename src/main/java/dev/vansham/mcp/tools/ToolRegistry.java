package dev.vansham.mcp.tools;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Registry of every tool this server exposes. Order is stable for tools/list. */
@Component
public class ToolRegistry {

    private final Map<String, McpTool> tools = new LinkedHashMap<>();

    public ToolRegistry(InventoryTools inventoryTools) {
        for (McpTool tool : inventoryTools.tools()) {
            tools.put(tool.name(), tool);
        }
    }

    public List<McpTool> all() {
        return List.copyOf(tools.values());
    }

    public Optional<McpTool> find(String name) {
        return Optional.ofNullable(tools.get(name));
    }
}
