package dev.vansham.mcp.tools;

import java.math.BigDecimal;

/** One inventory row. Prices are BigDecimal — never double — for money. */
public record Product(
        String sku,
        String name,
        String category,
        int stock,
        BigDecimal priceInr,
        String warehouse) {
}
