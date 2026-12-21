#!/usr/bin/env node
/**
 * Smoke test: boots the server on an ephemeral port and exercises the MCP
 * handshake, tools/list, tools/call, validation errors and auth.
 * Run: node smoke-test.js   (exit code 0 = all checks passed)
 */
'use strict';

const assert = require('node:assert');
const { server } = require('./server');

async function main() {
  await new Promise((resolve) => server.listen(0, resolve));
  const base = `http://127.0.0.1:${server.address().port}`;
  const headers = {
    'Content-Type': 'application/json',
    Authorization: 'Bearer dev-token-change-me',
  };

  const rpc = async (body, hdrs = headers) => {
    const res = await fetch(`${base}/mcp`, {
      method: 'POST',
      headers: hdrs,
      body: JSON.stringify(body),
    });
    return { status: res.status, json: res.status === 202 ? null : await res.json() };
  };

  // 1. initialize handshake
  let r = await rpc({ jsonrpc: '2.0', id: 1, method: 'initialize', params: {} });
  assert.strictEqual(r.json.result.protocolVersion, '2024-11-05');
  assert.strictEqual(r.json.result.serverInfo.name, 'mcp-demo-node');
  console.log('PASS initialize ->', r.json.result.serverInfo.name, r.json.result.protocolVersion);

  // 2. notification gets 202, no body
  r = await rpc({ jsonrpc: '2.0', method: 'notifications/initialized' });
  assert.strictEqual(r.status, 202);
  console.log('PASS notifications/initialized -> 202');

  // 3. tools/list
  r = await rpc({ jsonrpc: '2.0', id: 2, method: 'tools/list' });
  const names = r.json.result.tools.map((t) => t.name);
  assert.deepStrictEqual(names, ['list_products', 'get_product', 'search_products', 'low_stock_report']);
  console.log('PASS tools/list ->', names.join(', '));

  // 4. tools/call get_product
  r = await rpc({
    jsonrpc: '2.0', id: 3, method: 'tools/call',
    params: { name: 'get_product', arguments: { sku: 'KB-1001' } },
  });
  assert.strictEqual(r.json.result.isError, false);
  const product = JSON.parse(r.json.result.content[0].text);
  assert.strictEqual(product.name, 'Mechanical Keyboard 75%');
  console.log('PASS tools/call get_product ->', product.sku, product.name, 'stock', product.stock);

  // 5. search + low stock
  r = await rpc({
    jsonrpc: '2.0', id: 4, method: 'tools/call',
    params: { name: 'search_products', arguments: { query: 'monitor' } },
  });
  assert.strictEqual(JSON.parse(r.json.result.content[0].text).count, 2);
  console.log('PASS tools/call search_products "monitor" -> 2 results');

  r = await rpc({
    jsonrpc: '2.0', id: 5, method: 'tools/call',
    params: { name: 'low_stock_report', arguments: { threshold: 5 } },
  });
  const low = JSON.parse(r.json.result.content[0].text);
  assert.ok(low.products.every((p) => p.stock <= 5));
  console.log('PASS tools/call low_stock_report(5) ->', low.count, 'products');

  // 6. validation error is a tool error the model can correct
  r = await rpc({
    jsonrpc: '2.0', id: 6, method: 'tools/call',
    params: { name: 'get_product', arguments: { sku: 'NOPE-1' } },
  });
  assert.strictEqual(r.json.result.isError, true);
  console.log('PASS unknown SKU -> isError:', r.json.result.content[0].text);

  // 7. unknown tool / method are protocol errors
  r = await rpc({
    jsonrpc: '2.0', id: 7, method: 'tools/call',
    params: { name: 'delete_everything', arguments: {} },
  });
  assert.strictEqual(r.json.error.code, -32602);
  r = await rpc({ jsonrpc: '2.0', id: 8, method: 'resources/list' });
  assert.strictEqual(r.json.error.code, -32601);
  console.log('PASS unknown tool -> -32602, unknown method -> -32601');

  // 8. auth is enforced
  r = await rpc(
    { jsonrpc: '2.0', id: 9, method: 'tools/list' },
    { 'Content-Type': 'application/json' },
  );
  assert.strictEqual(r.status, 401);
  console.log('PASS missing bearer token -> 401');

  console.log('\nAll smoke checks passed.');
  server.close();
}

main().catch((err) => {
  console.error('SMOKE TEST FAILED:', err.message);
  server.close();
  process.exit(1);
});
