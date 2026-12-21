package dev.vansham.mcp.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * The four read-only inventory tools exposed to the model.
 *
 * <p>Design notes:
 * <ul>
 *   <li>Read-only only. An AI assistant should not be able to mutate stock
 *       because a prompt told it to. Write tools, if ever added, belong
 *       behind separate scopes and human approval.</li>
 *   <li>Every argument is validated server-side; the JSON Schema is a hint
 *       for the model, not a security boundary.</li>
 *   <li>Errors are written for the model: what was wrong + what to send.</li>
 * </ul>
 */
@Component
public class InventoryTools {

    private final InventoryRepository repository;
    private final ObjectMapper mapper;

    public InventoryTools(InventoryRepository repository, ObjectMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    public List<McpTool> tools() {
        return List.of(listProducts(), getProduct(), searchProducts(), lowStockReport());
    }

    private McpTool listProducts() {
        return new McpTool() {
            public String name() { return "list_products"; }
            public String description() {
                return "List products in inventory, optionally filtered by category. "
                        + "Returns sku, name, category, stock, priceInr and warehouse.";
            }
            public JsonNode inputSchema() {
                return schema(Map.of(
                        "category", stringProp("Optional category filter, e.g. peripherals, displays, audio")),
                        List.of());
            }
            public Object call(JsonNode args) {
                String category = optionalString(args, "category");
                List<Product> result = repository.findAll().stream()
                        .filter(p -> category == null || p.category().equalsIgnoreCase(category))
                        .toList();
                return Map.of("count", result.size(), "products", result);
            }
        };
    }

    private McpTool getProduct() {
        return new McpTool() {
            public String name() { return "get_product"; }
            public String description() {
                return "Get one product by its SKU, e.g. KB-1001.";
            }
            public JsonNode inputSchema() {
                return schema(Map.of("sku", stringProp("Product SKU, e.g. KB-1001")), List.of("sku"));
            }
            public Object call(JsonNode args) {
                String sku = requiredString(args, "sku");
                return repository.findBySku(sku)
                        .orElseThrow(() -> new ToolException(
                                "No product with SKU '" + sku + "'. Call list_products to see valid SKUs."));
            }
        };
    }

    private McpTool searchProducts() {
        return new McpTool() {
            public String name() { return "search_products"; }
            public String description() {
                return "Search products by name, category or SKU substring (case-insensitive).";
            }
            public JsonNode inputSchema() {
                return schema(Map.of("query", stringProp("Search text, e.g. monitor")), List.of("query"));
            }
            public Object call(JsonNode args) {
                String query = requiredString(args, "query");
                List<Product> result = repository.search(query);
                return Map.of("count", result.size(), "products", result);
            }
        };
    }

    private McpTool lowStockReport() {
        return new McpTool() {
            public String name() { return "low_stock_report"; }
            public String description() {
                return "List products at or below a stock threshold (default 10), for reorder planning.";
            }
            public JsonNode inputSchema() {
                ObjectNode threshold = mapper.createObjectNode();
                threshold.put("type", "integer");
                threshold.put("minimum", 0);
                threshold.put("maximum", 1000);
                threshold.put("description", "Stock threshold, 0-1000. Default 10.");
                return schema(Map.of("threshold", threshold), List.of());
            }
            public Object call(JsonNode args) {
                int threshold = optionalInt(args, "threshold", 10);
                if (threshold < 0 || threshold > 1000) {
                    throw new ToolException("threshold must be between 0 and 1000, got " + threshold);
                }
                List<Product> result = repository.findLowStock(threshold);
                return Map.of("threshold", threshold, "count", result.size(), "products", result);
            }
        };
    }

    // ---- argument validation helpers ----

    static String requiredString(JsonNode args, String field) {
        String value = optionalString(args, field);
        if (value == null || value.isBlank()) {
            throw new ToolException("Missing required argument '" + field + "' (non-empty string).");
        }
        return value.trim();
    }

    static String optionalString(JsonNode args, String field) {
        if (args == null || !args.hasNonNull(field)) {
            return null;
        }
        JsonNode node = args.get(field);
        if (!node.isTextual()) {
            throw new ToolException("Argument '" + field + "' must be a string.");
        }
        return node.asText();
    }

    static int optionalInt(JsonNode args, String field, int defaultValue) {
        if (args == null || !args.hasNonNull(field)) {
            return defaultValue;
        }
        JsonNode node = args.get(field);
        if (!node.isIntegralNumber()) {
            throw new ToolException("Argument '" + field + "' must be an integer.");
        }
        return node.asInt();
    }

    // ---- JSON Schema helpers ----

    private ObjectNode stringProp(String description) {
        ObjectNode prop = mapper.createObjectNode();
        prop.put("type", "string");
        prop.put("description", description);
        return prop;
    }

    private ObjectNode schema(Map<String, JsonNode> properties, List<String> required) {
        ObjectNode schema = mapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode props = schema.putObject("properties");
        properties.forEach(props::set);
        if (!required.isEmpty()) {
            var req = schema.putArray("required");
            required.forEach(req::add);
        }
        schema.put("additionalProperties", false);
        return schema;
    }
}
