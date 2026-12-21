package dev.vansham.mcp.tools;

import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * In-memory sample dataset so the demo runs anywhere with zero setup.
 * In a production build this is the seam where a JPA repository / REST
 * client to the real inventory system would sit — the tools above it
 * would not change.
 */
@Repository
public class InventoryRepository {

    private final List<Product> products = List.of(
            new Product("KB-1001", "Mechanical Keyboard 75%", "peripherals", 42, new BigDecimal("3499.00"), "BLR-1"),
            new Product("MS-1002", "Wireless Mouse", "peripherals", 8, new BigDecimal("1299.00"), "BLR-1"),
            new Product("MN-2001", "27-inch QHD Monitor", "displays", 15, new BigDecimal("18999.00"), "BLR-2"),
            new Product("MN-2002", "24-inch FHD Monitor", "displays", 3, new BigDecimal("10999.00"), "BLR-2"),
            new Product("LP-3001", "Laptop Stand Aluminium", "accessories", 67, new BigDecimal("1499.00"), "BLR-1"),
            new Product("CB-4001", "USB-C Cable 1m Braided", "accessories", 210, new BigDecimal("399.00"), "BLR-1"),
            new Product("HD-5001", "Noise-Cancelling Headphones", "audio", 5, new BigDecimal("7999.00"), "BLR-2"),
            new Product("SP-5002", "Bluetooth Speaker Mini", "audio", 28, new BigDecimal("2499.00"), "BLR-1"),
            new Product("DK-6001", "USB-C Docking Station", "peripherals", 11, new BigDecimal("6499.00"), "BLR-2"),
            new Product("CH-7001", "Ergonomic Office Chair", "furniture", 6, new BigDecimal("12499.00"), "BLR-3"),
            new Product("DS-7002", "Standing Desk Frame", "furniture", 9, new BigDecimal("15999.00"), "BLR-3"),
            new Product("WB-8001", "1080p Webcam", "peripherals", 0, new BigDecimal("2999.00"), "BLR-1")
    );

    public List<Product> findAll() {
        return products;
    }

    public Optional<Product> findBySku(String sku) {
        return products.stream()
                .filter(p -> p.sku().equalsIgnoreCase(sku))
                .findFirst();
    }

    public List<Product> search(String query) {
        String q = query.toLowerCase(Locale.ROOT);
        return products.stream()
                .filter(p -> p.name().toLowerCase(Locale.ROOT).contains(q)
                        || p.category().toLowerCase(Locale.ROOT).contains(q)
                        || p.sku().toLowerCase(Locale.ROOT).contains(q))
                .toList();
    }

    public List<Product> findLowStock(int threshold) {
        return products.stream()
                .filter(p -> p.stock() <= threshold)
                .toList();
    }
}
