#!/usr/bin/env node
"use strict";

/**
 * Seed / reset WeldStock Cloud Firestore & Firebase Auth for Salasar Enterprises.
 * Reads pre-reconciled workbook data from scripts/salasar_data.json (gitignored).
 * Uses local firebase-tools OAuth credentials (no serviceAccountKey.json required).
 */

const fs = require("fs");
const os = require("os");
const path = require("path");

const PROJECT_ID = "weldstock-pushp";
const ACCOUNT_ID = "acct_salasar_enterprises";
const DATA_PATH = path.join(__dirname, "salasar_data.json");
const FB_TOOLS_CONFIG = path.join(os.homedir(), ".config", "configstore", "firebase-tools.json");
const FB_TOOLS_AUTH = path.join(
  process.env.APPDATA || path.join(os.homedir(), "AppData", "Roaming"),
  "npm",
  "node_modules",
  "firebase-tools",
  "lib",
  "auth"
);

const IDENTITY_BASE = `https://identitytoolkit.googleapis.com/v1/projects/${PROJECT_ID}`;
const FIRESTORE_DOC_ROOT = `projects/${PROJECT_ID}/databases/(default)/documents`;
const FIRESTORE_URL = `https://firestore.googleapis.com/v1/${FIRESTORE_DOC_ROOT}`;

const SALASAR_USERS = [
  {
    username: "devendra",
    email: "devendra@weldstock.app",
    password: process.env.DEVENDRA_PASSWORD || "Salasar@2026",
    fullName: "Devendra",
    role: "ROLE_OPERATOR",
  },
  {
    username: "niramal",
    email: "niramal@weldstock.app",
    password: process.env.NIRAMAL_PASSWORD || "Salasar@2026",
    fullName: "Niramal",
    role: "ROLE_OPERATOR",
  },
  {
    username: "sandeep",
    email: "sandeep@weldstock.app",
    password: process.env.SANDEEP_PASSWORD || "Sandeep@2026",
    fullName: "Sandeep",
    role: "ROLE_ADMIN",
  },
];

function roundQty(val) {
  const n = Number(val || 0);
  if (!Number.isFinite(n)) return 0;
  return Math.round((n + Number.EPSILON) * 100) / 100;
}

function encodeFsValue(val) {
  if (val === null || val === undefined) {
    return { nullValue: null };
  }
  if (typeof val === "boolean") {
    return { booleanValue: val };
  }
  if (typeof val === "number") {
    if (Number.isInteger(val)) {
      return { integerValue: String(val) };
    }
    return { doubleValue: roundQty(val) };
  }
  if (typeof val === "string") {
    return { stringValue: val };
  }
  if (Array.isArray(val)) {
    return { arrayValue: { values: val.map((item) => encodeFsValue(item)) } };
  }
  if (typeof val === "object") {
    return { mapValue: { fields: encodeFsFields(val) } };
  }
  return { stringValue: String(val) };
}

function encodeFsFields(obj) {
  const fields = {};
  for (const [k, v] of Object.entries(obj)) {
    if (v !== undefined) {
      fields[k] = encodeFsValue(v);
    }
  }
  return fields;
}

function buildUpdateWrite(relativePath, dataObj) {
  return {
    update: {
      name: `${FIRESTORE_DOC_ROOT}/${relativePath}`,
      fields: encodeFsFields(dataObj),
    },
  };
}

async function httpJson(url, options = {}) {
  const res = await fetch(url, options);
  const text = await res.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : {};
  } catch {
    json = { raw: text };
  }
  if (!res.ok) {
    throw new Error(`HTTP ${res.status} on ${options.method || "GET"} ${url}: ${JSON.stringify(json)}`);
  }
  return json;
}

async function getOAuthToken() {
  if (!fs.existsSync(FB_TOOLS_CONFIG)) {
    throw new Error(`Missing Firebase CLI config at ${FB_TOOLS_CONFIG}. Run 'firebase login' first.`);
  }
  const cfg = JSON.parse(fs.readFileSync(FB_TOOLS_CONFIG, "utf8"));
  const refreshToken = cfg?.tokens?.refresh_token;
  const scopes = cfg?.tokens?.scopes || [];
  if (!refreshToken) {
    throw new Error("Missing Firebase CLI refresh_token. Run 'firebase login'.");
  }
  // eslint-disable-next-line global-require, import/no-dynamic-require
  const auth = require(FB_TOOLS_AUTH);
  const tok = await auth.getAccessToken(refreshToken, scopes);
  if (!tok?.access_token) {
    throw new Error("Failed to acquire Google OAuth access_token from firebase-tools.");
  }
  return tok.access_token;
}

async function listAllAuthUsers(token) {
  const users = [];
  let nextPageToken = null;
  while (true) {
    const qs = nextPageToken
      ? `?maxResults=500&nextPageToken=${encodeURIComponent(nextPageToken)}`
      : "?maxResults=500";
    const resp = await httpJson(`${IDENTITY_BASE}/accounts:batchGet${qs}`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (Array.isArray(resp.users)) {
      users.push(...resp.users);
    }
    if (!resp.nextPageToken) break;
    nextPageToken = resp.nextPageToken;
  }
  return users;
}

async function syncAuthUsers(token) {
  const existing = await listAllAuthUsers(token);
  const keepEmails = new Set(SALASAR_USERS.map((u) => u.email.toLowerCase()));
  const byEmail = new Map();

  for (const u of existing) {
    const email = String(u.email || "").toLowerCase();
    if (!keepEmails.has(email)) {
      console.log(`Deleting old Firebase Auth user: ${u.email} (${u.localId})`);
      await httpJson(`${IDENTITY_BASE}/accounts:delete`, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ localId: u.localId }),
      });
    } else {
      byEmail.set(email, u);
    }
  }

  const resolvedUsers = [];
  for (const spec of SALASAR_USERS) {
    const found = byEmail.get(spec.email.toLowerCase());
    if (found) {
      console.log(`Updating Firebase Auth user: ${spec.email} (${found.localId})`);
      await httpJson(`${IDENTITY_BASE}/accounts:update`, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          localId: found.localId,
          email: spec.email,
          password: spec.password,
          displayName: spec.fullName,
          emailVerified: true,
        }),
      });
      resolvedUsers.push({ ...spec, uid: found.localId });
    } else {
      console.log(`Creating Firebase Auth user: ${spec.email}`);
      const created = await httpJson(`${IDENTITY_BASE}/accounts`, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          email: spec.email,
          password: spec.password,
          displayName: spec.fullName,
          emailVerified: true,
        }),
      });
      resolvedUsers.push({ ...spec, uid: created.localId });
    }
  }

  return resolvedUsers;
}

async function listDocNames(collectionName, token) {
  const names = [];
  let pageToken = null;
  while (true) {
    const qs = pageToken
      ? `?pageSize=300&mask.fieldPaths=__name__&pageToken=${encodeURIComponent(pageToken)}`
      : "?pageSize=300&mask.fieldPaths=__name__";
    const resp = await httpJson(`${FIRESTORE_URL}/${collectionName}${qs}`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    for (const d of resp.documents || []) {
      if (d.name) names.push(d.name);
    }
    if (!resp.nextPageToken) break;
    pageToken = resp.nextPageToken;
  }
  return names;
}

async function commitBatches(writes, token, batchSize = 150, label = "writes") {
  if (!writes.length) return;
  for (let i = 0; i < writes.length; i += batchSize) {
    const chunk = writes.slice(i, i + batchSize);
    await httpJson(`${FIRESTORE_URL}:commit`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ writes: chunk }),
    });
    console.log(`  Committed ${label}: ${Math.min(i + chunk.length, writes.length)}/${writes.length}`);
  }
}

async function clearCollections(token) {
  const collections = [
    "accounts",
    "users",
    "depots",
    "categories",
    "products",
    "depot_inventory",
    "product_images",
    "transactions",
    "audit_logs",
    "system",
  ];
  const deleteWrites = [];
  for (const col of collections) {
    const names = await listDocNames(col, token);
    if (names.length > 0) {
      console.log(`Clearing ${names.length} existing docs from '${col}'...`);
      for (const name of names) {
        deleteWrites.push({ delete: name });
      }
    }
  }
  await commitBatches(deleteWrites, token, 400, "deletes");
}

async function main() {
  if (!fs.existsSync(DATA_PATH)) {
    throw new Error(`Normalized dataset not found: ${DATA_PATH}`);
  }
  const dataset = JSON.parse(fs.readFileSync(DATA_PATH, "utf8"));
  const token = await getOAuthToken();

  console.log("1. Synchronizing Firebase Auth users...");
  const authUsers = await syncAuthUsers(token);
  const sandeep = authUsers.find((u) => u.username === "sandeep");
  if (!sandeep) throw new Error("Sandeep admin user resolution failed.");

  console.log("2. Clearing legacy Firestore collections...");
  await clearCollections(token);

  console.log("3. Preparing Salasar Enterprises seed batches...");
  const now = Date.now();
  const baseWrites = [];

  // Account root
  baseWrites.push(
    buildUpdateWrite(`accounts/${ACCOUNT_ID}`, {
      accountId: ACCOUNT_ID,
      name: "Salasar Enterprises",
      code: "SALASAR",
      location: "Thane & Kudus, Maharashtra",
      active: true,
      ownerUid: sandeep.uid,
      createdAt: now,
      updatedAt: now,
    })
  );

  // User profiles
  for (const u of authUsers) {
    baseWrites.push(
      buildUpdateWrite(`users/${u.uid}`, {
        uid: u.uid,
        username: u.username,
        email: u.email,
        fullName: u.fullName,
        businessName: "Salasar Enterprises",
        accountId: ACCOUNT_ID,
        role: u.role,
        active: true,
        createdAt: now,
        updatedAt: now,
      })
    );
  }

  // Two Godowns: Thane (Kolshet) default, Kudus secondary
  baseWrites.push(
    buildUpdateWrite("depots/depot_salasar_thane", {
      depotId: "depot_salasar_thane",
      accountId: ACCOUNT_ID,
      name: "Thane Godown (Kolshet)",
      code: "THN-01",
      location: "Kolshet Industrial Area, Thane West",
      defaultDepot: true,
      displayOrder: 1,
      active: true,
      createdBy: sandeep.uid,
      createdAt: now,
      updatedAt: now,
    })
  );
  baseWrites.push(
    buildUpdateWrite("depots/depot_salasar_kudus", {
      depotId: "depot_salasar_kudus",
      accountId: ACCOUNT_ID,
      name: "Kudus Godown",
      code: "KDS-02",
      location: "Kudus MIDC / Wada Road, Palghar",
      defaultDepot: false,
      displayOrder: 2,
      active: true,
      createdBy: sandeep.uid,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Categories
  for (const c of dataset.categories) {
    baseWrites.push(
      buildUpdateWrite(`categories/${c.categoryId}`, {
        categoryId: c.categoryId,
        accountId: ACCOUNT_ID,
        name: c.name,
        description: c.description || "",
        iconKey: c.iconKey || "electrode",
        accentColorHex: c.accentColorHex || "#0C831F",
        displayOrder: c.displayOrder || 1,
        createdBy: sandeep.uid,
        createdAt: now,
        updatedAt: now,
      })
    );
  }

  // Products & Depot Inventory (64 SKUs x 2 godowns = 128 inventory docs)
  for (const p of dataset.products) {
    const alert = roundQty(p.minStockAlert ?? 15);
    const thaneQty = roundQty(p.thaneStock);
    const kudusQty = roundQty(p.kudusStock);
    const totalGlobal = roundQty(thaneQty + kudusQty);

    baseWrites.push(
      buildUpdateWrite(`products/${p.productId}`, {
        productId: p.productId,
        accountId: ACCOUNT_ID,
        categoryId: p.categoryId,
        categoryName: p.categoryName,
        name: p.name,
        sku: p.sku,
        skuLower: String(p.skuLower || p.sku).toLowerCase(),
        brand: p.brand || null,
        sizeSpec: p.sizeSpec || null,
        unit: p.unit || "Boxes",
        minStockAlert: alert,
        totalGlobalStock: totalGlobal,
        hasImage: false,
        active: true,
        createdBy: sandeep.uid,
        createdAt: now,
        updatedAt: now,
      })
    );

    baseWrites.push(
      buildUpdateWrite(`depot_inventory/depot_salasar_thane__${p.productId}`, {
        inventoryId: `depot_salasar_thane__${p.productId}`,
        accountId: ACCOUNT_ID,
        depotId: "depot_salasar_thane",
        productId: p.productId,
        stockQuantity: thaneQty,
        minStockAlert: alert,
        updatedAt: now,
      })
    );

    baseWrites.push(
      buildUpdateWrite(`depot_inventory/depot_salasar_kudus__${p.productId}`, {
        inventoryId: `depot_salasar_kudus__${p.productId}`,
        accountId: ACCOUNT_ID,
        depotId: "depot_salasar_kudus",
        productId: p.productId,
        stockQuantity: kudusQty,
        minStockAlert: alert,
        updatedAt: now,
      })
    );
  }

  baseWrites.push(
    buildUpdateWrite("audit_logs/log_salasar_seed", {
      logId: "log_salasar_seed",
      accountId: ACCOUNT_ID,
      action: "SALASAR_WORKBOOK_IMPORT",
      actorUid: sandeep.uid,
      actorUsername: sandeep.username,
      entityType: "ACCOUNT",
      entityId: ACCOUNT_ID,
      details: `Seeded Salasar Enterprises (Thane ${dataset.summary.thaneTotalUnits}, Kudus ${dataset.summary.kudusTotalUnits}, ${dataset.products.length} SKUs, ${dataset.transactions.length} transactions)`,
      createdAt: now,
    })
  );

  baseWrites.push(
    buildUpdateWrite("system/status", {
      status: "UP",
      database: "Cloud Firestore (Spark)",
      updatedAt: now,
    })
  );

  console.log(`4. Committing ${baseWrites.length} core documents...`);
  await commitBatches(baseWrites, token, 200, "core docs");

  // Transactions (replace placeholder createdByUid with Sandeep's actual Auth UID)
  const txnWrites = dataset.transactions.map((tx) => {
    const items = (tx.items || []).map((li) => ({
      productId: li.productId,
      productName: li.productName,
      categoryName: li.categoryName || null,
      sku: li.sku || null,
      unit: li.unit || "Boxes",
      quantity: roundQty(li.quantity),
      stockBefore: roundQty(li.stockBefore),
      stockAfter: roundQty(li.stockAfter),
    }));
    return buildUpdateWrite(`transactions/${tx.txnId}`, {
      txnId: tx.txnId,
      accountId: ACCOUNT_ID,
      transactionCode: tx.transactionCode,
      txnType: tx.txnType,
      depotId: tx.depotId,
      depotName: tx.depotName,
      billNumber: tx.billNumber,
      challanNumber: tx.challanNumber,
      comment: tx.comment || null,
      loadingCode: tx.loadingCode || null,
      partyName: tx.partyName || null,
      monthLabel: tx.monthLabel || null,
      totalItems: items.length,
      totalUnits: roundQty(tx.totalUnits),
      createdByUid: sandeep.uid,
      createdByUsername: tx.createdByUsername || "sandeep",
      createdAt: tx.createdAt,
      items,
    });
  });

  console.log(`5. Committing ${txnWrites.length} transaction documents...`);
  await commitBatches(txnWrites, token, 120, "transactions");

  console.log("SEED COMPLETE!");
  console.log("Auth Users:", authUsers.map((u) => `${u.username} (${u.role}) -> ${u.uid}`).join("; "));
  console.log("Summary:", JSON.stringify(dataset.summary));
}

main().catch((err) => {
  console.error("SEED FAILED:", err);
  process.exit(1);
});
