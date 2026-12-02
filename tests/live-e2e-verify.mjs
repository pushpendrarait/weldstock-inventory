/**
 * WeldStock Inventory — Live Cloud API E2E Verification Suite
 * Target: Live Render Docker Backend + Neon Serverless PostgreSQL
 * Usage: node tests/live-e2e-verify.mjs [baseUrl]
 */

import assert from "node:assert/strict";

const BASE_URL = (process.argv[2] || process.env.WELDSTOCK_API_URL || "https://weldstock-backend.onrender.com")
  .replace(/\/+$/, "");

// Valid 1x1 pixel PNG (transparent) encoded as Base64
const SAMPLE_PNG_BASE64 =
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

const runTag = Date.now();
const results = [];

function logPass(name, detail) {
  console.log(`[PASS] ${name} — ${detail}`);
  results.push({ name, status: "PASS", detail });
}

async function apiJson(path, { method = "GET", token = null, body = null } = {}) {
  const headers = { Accept: "application/json" };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== null) headers["Content-Type"] = "application/json";

  const res = await fetch(`${BASE_URL}${path}`, {
    method,
    headers,
    body: body !== null ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(60_000),
  });
  const text = await res.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    json = { rawText: text };
  }
  return { status: res.status, headers: res.headers, json, rawText: text };
}

async function main() {
  console.log(`\n=== WeldStock Live Cloud E2E Verification ===`);
  console.log(`Target Base URL: ${BASE_URL}\n`);

  // 1. Health Check
  const health = await apiJson("/api/v1/health");
  assert.equal(health.status, 200, `Expected 200 on /health, got ${health.status}: ${health.rawText}`);
  const h = health.json?.data;
  assert.equal(h?.status, "UP", "Health status must be UP");
  assert.equal(h?.database, "Neon PostgreSQL", `Expected Neon PostgreSQL, got ${h?.database}`);
  assert.equal(h?.dbConnected, true, "dbConnected must be true");
  assert.ok(h?.categoriesCount >= 6, `Expected >=6 categories, got ${h?.categoriesCount}`);
  assert.ok(h?.productsCount >= 19, `Expected >=19 products, got ${h?.productsCount}`);
  logPass(
    "TC-API-01 Health & Neon DB",
    `HTTP 200, db=${h.database}, categories=${h.categoriesCount}, products=${h.productsCount}`
  );

  // 2. Login as seeded operator1
  const loginRes = await apiJson("/api/v1/auth/login", {
    method: "POST",
    body: { username: "operator1", password: process.env.WELDSTOCK_OPERATOR_PASSWORD || "WeldStock@2026" },
  });
  assert.equal(loginRes.status, 200, `Login failed: ${loginRes.status} ${loginRes.rawText}`);
  const operatorToken = loginRes.json?.data?.token;
  assert.ok(operatorToken && operatorToken.length > 20, "Expected non-empty JWT token");
  assert.equal(loginRes.json?.data?.user?.username, "operator1");

  const meRes = await apiJson("/api/v1/auth/me", { token: operatorToken });
  assert.equal(meRes.status, 200, "/auth/me should succeed with Bearer JWT");
  assert.equal(meRes.json?.data?.username, "operator1");
  logPass("TC-API-02 Seeded Login & JWT /auth/me", `operator1 authenticated (role=${meRes.json?.data?.role})`);

  // 3. Register unique QA user
  const qaUsername = `qa_op_${runTag}`;
  const regRes = await apiJson("/api/v1/auth/register", {
    method: "POST",
    body: {
      fullName: "QA Verification Operator",
      businessName: "WeldStock QA Lab",
      username: qaUsername,
      password: "QaVerify@2026",
    },
  });
  assert.equal(regRes.status, 201, `Register failed: ${regRes.status} ${regRes.rawText}`);
  const qaToken = regRes.json?.data?.token;
  assert.ok(qaToken && qaToken.length > 20, "Registered QA user must receive JWT");
  logPass("TC-API-03 User Registration", `Created ${qaUsername} with HTTP 201 + JWT`);

  // 4. List Categories -> verify Welding Electrodes
  const catRes = await apiJson("/api/v1/categories", { token: operatorToken });
  assert.equal(catRes.status, 200, `Categories failed: ${catRes.status}`);
  const categories = catRes.json?.data || [];
  const electrodesCat = categories.find((c) => c.name === "Welding Electrodes");
  assert.ok(electrodesCat, "Welding Electrodes category must exist");
  logPass("TC-API-04 Category Catalog", `Found ${categories.length} categories including '${electrodesCat.name}'`);

  // 5. List Products -> verify Mangalam 6013
  const prodRes = await apiJson("/api/v1/products", { token: operatorToken });
  assert.equal(prodRes.status, 200, `Products failed: ${prodRes.status}`);
  const products = prodRes.json?.data || [];
  const mangalam = products.find((p) => p.name === "Mangalam 6013");
  assert.ok(mangalam, "Mangalam 6013 product must exist");
  const initialStock = mangalam.stockQuantity;
  assert.ok(Number.isInteger(initialStock) && initialStock >= 10, `Unexpected Mangalam 6013 stock: ${initialStock}`);
  logPass("TC-API-05 Product Listing", `Mangalam 6013 (${mangalam.productId}) initial stock=${initialStock} ${mangalam.unit}`);

  // 6. Create Product with inline newCategoryName + base64 PNG image, then verify GET /image
  const inlineCatName = `QA Brazing Rods ${runTag}`;
  const createProdRes = await apiJson("/api/v1/products", {
    method: "POST",
    token: qaToken,
    body: {
      newCategoryName: inlineCatName,
      name: `QA Silver Brazing Rod ${runTag}`,
      sku: `QA-BRZ-${runTag}`,
      brand: "WeldQA",
      sizeSpec: "2.0mm x 500mm",
      unit: "Packs",
      openingStock: 25,
      minStockAlert: 5,
      imageBase64: SAMPLE_PNG_BASE64,
      imageContentType: "image/png",
    },
  });
  assert.equal(createProdRes.status, 201, `Create product failed: ${createProdRes.status} ${createProdRes.rawText}`);
  const createdProd = createProdRes.json?.data;
  assert.ok(createdProd?.productId, "Created product must have productId");
  assert.equal(createdProd?.categoryName, inlineCatName, "Inline category name should match");
  assert.equal(createdProd?.hasImage, true, "Created product must report hasImage=true");

  const imgRes = await fetch(`${BASE_URL}/api/v1/products/${createdProd.productId}/image`, {
    signal: AbortSignal.timeout(60_000),
  });
  assert.equal(imgRes.status, 200, `Expected 200 on product image GET, got ${imgRes.status}`);
  const contentType = imgRes.headers.get("content-type") || "";
  assert.ok(contentType.includes("image/png"), `Expected image/png content-type, got ${contentType}`);
  const imgBuf = new Uint8Array(await imgRes.arrayBuffer());
  assert.ok(imgBuf.length > 20, `Expected non-empty PNG bytes, got ${imgBuf.length}`);
  assert.equal(imgBuf[0], 0x89, "PNG magic byte 0");
  assert.equal(imgBuf[1], 0x50, "PNG magic byte 1 (P)");
  assert.equal(imgBuf[2], 0x4e, "PNG magic byte 2 (N)");
  assert.equal(imgBuf[3], 0x47, "PNG magic byte 3 (G)");
  logPass(
    "TC-API-06 Inline Category + Image BYTEA",
    `Created '${createdProd.name}' in '${inlineCatName}', GET /image returned ${imgBuf.length} PNG bytes`
  );

  // 7. Transaction + ADD (+10 on Mangalam 6013)
  const addBill = `BILL-QA-ADD-${runTag}`;
  const addChallan = `CH-QA-ADD-${runTag}`;
  const addComment = "QA E2E inward Mangalam stock batch";
  const addTxnRes = await apiJson("/api/v1/transactions", {
    method: "POST",
    token: operatorToken,
    body: {
      txnType: "ADD",
      billNumber: addBill,
      challanNumber: addChallan,
      comment: addComment,
      items: [{ productId: mangalam.productId, quantity: 10 }],
    },
  });
  assert.equal(addTxnRes.status, 201, `+ ADD failed: ${addTxnRes.status} ${addTxnRes.rawText}`);
  const addTxn = addTxnRes.json?.data;
  assert.equal(addTxn.txnType, "ADD");
  assert.equal(addTxn.items[0].stockBefore, initialStock);
  assert.equal(addTxn.items[0].stockAfter, initialStock + 10);

  const afterAddProd = await apiJson(`/api/v1/products/${mangalam.productId}`, { token: operatorToken });
  assert.equal(afterAddProd.json?.data?.stockQuantity, initialStock + 10, "DB stock must increment by +10");
  logPass(
    "TC-API-07 Transaction +ADD",
    `Bill=${addBill}, Challan=${addChallan}, stock ${initialStock} -> ${initialStock + 10}`
  );

  // 8a. Transaction - SELL (-5 with blank/optional comment)
  const sellBillBlank = `BILL-QA-SELL1-${runTag}`;
  const sellChallanBlank = `CH-QA-SELL1-${runTag}`;
  const sellBlankRes = await apiJson("/api/v1/transactions", {
    method: "POST",
    token: operatorToken,
    body: {
      txnType: "SELL",
      billNumber: sellBillBlank,
      challanNumber: sellChallanBlank,
      comment: "   ",
      items: [{ productId: mangalam.productId, quantity: 5 }],
    },
  });
  assert.equal(sellBlankRes.status, 201, `- SELL (blank comment) failed: ${sellBlankRes.status} ${sellBlankRes.rawText}`);
  assert.equal(sellBlankRes.json?.data?.items[0]?.stockBefore, initialStock + 10);
  assert.equal(sellBlankRes.json?.data?.items[0]?.stockAfter, initialStock + 5);

  // 8b. Transaction - SELL (-5 with explicit comment, restoring Mangalam 6013 back to initialStock!)
  const sellBill2 = `BILL-QA-SELL2-${runTag}`;
  const sellChallan2 = `CH-QA-SELL2-${runTag}`;
  const sellComment2 = "QA E2E dispatch restoring initial stock";
  const sellRes2 = await apiJson("/api/v1/transactions", {
    method: "POST",
    token: operatorToken,
    body: {
      txnType: "SELL",
      billNumber: sellBill2,
      challanNumber: sellChallan2,
      comment: sellComment2,
      items: [{ productId: mangalam.productId, quantity: 5 }],
    },
  });
  assert.equal(sellRes2.status, 201, `- SELL (commented) failed: ${sellRes2.status} ${sellRes2.rawText}`);
  assert.equal(sellRes2.json?.data?.items[0]?.stockBefore, initialStock + 5);
  assert.equal(sellRes2.json?.data?.items[0]?.stockAfter, initialStock);

  const afterSellProd = await apiJson(`/api/v1/products/${mangalam.productId}`, { token: operatorToken });
  assert.equal(afterSellProd.json?.data?.stockQuantity, initialStock, "Stock must be restored to initialStock");
  logPass(
    "TC-API-08 Transaction -SELL (Optional & Present Comment)",
    `2x -5 SELL restored Mangalam 6013 cleanly to ${initialStock}`
  );

  // 9. Oversized - SELL -> HTTP 409 INSUFFICIENT_STOCK & zero partial mutation
  const overQty = initialStock + 500;
  const overRes = await apiJson("/api/v1/transactions", {
    method: "POST",
    token: operatorToken,
    body: {
      txnType: "SELL",
      billNumber: `BILL-QA-OVER-${runTag}`,
      challanNumber: `CH-QA-OVER-${runTag}`,
      comment: "Should rollback atomically",
      items: [{ productId: mangalam.productId, quantity: overQty }],
    },
  });
  assert.equal(overRes.status, 409, `Expected 409 Conflict, got ${overRes.status}: ${overRes.rawText}`);
  assert.equal(overRes.json?.code, "INSUFFICIENT_STOCK");
  const afterOverProd = await apiJson(`/api/v1/products/${mangalam.productId}`, { token: operatorToken });
  assert.equal(afterOverProd.json?.data?.stockQuantity, initialStock, "Stock must remain untouched after 409");
  logPass(
    "TC-API-09 Atomic Over-Sell Guard (409)",
    `Rejected qty=${overQty} vs available=${initialStock} with code=INSUFFICIENT_STOCK; stock unchanged`
  );

  // 10. Ledger History Verification
  const ledgerRes = await apiJson("/api/v1/transactions?limit=25", { token: operatorToken });
  assert.equal(ledgerRes.status, 200, `GET /transactions failed: ${ledgerRes.status}`);
  const txns = ledgerRes.json?.data || [];
  const foundAdd = txns.find((t) => t.billNumber === addBill && t.challanNumber === addChallan);
  const foundSellBlank = txns.find((t) => t.billNumber === sellBillBlank && t.challanNumber === sellChallanBlank);
  const foundSell2 = txns.find((t) => t.billNumber === sellBill2 && t.challanNumber === sellChallan2);
  assert.ok(foundAdd, "ADD txn must appear in ledger");
  assert.equal(foundAdd.comment, addComment);
  assert.ok(foundSellBlank, "SELL blank-comment txn must appear in ledger");
  assert.equal(foundSellBlank.comment ?? null, null, "Blank comment must normalize cleanly to null/empty");
  assert.ok(foundSell2, "SELL commented txn must appear in ledger");
  assert.equal(foundSell2.comment, sellComment2);
  logPass(
    "TC-API-10 Ledger Persistence",
    `Verified ADD (${addBill}), blank-comment SELL (${sellBillBlank}), and commented SELL (${sellBill2}) in ledger`
  );

  console.log(`\nALL ${results.length}/${results.length} LIVE E2E CHECKS PASSED!`);
}

main().catch((err) => {
  console.error("\n[FAIL] Live E2E verification failed:", err);
  process.exit(1);
});
