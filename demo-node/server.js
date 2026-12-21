#!/usr/bin/env node
/**
 * Node reference implementation of the same MCP server as the Java app:
 * same tools, same JSON-RPC protocol, same bearer auth and audit logging.
 * Exists so anyone can try the server with zero setup:  node server.js
 *
 * Env: PORT (default 8080), MCP_AUTH_TOKEN (default dev-token-change-me)
 */
'use strict';

const http = require('node:http');
const crypto = require('node:crypto');

const PORT = process.env.PORT || 8080;
const TOKEN = process.env.MCP_AUTH_TOKEN || 'dev-token-change-me';
const PROTOCOL_VERSION = '2024-11-05';

const PRODUCTS = [
  { sku: 'KB-1001', name: 'Mechanical Keyboard 75%', category: 'peripherals', stock: 42, priceInr: 3499.0, warehouse: 'BLR-1' },
  { sku: 'MS-1002', name: 'Wireless Mouse', category: 'peripherals', stock: 8, priceInr: 1299.0, warehouse: 'BLR-1' },
  { sku: 'MN-2001', name: '27-inch QHD Monitor', category: 'displays', stock: 15, priceInr: 18999.0, warehouse: 'BLR-2' },
  { sku: 'MN-2002', name: '24-inch FHD Monitor', category: 'displays', stock: 3, priceInr: 10999.0, warehouse: 'BLR-2' },
  { sku: 'LP-3001', name: 'Laptop Stand Aluminium', category: 'accessories', stock: 67, priceInr: 1499.0, warehouse: 'BLR-1' },
  { sku: 'CB-4001', name: 'USB-C Cable 1m Braided', category: 'accessories', stock: 210, priceInr: 399.0, warehouse: 'BLR-1' },
  { sku: 'HD-5001', name: 'Noise-Cancelling Headphones', category: 'audio', stock: 5, priceInr: 7999.0, warehouse: 'BLR-2' },
  { sku: 'SP-5002', name: 'Bluetooth Speaker Mini', category: 'audio', stock: 28, priceInr: 2499.0, warehouse: 'BLR-1' },
  { sku: 'DK-6001', name: 'USB-C Docking Station', category: 'peripherals', stock: 11, priceInr: 6499.0, warehouse: 'BLR-2' },
  { sku: 'CH-7001', name: 'Ergonomic Office Chair', category: 'furniture', stock: 6, priceInr: 12499.0, warehouse: 'BLR-3' },
  { sku: 'DS-7002', name: 'Standing Desk Frame', category: 'furniture', stock: 9, priceInr: 15999.0, warehouse: 'BLR-3' },
  { sku: 'WB-8001', name: '1080p Webcam', category: 'peripherals', stock: 0, priceInr: 2999.0, warehouse: 'BLR-1' },
];

class ToolError extends Error {}

function requiredString(args, field) {
  const value = args ? args[field] : undefined;
  if (typeof value !== 'string' || value.trim() === '') {
    throw new ToolError(`Missing required argument '${field}' (non-empty string).`);
  }
  return value.trim();
}

const TOOLS = {
  list_products: {
    description:
      'List products in inventory, optionally filtered by category. ' +
      'Returns sku, name, category, stock, priceInr and warehouse.',
    inputSchema: {
      type: 'object',
      properties: {
        category: { type: 'string', description: 'Optional category filter, e.g. peripherals, displays, audio' },
      },
      additionalProperties: false,
    },
    call(args) {
      const category = args && typeof args.category === 'string' ? args.category : null;
      const products = PRODUCTS.filter(
        (p) => !category || p.category.toLowerCase() === category.toLowerCase(),
      );
      return { count: products.length, products };
    },
  },

  get_product: {
    description: 'Get one product by its SKU, e.g. KB-1001.',
    inputSchema: {
      type: 'object',
      properties: { sku: { type: 'string', description: 'Product SKU, e.g. KB-1001' } },
      required: ['sku'],
      additionalProperties: false,
    },
    call(args) {
      const sku = requiredString(args, 'sku');
      const product = PRODUCTS.find((p) => p.sku.toLowerCase() === sku.toLowerCase());
      if (!product) {
        throw new ToolError(`No product with SKU '${sku}'. Call list_products to see valid SKUs.`);
      }
      return product;
    },
  },

  search_products: {
    description: 'Search products by name, category or SKU substring (case-insensitive).',
    inputSchema: {
      type: 'object',
      properties: { query: { type: 'string', description: 'Search text, e.g. monitor' } },
      required: ['query'],
      additionalProperties: false,
    },
    call(args) {
      const q = requiredString(args, 'query').toLowerCase();
      const products = PRODUCTS.filter(
        (p) =>
          p.name.toLowerCase().includes(q) ||
          p.category.toLowerCase().includes(q) ||
          p.sku.toLowerCase().includes(q),
      );
      return { count: products.length, products };
    },
  },

  low_stock_report: {
    description: 'List products at or below a stock threshold (default 10), for reorder planning.',
    inputSchema: {
      type: 'object',
      properties: {
        threshold: { type: 'integer', minimum: 0, maximum: 1000, description: 'Stock threshold, 0-1000. Default 10.' },
      },
      additionalProperties: false,
    },
    call(args) {
      const threshold = args && args.threshold !== undefined ? args.threshold : 10;
      if (!Number.isInteger(threshold) || threshold < 0 || threshold > 1000) {
        throw new ToolError(`threshold must be an integer between 0 and 1000, got ${threshold}`);
      }
      const products = PRODUCTS.filter((p) => p.stock <= threshold);
      return { threshold, count: products.length, products };
    },
  },
};

function audit(tool, args, durationMs, ok, detail) {
  const hash = crypto.createHash('sha256').update(JSON.stringify(args || {})).digest('hex');
  console.log(
    `tool_call tool=${tool} args_sha256=${hash} duration_ms=${durationMs} outcome=${ok ? 'ok' : 'error'} detail=${detail}`,
  );
}

function result(id, value) {
  return { jsonrpc: '2.0', id: id ?? null, result: value };
}

function rpcError(id, code, message) {
  return { jsonrpc: '2.0', id: id ?? null, error: { code, message } };
}

function dispatch(request) {
  if (!request || typeof request !== 'object' || !request.method) {
    return rpcError(null, -32600, 'Invalid request: expected a JSON-RPC object with a method');
  }
  const { id, method, params } = request;
  const isNotification = id === undefined || id === null;

  switch (method) {
    case 'initialize':
      return result(id, {
        protocolVersion: PROTOCOL_VERSION,
        capabilities: { tools: { listChanged: false } },
        serverInfo: { name: 'mcp-demo-node', version: '1.0.0' },
      });
    case 'notifications/initialized':
      return null;
    case 'ping':
      return result(id, {});
    case 'tools/list':
      return result(id, {
        tools: Object.entries(TOOLS).map(([name, tool]) => ({
          name,
          description: tool.description,
          inputSchema: tool.inputSchema,
        })),
      });
    case 'tools/call': {
      if (!params || !params.name) {
        return rpcError(id, -32602, 'tools/call requires params.name');
      }
      const tool = TOOLS[params.name];
      if (!tool) {
        return rpcError(id, -32602, `Unknown tool: ${params.name}. Call tools/list to see available tools.`);
      }
      const args = params.arguments || {};
      const started = Date.now();
      try {
        const payload = tool.call(args);
        audit(params.name, args, Date.now() - started, true, 'ok');
        return result(id, {
          content: [{ type: 'text', text: JSON.stringify(payload) }],
          isError: false,
        });
      } catch (err) {
        if (err instanceof ToolError) {
          audit(params.name, args, Date.now() - started, false, err.message);
          return result(id, {
            content: [{ type: 'text', text: err.message }],
            isError: true,
          });
        }
        throw err;
      }
    }
    default:
      return isNotification ? null : rpcError(id, -32601, `Method not found: ${method}`);
  }
}

function authorized(req) {
  const header = req.headers.authorization || '';
  const presented = header.startsWith('Bearer ') ? header.slice('Bearer '.length) : '';
  const a = Buffer.from(presented);
  const b = Buffer.from(TOKEN);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

const server = http.createServer((req, res) => {
  const send = (status, body) => {
    res.writeHead(status, { 'Content-Type': 'application/json' });
    res.end(body === undefined ? '' : JSON.stringify(body));
  };

  if (req.method === 'GET' && req.url === '/health') {
    return send(200, { status: 'ok', server: 'mcp-demo-node' });
  }
  if (req.method !== 'POST' || req.url !== '/mcp') {
    return send(404, rpcError(null, -32601, 'Not found: POST /mcp'));
  }
  if (!authorized(req)) {
    return send(401, rpcError(null, -32001, 'Unauthorized: send Authorization: Bearer <token>'));
  }

  let raw = '';
  req.on('data', (chunk) => { raw += chunk; });
  req.on('end', () => {
    let request;
    try {
      request = JSON.parse(raw);
    } catch {
      return send(200, rpcError(null, -32700, 'Parse error: body must be JSON'));
    }
    try {
      const response = dispatch(request);
      return response === null ? send(202) : send(200, response);
    } catch {
      return send(200, rpcError(request.id, -32603, 'Internal error'));
    }
  });
});

if (require.main === module) {
  server.listen(PORT, () => {
    console.log(`mcp-demo-node listening on http://localhost:${PORT}/mcp`);
  });
}

module.exports = { server, dispatch, TOOLS };
