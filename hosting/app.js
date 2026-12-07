import { initializeApp, deleteApp } from "https://www.gstatic.com/firebasejs/11.6.0/firebase-app.js";
import {
  getAuth,
  onAuthStateChanged,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  signOut,
} from "https://www.gstatic.com/firebasejs/11.6.0/firebase-auth.js";
import {
  getFirestore,
  collection,
  doc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  query,
  where,
  runTransaction,
  writeBatch,
  limit,
} from "https://www.gstatic.com/firebasejs/11.6.0/firebase-firestore.js";

const firebaseConfig = {
  apiKey: "AIzaSyAqZlryptrBbHSv1beSLngh619gSIzTQDk",
  authDomain: "weldstock-pushp.firebaseapp.com",
  projectId: "weldstock-pushp",
  storageBucket: "weldstock-pushp.firebasestorage.app",
  messagingSenderId: "762525246911",
  appId: "1:762525246911:web:02af7f65cf588210682d0a",
};

const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app);

const I18N = {
  en: {
    brandSub: "Firebase Spark Cloud • Live Multi-Depot",
    cloudOnline: "Firebase Cloud Online",
    cloudChecking: "Checking Cloud...",
    cloudOffline: "Offline / Retry",
    navCatalog: "Catalog",
    navCart: "Cart",
    navLedger: "Ledger",
    navDownloads: "Mobile Apps & Status",
    logout: "Sign Out",
    activeDepot: "Active Depot",
    addDepot: "+ New Depot",
    addProduct: "+ Add Product",
    searchPlaceholder: "Search electrodes, wires, SKU, or brand...",
    allCategories: "All Categories",
    kpiSkus: "Active SKUs",
    kpiUnits: "Depot Units",
    kpiLow: "Low / Zero Stock",
    kpiTxns: "Total Txns",
    addBtn: "+ ADD",
    sellBtn: "- SELL",
    zeroStock: "Out of stock in selected depot",
    billNumber: "Bill Number *",
    challanNumber: "Challan Number *",
    commentLabel: "Optional Comment / Party / Vehicle",
    submitAdd: "Confirm Stock-In (ADD)",
    submitSell: "Confirm Dispatch (SELL)",
    clearCart: "Clear Cart",
  },
  hi: {
    brandSub: "फायरबेस क्लाउड • लाइव मल्टी-डिपो",
    cloudOnline: "फायरबेस क्लाउड चालू है",
    cloudChecking: "क्लाउड जाँच...",
    cloudOffline: "ऑफ़लाइन / पुनः प्रयास",
    navCatalog: "कैटलॉग",
    navCart: "कार्ट",
    navLedger: "खाता / लेज़र",
    navDownloads: "मोबाइल ऐप्स व स्टेटस",
    logout: "लॉग आउट",
    activeDepot: "सक्रिय गोदाम (डिपो)",
    addDepot: "+ नया डिपो",
    addProduct: "+ नया प्रोडक्ट",
    searchPlaceholder: "इलेक्ट्रोड, वायर, SKU या ब्रांड खोजें...",
    allCategories: "सभी श्रेणियाँ",
    kpiSkus: "सक्रिय प्रोडक्ट",
    kpiUnits: "गोदाम स्टॉक",
    kpiLow: "कम / शून्य स्टॉक",
    kpiTxns: "कुल ट्रांज़ैक्शन",
    addBtn: "+ स्टॉक जोड़ें",
    sellBtn: "- बेचें / निकालें",
    zeroStock: "इस गोदाम में स्टॉक 0 है",
    billNumber: "बिल नंबर *",
    challanNumber: "चालान नंबर *",
    commentLabel: "टिप्पणी / पार्टी / गाड़ी नंबर (वैकल्पिक)",
    submitAdd: "स्टॉक जमा पक्का करें (ADD)",
    submitSell: "माल निकासी पक्की करें (SELL)",
    clearCart: "कार्ट खाली करें",
  },
};

const CAT_ICONS = {
  electrode: "⚡",
  wire_spool: "🧵",
  grinding_disc: "⚙️",
  safety_helmet: "🪖",
  electrode_holder: "🔧",
  gas_torch: "🔥",
};

const state = {
  lang: localStorage.getItem("weldstock_lang") || "en",
  tab: "catalog", // catalog | cart | ledger | downloads
  authTab: "signin", // signin | signup
  user: null,
  account: null,
  depots: [],
  selectedDepotId: localStorage.getItem("weldstock_depot_id") || "",
  categories: [],
  selectedCategoryId: "",
  products: [],
  depotStockMap: new Map(),
  allDepotStockMap: new Map(),
  transactions: [],
  imageCache: new Map(),
  searchQuery: "",
  ledgerDepotFilter: "",
  ledgerTypeFilter: "",
  ledgerMonthFilter: "",
  ledgerSearchQuery: "",
  ledgerLimit: 60,
  cart: {
    mode: null, // "ADD" | "SELL" | null
    items: new Map(), // productId -> quantity
  },
  cloudStatus: null,
  pendingImageBase64: null,
  pendingImageSize: 0,
  editingProductId: null,
};

function roundQty(raw) {
  const n = Number(raw || 0);
  if (!Number.isFinite(n)) return 0;
  return Math.round(n * 10000) / 10000;
}

function fmtQty(raw) {
  const r = roundQty(raw);
  return Number.isInteger(r)
    ? r.toLocaleString("en-IN")
    : r.toLocaleString("en-IN", { minimumFractionDigits: 0, maximumFractionDigits: 2 });
}

function parseQtyInput(raw, fallback = 0) {
  const n = parseFloat(String(raw ?? "").trim());
  if (!Number.isFinite(n) || n < 0) return fallback;
  return roundQty(n);
}

function t(key) {
  return (I18N[state.lang] && I18N[state.lang][key]) || I18N.en[key] || key;
}

function escapeHtml(raw) {
  return String(raw ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function usernameToEmail(rawInput) {
  const clean = String(rawInput || "").trim().toLowerCase();
  if (!clean) return "";
  return clean.includes("@") ? clean : `${clean}@weldstock.app`;
}

function emailToUsername(emailOrName) {
  const clean = String(emailOrName || "").trim().toLowerCase();
  return clean.includes("@") ? clean.split("@")[0] : clean;
}

function isAdmin() {
  return state.user?.role === "ROLE_ADMIN";
}

function getStock(productId) {
  return roundQty(state.depotStockMap.get(productId) || 0);
}

function accountId() {
  return state.user?.accountId || "";
}

function activeDepot() {
  return state.depots.find((d) => d.depotId === state.selectedDepotId) || state.depots[0] || null;
}

function makeId(prefix) {
  const rand = Math.random().toString(36).slice(2, 8);
  return `${prefix}_${Date.now().toString(36)}_${rand}`;
}

function formatDate(ms) {
  if (!ms) return "—";
  try {
    return new Date(Number(ms)).toLocaleString(state.lang === "hi" ? "hi-IN" : "en-IN", {
      day: "2-digit",
      month: "short",
      hour: "2-digit",
      minute: "2-digit",
    });
  } catch {
    return String(ms);
  }
}

function friendlyFirebaseError(err) {
  const code = err?.code || "";
  if (code.includes("invalid-credential") || code.includes("wrong-password") || code.includes("user-not-found")) {
    return "Invalid username or password.";
  }
  if (code.includes("email-already-in-use")) {
    return "Username is already registered.";
  }
  if (code.includes("weak-password")) {
    return "Password must be at least 6 characters.";
  }
  if (code.includes("permission-denied")) {
    return "Access denied by Firestore security rules.";
  }
  return err?.message || "Unexpected error";
}

// ---------- Cloud Health ----------
async function checkCloudHealth() {
  const pill = document.getElementById("healthPill");
  const pillText = document.getElementById("healthPillText");
  pill.className = "pill warming";
  pillText.textContent = t("cloudChecking");
  const t0 = performance.now();
  try {
    const snap = await getDoc(doc(db, "system", "status"));
    const ms = Math.round(performance.now() - t0);
    if (snap.exists()) {
      state.cloudStatus = { ...snap.data(), latencyMs: ms };
      pill.className = "pill online";
      pillText.textContent = `${t("cloudOnline")} (${ms}ms)`;
    } else {
      state.cloudStatus = { status: "UP", latencyMs: ms };
      pill.className = "pill online";
      pillText.textContent = `${t("cloudOnline")} (${ms}ms)`;
    }
  } catch (err) {
    pill.className = "pill error";
    pillText.textContent = t("cloudOffline");
  }
  renderDownloadsHealthPanel();
}

async function syncSystemStatusCount() {
  await checkCloudHealth();
}

// ---------- Data Loading ----------
async function loadCatalog() {
  const acctId = accountId();
  if (!state.user || !acctId) return;
  const [depSnap, catSnap, prodSnap] = await Promise.all([
    getDocs(query(collection(db, "depots"), where("accountId", "==", acctId))),
    getDocs(query(collection(db, "categories"), where("accountId", "==", acctId))),
    getDocs(query(collection(db, "products"), where("accountId", "==", acctId))),
  ]);

  state.depots = depSnap.docs
    .map((d) => ({ depotId: d.id, ...d.data() }))
    .filter((d) => d.active !== false)
    .sort((a, b) => (a.displayOrder || 99) - (b.displayOrder || 99));

  if (!state.depots.some((d) => d.depotId === state.selectedDepotId)) {
    const def = state.depots.find((d) => d.defaultDepot) || state.depots[0];
    state.selectedDepotId = def ? def.depotId : "";
    localStorage.setItem("weldstock_depot_id", state.selectedDepotId);
  }

  state.categories = catSnap.docs
    .map((d) => ({ categoryId: d.id, ...d.data() }))
    .sort((a, b) => (a.displayOrder || 99) - (b.displayOrder || 99));

  state.products = prodSnap.docs
    .map((d) => ({ productId: d.id, ...d.data() }))
    .filter((p) => p.active !== false)
    .sort((a, b) => String(a.name).localeCompare(String(b.name)));

  await loadDepotStock();
  renderAll();
  lazyLoadVisibleImages();
}

async function loadDepotStock() {
  state.depotStockMap.clear();
  state.allDepotStockMap.clear();
  const acctId = accountId();
  if (!acctId) return;
  const invSnap = await getDocs(
    query(collection(db, "depot_inventory"), where("accountId", "==", acctId))
  );
  invSnap.forEach((d) => {
    const data = d.data();
    const q = roundQty(data.stockQuantity || 0);
    state.allDepotStockMap.set(`${data.depotId}__${data.productId}`, q);
    if (data.depotId === state.selectedDepotId) {
      state.depotStockMap.set(data.productId, q);
    }
  });
}

async function loadTransactions() {
  const acctId = accountId();
  if (!state.user || !acctId) return;
  const snap = await getDocs(
    query(collection(db, "transactions"), where("accountId", "==", acctId))
  );
  state.transactions = snap.docs
    .map((d) => ({ txnId: d.id, ...d.data() }))
    .sort((a, b) => Number(b.createdAt || 0) - Number(a.createdAt || 0));
  renderLedger();
}

async function lazyLoadVisibleImages() {
  const missing = state.products.filter((p) => p.hasImage && !state.imageCache.has(p.productId));
  await Promise.all(
    missing.slice(0, 12).map(async (p) => {
      try {
        const snap = await getDoc(doc(db, "product_images", p.productId));
        if (snap.exists()) {
          const data = snap.data();
          if (data.imageBase64) {
            const url = `data:${data.contentType || "image/jpeg"};base64,${data.imageBase64}`;
            state.imageCache.set(p.productId, url);
            const imgEl = document.querySelector(`[data-prod-img="${p.productId}"]`);
            if (imgEl) {
              imgEl.src = url;
              imgEl.classList.remove("hidden");
            }
            const iconEl = document.querySelector(`[data-prod-placeholder="${p.productId}"]`);
            if (iconEl) iconEl.classList.add("hidden");
          }
        }
      } catch (_) {}
    })
  );
}

// ---------- Auth ----------
async function handleSignIn(usernameRaw, password) {
  const email = usernameToEmail(usernameRaw);
  const cred = await signInWithEmailAndPassword(auth, email, password);
  await hydrateUserProfile(cred.user);
}

async function handleRegister(fullName, businessName, usernameRaw, password) {
  const cleanUser = String(usernameRaw || "").trim().toLowerCase();
  if (!/^[a-z0-9_.-]{3,32}$/.test(cleanUser)) {
    throw new Error("Username must be 3-32 characters (letters, digits, ., _, -).");
  }
  const cleanCompany = businessName.trim() || `${fullName.trim()}'s Company`;
  const email = `${cleanUser}@weldstock.app`;
  const cred = await createUserWithEmailAndPassword(auth, email, password);
  const now = Date.now();
  const newAccountId = `acct_${cred.user.uid}`;
  const profile = {
    uid: cred.user.uid,
    username: cleanUser,
    email,
    fullName: fullName.trim(),
    businessName: cleanCompany,
    accountId: newAccountId,
    role: "ROLE_ADMIN",
    active: true,
    createdAt: now,
    updatedAt: now,
  };
  await setDoc(doc(db, "users", cred.user.uid), profile);
  const accountDoc = {
    accountId: newAccountId,
    name: cleanCompany,
    code: cleanCompany.replace(/[^A-Za-z0-9]/g, "").toUpperCase().slice(0, 8) || "COMPANY",
    location: "Primary Workspace",
    active: true,
    ownerUid: cred.user.uid,
    createdAt: now,
    updatedAt: now,
  };
  await setDoc(doc(db, "accounts", newAccountId), accountDoc);
  const initDepotId = `depot_${cred.user.uid.slice(0, 8)}_main`;
  const initCatId = `cat_${cred.user.uid.slice(0, 8)}_general`;
  const batch = writeBatch(db);
  batch.set(doc(db, "depots", initDepotId), {
    depotId: initDepotId,
    accountId: newAccountId,
    name: "Main Godown",
    code: "MAIN-01",
    location: cleanCompany,
    defaultDepot: true,
    displayOrder: 1,
    active: true,
    createdBy: cred.user.uid,
    createdAt: now,
    updatedAt: now,
  });
  batch.set(doc(db, "categories", initCatId), {
    categoryId: initCatId,
    accountId: newAccountId,
    name: "Welding Consumables",
    description: "Electrodes, filler wires, cutting wheels & spares",
    iconKey: "electrode",
    accentColorHex: "#0C831F",
    displayOrder: 1,
    createdBy: cred.user.uid,
    createdAt: now,
    updatedAt: now,
  });
  await batch.commit();
  state.user = profile;
  state.account = accountDoc;
}

async function hydrateUserProfile(fbUser) {
  const userRef = doc(db, "users", fbUser.uid);
  const snap = await getDoc(userRef);
  if (snap.exists()) {
    state.user = snap.data();
  } else {
    const now = Date.now();
    const newAccountId = `acct_${fbUser.uid}`;
    const fallback = {
      uid: fbUser.uid,
      username: emailToUsername(fbUser.email || fbUser.uid),
      email: fbUser.email || "",
      fullName: fbUser.displayName || emailToUsername(fbUser.email || "Operator"),
      businessName: "WeldStock Depot",
      accountId: newAccountId,
      role: "ROLE_OPERATOR",
      active: true,
      createdAt: now,
      updatedAt: now,
    };
    await setDoc(userRef, fallback);
    state.user = fallback;
  }
  if (state.user?.accountId) {
    try {
      const acctSnap = await getDoc(doc(db, "accounts", state.user.accountId));
      state.account = acctSnap.exists() ? acctSnap.data() : { accountId: state.user.accountId, name: state.user.businessName || "WeldStock Inventory" };
    } catch (_) {
      state.account = { accountId: state.user.accountId, name: state.user.businessName || "WeldStock Inventory" };
    }
  }
}

// ---------- Cart & Checkout ----------
function tryAddOrUpdateCart(productId, mode, deltaOrExact, isExact = false) {
  const currentMode = state.cart.mode;
  if (currentMode && currentMode !== mode && state.cart.items.size > 0) {
    showModeConflictModal(currentMode, mode, productId);
    return;
  }
  state.cart.mode = mode;
  const currentQty = roundQty(state.cart.items.get(productId) || 0);
  let nextQty = isExact ? roundQty(deltaOrExact) : roundQty(currentQty + deltaOrExact);
  const available = getStock(productId);

  if (mode === "SELL") {
    if (available <= 0) {
      alert(t("zeroStock"));
      return;
    }
    if (nextQty > available) nextQty = available;
  }

  if (nextQty <= 0) {
    state.cart.items.delete(productId);
    if (state.cart.items.size === 0) state.cart.mode = null;
  } else {
    state.cart.items.set(productId, roundQty(nextQty));
  }
  renderCatalog();
  renderCartStickyBar();
  if (state.tab === "cart") renderCartView();
}

function showModeConflictModal(fromMode, toMode, productId) {
  openModal(
    state.lang === "hi" ? "कार्ट मोड बदलें?" : "Switch Cart Mode?",
    `<p style="color:var(--slate-600);margin-bottom:16px;">
      Your cart currently holds <strong>${fromMode}</strong> items. Clear current cart and start a <strong>${toMode}</strong> batch?
    </p>
    <div style="display:flex;gap:10px;justify-content:flex-end;">
      <button class="btn btn-outline" id="btnKeepCart">Keep ${fromMode} Cart</button>
      <button class="btn btn-crimson" id="btnSwitchCart">Clear &amp; Switch to ${toMode}</button>
    </div>`,
    () => {
      document.getElementById("btnKeepCart").onclick = closeModal;
      document.getElementById("btnSwitchCart").onclick = () => {
        state.cart.items.clear();
        state.cart.mode = toMode;
        closeModal();
        tryAddOrUpdateCart(productId, toMode, 1, false);
      };
    }
  );
}

async function submitCartCheckout(billNumber, challanNumber, comment) {
  const depot = activeDepot();
  if (!depot) throw new Error("Please select an active depot.");
  if (!billNumber.trim() || !challanNumber.trim()) {
    throw new Error("Bill Number and Challan Number are required.");
  }
  if (!state.cart.mode || state.cart.items.size === 0) {
    throw new Error("Cart is empty.");
  }

  const mode = state.cart.mode;
  const entries = Array.from(state.cart.items.entries()).sort((a, b) => a[0].localeCompare(b[0]));
  const txnId = makeId("txn");
  const datePart = new Date().toISOString().slice(0, 10).replace(/-/g, "");
  const code = `WS-${datePart}-${Math.random().toString(36).slice(2, 6).toUpperCase()}`;

  const createdTxn = await runTransaction(db, async (tx) => {
    const reads = [];
    for (const [productId, quantity] of entries) {
      const invId = `${depot.depotId}__${productId}`;
      const invRef = doc(db, "depot_inventory", invId);
      const prodRef = doc(db, "products", productId);
      const [invSnap, prodSnap] = await Promise.all([tx.get(invRef), tx.get(prodRef)]);
      reads.push({ productId, quantity, invId, invRef, prodRef, invSnap, prodSnap });
    }

    const now = Date.now();
    const txnItems = [];
    let totalUnits = 0;

    for (const r of reads) {
      const prodData = r.prodSnap.exists() ? r.prodSnap.data() : null;
      if (!prodData || prodData.active === false) {
        throw new Error(`Product ${r.productId} is unavailable.`);
      }
      const qty = roundQty(r.quantity);
      const stockBefore = r.invSnap.exists() ? roundQty(r.invSnap.data().stockQuantity || 0) : 0;
      if (mode === "SELL" && stockBefore + 1e-6 < qty) {
        throw new Error(
          `Insufficient stock in ${depot.name} for ${prodData.name}: available ${stockBefore}, requested ${qty}`
        );
      }
      const stockAfter = roundQty(mode === "ADD" ? stockBefore + qty : Math.max(0, stockBefore - qty));
      const delta = roundQty(stockAfter - stockBefore);
      const nextGlobal = roundQty(Math.max(0, Number(prodData.totalGlobalStock || 0) + delta));

      tx.set(
        r.invRef,
        {
          inventoryId: r.invId,
          accountId: accountId(),
          depotId: depot.depotId,
          productId: r.productId,
          stockQuantity: stockAfter,
          minStockAlert: roundQty(prodData.minStockAlert || 10),
          updatedAt: now,
        },
        { merge: true }
      );
      tx.update(r.prodRef, {
        totalGlobalStock: nextGlobal,
        hasImage: Boolean(prodData.hasImage),
        updatedAt: now,
      });

      totalUnits = roundQty(totalUnits + qty);
      txnItems.push({
        productId: r.productId,
        productName: prodData.name,
        categoryName: prodData.categoryName || "",
        sku: prodData.sku || "",
        unit: prodData.unit || "Units",
        quantity: qty,
        stockBefore,
        stockAfter,
      });
    }

    const monthLbl = new Date(now).toLocaleString("en-IN", { month: "long", year: "numeric" });
    const txnPayload = {
      txnId,
      accountId: accountId(),
      transactionCode: code,
      txnType: mode,
      depotId: depot.depotId,
      depotName: depot.name,
      billNumber: billNumber.trim(),
      challanNumber: challanNumber.trim(),
      comment: comment.trim() || null,
      monthLabel: monthLbl,
      totalItems: txnItems.length,
      totalUnits,
      createdByUid: state.user.uid,
      createdByUsername: state.user.username,
      createdAt: now,
      items: txnItems,
    };

    tx.set(doc(db, "transactions", txnId), txnPayload);
    tx.set(doc(db, "audit_logs", makeId("log")), {
      logId: makeId("audit"),
      accountId: accountId(),
      action: `TRANSACTION_${mode}`,
      actorUid: state.user.uid,
      actorUsername: state.user.username,
      entityType: "TRANSACTION",
      entityId: txnId,
      details: `${mode} ${totalUnits} units in ${depot.name} (${code})`,
      createdAt: now,
    });

    return txnPayload;
  });

  state.cart.items.clear();
  state.cart.mode = null;
  await Promise.all([loadCatalog(), loadTransactions()]);
  await syncSystemStatusCount(1, 0, 0);
  showReceiptModal(createdTxn);
}

// ---------- Admin Product & Depot CRUD ----------
async function compressBrowserImage(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("Could not read selected image"));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error("Unsupported image format"));
      img.onload = () => {
        const maxEdge = 800;
        let { width, height } = img;
        if (Math.max(width, height) > maxEdge) {
          const ratio = maxEdge / Math.max(width, height);
          width = Math.max(1, Math.round(width * ratio));
          height = Math.max(1, Math.round(height * ratio));
        }
        const canvas = document.createElement("canvas");
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext("2d");
        ctx.drawImage(img, 0, 0, width, height);

        let quality = 0.78;
        let base64 = "";
        let byteSize = 0;
        do {
          const dataUrl = canvas.toDataURL("image/jpeg", quality);
          base64 = dataUrl.split(",")[1];
          byteSize = Math.ceil((base64.length * 3) / 4);
          quality -= 0.08;
        } while (byteSize > 420000 && quality >= 0.42);

        resolve({ base64, byteSize });
      };
      img.src = reader.result;
    };
    reader.readAsDataURL(file);
  });
}

async function saveProductForm(payload) {
  const now = Date.now();
  const depot = activeDepot();
  const cat = state.categories.find((c) => c.categoryId === payload.categoryId);
  const skuClean = (payload.sku || `SKU-${now.toString(36).toUpperCase().slice(-5)}`).trim();
  const skuLower = skuClean.toLowerCase();

  const dup = state.products.find(
    (p) => p.skuLower === skuLower && p.productId !== payload.editingProductId
  );
  if (dup) throw new Error(`SKU "${skuClean}" already exists on "${dup.name}".`);

  if (payload.editingProductId) {
    const prodRef = doc(db, "products", payload.editingProductId);
    const hasNewImg = Boolean(payload.imageBase64);
    await updateDoc(prodRef, {
      categoryId: payload.categoryId,
      categoryName: cat ? cat.name : "",
      name: payload.name.trim(),
      sku: skuClean,
      skuLower,
      brand: payload.brand.trim() || null,
      sizeSpec: payload.sizeSpec.trim() || null,
      unit: payload.unit.trim() || "Boxes",
      minStockAlert: payload.minStockAlert,
      ...(hasNewImg ? { hasImage: true } : {}),
      updatedAt: now,
    });
    if (hasNewImg) {
      await setDoc(doc(db, "product_images", payload.editingProductId), {
        productId: payload.editingProductId,
        accountId: accountId(),
        contentType: "image/jpeg",
        imageBase64: payload.imageBase64,
        sizeBytes: payload.imageSize,
        updatedAt: now,
      });
      state.imageCache.set(payload.editingProductId, `data:image/jpeg;base64,${payload.imageBase64}`);
    }
  } else {
    const productId = makeId("prod");
    const opening = roundQty(Math.max(0, payload.openingStock || 0));
    const hasImg = Boolean(payload.imageBase64);

    await setDoc(doc(db, "products", productId), {
      productId,
      accountId: accountId(),
      categoryId: payload.categoryId,
      categoryName: cat ? cat.name : "",
      name: payload.name.trim(),
      sku: skuClean,
      skuLower,
      brand: payload.brand.trim() || null,
      sizeSpec: payload.sizeSpec.trim() || null,
      unit: payload.unit.trim() || "Boxes",
      minStockAlert: roundQty(payload.minStockAlert),
      totalGlobalStock: opening,
      hasImage: hasImg,
      active: true,
      createdBy: state.user.uid,
      createdAt: now,
      updatedAt: now,
    });

    const batch = writeBatch(db);
    for (const d of state.depots) {
      const invId = `${d.depotId}__${productId}`;
      const qty = depot && d.depotId === depot.depotId ? opening : 0;
      batch.set(doc(db, "depot_inventory", invId), {
        inventoryId: invId,
        accountId: accountId(),
        depotId: d.depotId,
        productId,
        stockQuantity: qty,
        minStockAlert: roundQty(payload.minStockAlert),
        updatedAt: now,
      });
    }
    if (hasImg) {
      batch.set(doc(db, "product_images", productId), {
        productId,
        accountId: accountId(),
        contentType: "image/jpeg",
        imageBase64: payload.imageBase64,
        sizeBytes: payload.imageSize,
        updatedAt: now,
      });
      state.imageCache.set(productId, `data:image/jpeg;base64,${payload.imageBase64}`);
    }
    if (opening > 0 && depot) {
      const txnId = makeId("txn");
      batch.set(doc(db, "transactions", txnId), {
        txnId,
        accountId: accountId(),
        transactionCode: `OPEN-${now.toString(36).toUpperCase().slice(-5)}`,
        txnType: "ADD",
        depotId: depot.depotId,
        depotName: depot.name,
        billNumber: "OPENING",
        challanNumber: "INIT",
        comment: "Opening stock on product creation",
        monthLabel: new Date(now).toLocaleString("en-IN", { month: "long", year: "numeric" }),
        totalItems: 1,
        totalUnits: opening,
        createdByUid: state.user.uid,
        createdByUsername: state.user.username,
        createdAt: now,
        items: [
          {
            productId,
            productName: payload.name.trim(),
            categoryName: cat ? cat.name : "",
            sku: skuClean,
            unit: payload.unit.trim() || "Boxes",
            quantity: opening,
            stockBefore: 0,
            stockAfter: opening,
          },
        ],
      });
    }
    await batch.commit();
    await syncSystemStatusCount();
  }

  await Promise.all([loadCatalog(), loadTransactions()]);
}

async function deleteProductAdmin(product) {
  if (!isAdmin()) return;
  const hasTxns = state.transactions.some((tx) =>
    Array.isArray(tx.items) && tx.items.some((i) => i.productId === product.productId)
  );
  if (hasTxns) {
    await updateDoc(doc(db, "products", product.productId), {
      active: false,
      updatedAt: Date.now(),
    });
  } else {
    const batch = writeBatch(db);
    batch.delete(doc(db, "products", product.productId));
    for (const d of state.depots) {
      batch.delete(doc(db, "depot_inventory", `${d.depotId}__${product.productId}`));
    }
    if (product.hasImage) {
      batch.delete(doc(db, "product_images", product.productId));
    }
    await batch.commit();
  }
  state.cart.items.delete(product.productId);
  if (state.cart.items.size === 0) state.cart.mode = null;
  await loadCatalog();
  await syncSystemStatusCount();
}

async function createDepotAdmin(name, code, location) {
  if (!isAdmin()) return;
  const now = Date.now();
  const depotId = makeId("depot");
  const cleanCode = code.trim().toUpperCase();
  if (state.depots.some((d) => String(d.code).toUpperCase() === cleanCode)) {
    throw new Error(`Depot code "${cleanCode}" already exists.`);
  }
  const batch = writeBatch(db);
  batch.set(doc(db, "depots", depotId), {
    depotId,
    accountId: accountId(),
    name: name.trim(),
    code: cleanCode,
    location: location.trim(),
    defaultDepot: false,
    displayOrder: state.depots.length + 1,
    active: true,
    createdBy: state.user.uid,
    createdAt: now,
    updatedAt: now,
  });
  for (const p of state.products) {
    const invId = `${depotId}__${p.productId}`;
    batch.set(doc(db, "depot_inventory", invId), {
      inventoryId: invId,
      accountId: accountId(),
      depotId,
      productId: p.productId,
      stockQuantity: 0,
      minStockAlert: roundQty(p.minStockAlert || 10),
      updatedAt: now,
    });
  }
  await batch.commit();
  state.selectedDepotId = depotId;
  localStorage.setItem("weldstock_depot_id", depotId);
  await loadCatalog();
  await syncSystemStatusCount();
}

// ---------- Modals ----------
function openModal(title, bodyHtml, onMount) {
  const modalRoot = document.getElementById("modalRoot");
  modalRoot.innerHTML = `
    <div class="modal-backdrop" id="modalBackdrop">
      <div class="modal-card">
        <div class="modal-head">
          <h3 style="font-size:18px;font-weight:800;">${escapeHtml(title)}</h3>
          <button class="btn btn-outline btn-sm" id="modalCloseBtn" type="button">✕</button>
        </div>
        <div id="modalBody">${bodyHtml}</div>
      </div>
    </div>`;
  modalRoot.classList.remove("hidden");
  document.getElementById("modalCloseBtn").onclick = closeModal;
  document.getElementById("modalBackdrop").onclick = (e) => {
    if (e.target.id === "modalBackdrop") closeModal();
  };
  if (onMount) onMount();
}

function closeModal() {
  const modalRoot = document.getElementById("modalRoot");
  modalRoot.innerHTML = "";
  modalRoot.classList.add("hidden");
  state.pendingImageBase64 = null;
  state.pendingImageSize = 0;
  state.editingProductId = null;
}

function showProductFormModal(product = null) {
  state.editingProductId = product ? product.productId : null;
  state.pendingImageBase64 = null;
  state.pendingImageSize = 0;

  const catOptions = state.categories
    .map(
      (c) =>
        `<option value="${escapeHtml(c.categoryId)}" ${
          product?.categoryId === c.categoryId ? "selected" : ""
        }>${escapeHtml(c.name)}</option>`
    )
    .join("");

  const html = `
    <div id="prodFormErr" class="alert alert-error hidden"></div>
    <form id="prodForm">
      <div class="field">
        <label>Category *</label>
        <select class="select" id="pfCat" required>${catOptions}</select>
      </div>
      <div class="field">
        <label>Product Name *</label>
        <input class="input" id="pfName" value="${escapeHtml(product?.name || "")}" placeholder="e.g. Mangalam 6013" required />
      </div>
      <div class="grid-2" style="gap:10px;">
        <div class="field">
          <label>SKU Code</label>
          <input class="input" id="pfSku" value="${escapeHtml(product?.sku || "")}" placeholder="Auto if blank" />
        </div>
        <div class="field">
          <label>Unit *</label>
          <input class="input" id="pfUnit" value="${escapeHtml(product?.unit || "Boxes")}" required />
        </div>
      </div>
      <div class="grid-2" style="gap:10px;">
        <div class="field">
          <label>Brand</label>
          <input class="input" id="pfBrand" value="${escapeHtml(product?.brand || "")}" placeholder="e.g. ESAB / Ador" />
        </div>
        <div class="field">
          <label>Size / Spec</label>
          <input class="input" id="pfSpec" value="${escapeHtml(product?.sizeSpec || "")}" placeholder="3.15mm x 350mm" />
        </div>
      </div>
      <div class="grid-2" style="gap:10px;">
        <div class="field">
          <label>Min Stock Alert *</label>
          <input class="input" type="number" min="0" step="any" id="pfMinAlert" value="${roundQty(product?.minStockAlert ?? 15)}" required />
        </div>
        ${
          product
            ? ""
            : `<div class="field">
                <label>Opening Stock (${escapeHtml(activeDepot()?.code || "")})</label>
                <input class="input" type="number" min="0" step="any" id="pfOpening" value="0" />
              </div>`
        }
      </div>
      <div class="field">
        <label>Product Photo (Optional — compressed &lt; 420 KB)</label>
        <input class="input" type="file" accept="image/*" id="pfPhoto" />
        <div id="pfPhotoStatus" style="font-size:12px;color:var(--slate-600);"></div>
      </div>
      <div style="display:flex;justify-content:flex-end;gap:10px;margin-top:8px;">
        <button type="button" class="btn btn-outline" id="pfCancelBtn">Cancel</button>
        <button type="submit" class="btn btn-primary" id="pfSaveBtn">${product ? "Save Changes" : "Create Product"}</button>
      </div>
    </form>`;

  openModal(product ? "Edit Product" : "Add New Product", html, () => {
    document.getElementById("pfCancelBtn").onclick = closeModal;
    document.getElementById("pfPhoto").onchange = async (e) => {
      const file = e.target.files?.[0];
      if (!file) return;
      const status = document.getElementById("pfPhotoStatus");
      status.textContent = "Compressing image...";
      try {
        const res = await compressBrowserImage(file);
        state.pendingImageBase64 = res.base64;
        state.pendingImageSize = res.byteSize;
        status.textContent = `Ready (${Math.round(res.byteSize / 1024)} KB JPEG)`;
      } catch (err) {
        status.textContent = err.message;
      }
    };
    document.getElementById("prodForm").onsubmit = async (e) => {
      e.preventDefault();
      const errBox = document.getElementById("prodFormErr");
      const btn = document.getElementById("pfSaveBtn");
      errBox.classList.add("hidden");
      btn.disabled = true;
      btn.textContent = "Saving...";
      try {
        await saveProductForm({
          editingProductId: state.editingProductId,
          categoryId: document.getElementById("pfCat").value,
          name: document.getElementById("pfName").value,
          sku: document.getElementById("pfSku").value,
          unit: document.getElementById("pfUnit").value,
          brand: document.getElementById("pfBrand").value,
          sizeSpec: document.getElementById("pfSpec").value,
          minStockAlert: parseQtyInput(document.getElementById("pfMinAlert").value || "15", 15),
          openingStock: document.getElementById("pfOpening")
            ? parseQtyInput(document.getElementById("pfOpening").value || "0", 0)
            : 0,
          imageBase64: state.pendingImageBase64,
          imageSize: state.pendingImageSize,
        });
        closeModal();
      } catch (err) {
        errBox.textContent = friendlyFirebaseError(err);
        errBox.classList.remove("hidden");
        btn.disabled = false;
        btn.textContent = product ? "Save Changes" : "Create Product";
      }
    };
  });
}

function showAddDepotModal() {
  const html = `
    <div id="depotErr" class="alert alert-error hidden"></div>
    <form id="depotForm">
      <div class="field">
        <label>Depot Name *</label>
        <input class="input" id="dfName" placeholder="e.g. Pune Chakan Depot" required />
      </div>
      <div class="field">
        <label>Short Code *</label>
        <input class="input" id="dfCode" placeholder="e.g. PUN-04" required />
      </div>
      <div class="field">
        <label>Address / MIDC Location *</label>
        <input class="input" id="dfLocation" placeholder="Chakan Industrial Area Phase II" required />
      </div>
      <div style="display:flex;justify-content:flex-end;gap:10px;">
        <button type="button" class="btn btn-outline" id="dfCancel">Cancel</button>
        <button type="submit" class="btn btn-primary" id="dfSave">Create Depot</button>
      </div>
    </form>`;
  openModal("Create Warehouse / Depot", html, () => {
    document.getElementById("dfCancel").onclick = closeModal;
    document.getElementById("depotForm").onsubmit = async (e) => {
      e.preventDefault();
      const errBox = document.getElementById("depotErr");
      const btn = document.getElementById("dfSave");
      btn.disabled = true;
      try {
        await createDepotAdmin(
          document.getElementById("dfName").value,
          document.getElementById("dfCode").value,
          document.getElementById("dfLocation").value
        );
        closeModal();
      } catch (err) {
        errBox.textContent = friendlyFirebaseError(err);
        errBox.classList.remove("hidden");
        btn.disabled = false;
      }
    };
  });
}

function showProductDetailModal(product) {
  const stock = getStock(product.productId);
  const imgUrl = state.imageCache.get(product.productId);
  const depotBreakdownHtml = state.depots
    .map((d) => {
      const q = roundQty(state.allDepotStockMap.get(`${d.depotId}__${product.productId}`) || 0);
      return `<div class="kv-row"><span>Godown: ${escapeHtml(d.name)}</span><strong>${fmtQty(q)} ${escapeHtml(product.unit)}</strong></div>`;
    })
    .join("");
  const html = `
    ${imgUrl ? `<img src="${imgUrl}" style="width:100%;max-height:220px;object-fit:cover;border-radius:14px;margin-bottom:12px;" />` : ""}
    <div class="kv-list" style="margin-bottom:14px;">
      <div class="kv-row"><span>Category</span><strong>${escapeHtml(product.categoryName)}</strong></div>
      <div class="kv-row"><span>SKU</span><strong class="mono">${escapeHtml(product.sku)}</strong></div>
      <div class="kv-row"><span>Brand / Spec</span><strong>${escapeHtml([product.brand, product.sizeSpec].filter(Boolean).join(" • ") || "—")}</strong></div>
      <div class="kv-row"><span>Active Depot Stock</span><strong>${fmtQty(stock)} ${escapeHtml(product.unit)}</strong></div>
      ${depotBreakdownHtml}
      <div class="kv-row"><span>Global All-Godown Total</span><strong>${fmtQty(product.totalGlobalStock || 0)} ${escapeHtml(product.unit)}</strong></div>
      <div class="kv-row"><span>Min Alert Threshold</span><strong>${fmtQty(product.minStockAlert || 0)} ${escapeHtml(product.unit)}</strong></div>
    </div>
    ${
      isAdmin()
        ? `<div style="display:flex;justify-content:space-between;gap:10px;">
             <button class="btn btn-soft-crimson" id="pdDeleteBtn" type="button">Delete Product</button>
             <button class="btn btn-primary" id="pdEditBtn" type="button">Edit Product</button>
           </div>`
        : ""
    }`;

  openModal(product.name, html, () => {
    if (isAdmin()) {
      document.getElementById("pdEditBtn").onclick = () => {
        closeModal();
        showProductFormModal(product);
      };
      document.getElementById("pdDeleteBtn").onclick = async () => {
        if (!confirm(`Delete or archive "${product.name}"?`)) return;
        await deleteProductAdmin(product);
        closeModal();
      };
    }
  });
}

function showReceiptModal(txn) {
  const rows = (txn.items || [])
    .map(
      (i) =>
        `<div class="line-row">
           <span>${escapeHtml(i.productName)} (${escapeHtml(i.sku)})</span>
           <strong>${fmtQty(i.stockBefore)} → ${fmtQty(i.stockAfter)} (${txn.txnType === "ADD" ? "+" : "-"}${fmtQty(i.quantity)})</strong>
         </div>`
    )
    .join("");
  const html = `
    <div class="alert alert-success">Transaction synced to Cloud Firestore!</div>
    <div class="kv-list" style="margin-bottom:12px;">
      <div class="kv-row"><span>Voucher Code</span><strong class="mono">${escapeHtml(txn.transactionCode)}</strong></div>
      <div class="kv-row"><span>Type</span><strong>${escapeHtml(txn.txnType)}</strong></div>
      <div class="kv-row"><span>Depot</span><strong>${escapeHtml(txn.depotName)}</strong></div>
      <div class="kv-row"><span>Bill / Challan</span><strong>${escapeHtml(txn.billNumber)} / ${escapeHtml(txn.challanNumber)}</strong></div>
      ${txn.comment ? `<div class="kv-row"><span>Comment</span><strong>${escapeHtml(txn.comment)}</strong></div>` : ""}
    </div>
    <div class="line-items">${rows}</div>
    <div style="display:flex;justify-content:flex-end;margin-top:14px;">
      <button class="btn btn-primary" id="rcDoneBtn">Done</button>
    </div>`;
  openModal("Stock Movement Receipt", html, () => {
    document.getElementById("rcDoneBtn").onclick = () => {
      state.tab = "catalog";
      closeModal();
      renderAll();
    };
  });
}

async function showTeamModal() {
  if (!isAdmin()) return;
  const acctId = accountId();
  let teamMembers = [];
  try {
    const snap = await getDocs(query(collection(db, "users"), where("accountId", "==", acctId)));
    teamMembers = snap.docs.map((d) => d.data()).sort((a, b) => String(a.username).localeCompare(String(b.username)));
  } catch (err) {
    teamMembers = state.user ? [state.user] : [];
  }
  const rowsHtml = teamMembers
    .map(
      (u) => `<div class="kv-row">
        <div>
          <strong>${escapeHtml(u.fullName || u.username)}</strong>
          <div style="font-size:12px;color:var(--slate-600);" class="mono">${escapeHtml(u.username)} • ${escapeHtml(u.email)}</div>
        </div>
        <span class="pill ${u.role === "ROLE_ADMIN" ? "warming" : "online"}">${u.role === "ROLE_ADMIN" ? "ADMIN" : "OPERATOR"}</span>
      </div>`
    )
    .join("");
  const html = `
    <div style="margin-bottom:14px;">
      <h4 style="font-size:14px;margin-bottom:8px;">Active Users — ${escapeHtml(state.account?.name || "Company")}</h4>
      <div class="kv-list">${rowsHtml}</div>
    </div>
    <hr style="border:none;border-top:1px solid var(--border);margin:14px 0;" />
    <h4 style="font-size:14px;margin-bottom:8px;">Add Team User</h4>
    <div id="teamErr" class="alert alert-error hidden"></div>
    <form id="teamAddForm">
      <div class="grid-2" style="gap:10px;">
        <div class="field">
          <label>Full Name *</label>
          <input class="input" id="tmFull" placeholder="e.g. Rajesh" required />
        </div>
        <div class="field">
          <label>Username *</label>
          <input class="input" id="tmUser" placeholder="rajesh" required />
        </div>
      </div>
      <div class="grid-2" style="gap:10px;">
        <div class="field">
          <label>Password (min 6) *</label>
          <input class="input" type="password" id="tmPass" required />
        </div>
        <div class="field">
          <label>Role *</label>
          <select class="select" id="tmRole">
            <option value="ROLE_OPERATOR">Operator (+ ADD / - SELL)</option>
            <option value="ROLE_ADMIN">Admin (Full Access)</option>
          </select>
        </div>
      </div>
      <div style="display:flex;justify-content:flex-end;gap:10px;">
        <button type="button" class="btn btn-outline" id="tmCloseBtn">Close</button>
        <button type="submit" class="btn btn-primary" id="tmAddBtn">Create User</button>
      </div>
    </form>`;

  openModal("Company Team Management", html, () => {
    document.getElementById("tmCloseBtn").onclick = closeModal;
    document.getElementById("teamAddForm").onsubmit = async (e) => {
      e.preventDefault();
      const errBox = document.getElementById("teamErr");
      const btn = document.getElementById("tmAddBtn");
      errBox.classList.add("hidden");
      btn.disabled = true;
      btn.textContent = "Creating...";
      try {
        const cleanUser = document.getElementById("tmUser").value.trim().toLowerCase();
        if (!/^[a-z0-9_.-]{3,32}$/.test(cleanUser)) {
          throw new Error("Username must be 3-32 characters (letters, digits, ., _, -).");
        }
        const email = `${cleanUser}@weldstock.app`;
        const secondaryApp = initializeApp(firebaseConfig, `teamWorker_${Date.now()}`);
        const secAuth = getAuth(secondaryApp);
        try {
          const cred = await createUserWithEmailAndPassword(secAuth, email, document.getElementById("tmPass").value);
          const now = Date.now();
          await setDoc(doc(db, "users", cred.user.uid), {
            uid: cred.user.uid,
            username: cleanUser,
            email,
            fullName: document.getElementById("tmFull").value.trim(),
            businessName: state.account?.name || state.user.businessName || "Salasar Enterprises",
            accountId: acctId,
            role: document.getElementById("tmRole").value,
            active: true,
            createdAt: now,
            updatedAt: now,
          });
          await signOut(secAuth);
        } finally {
          await deleteApp(secondaryApp).catch(() => {});
        }
        closeModal();
        showTeamModal();
      } catch (ex) {
        errBox.textContent = friendlyFirebaseError(ex);
        errBox.classList.remove("hidden");
        btn.disabled = false;
        btn.textContent = "Create User";
      }
    };
  });
}

function showQuantityPrompt(product) {
  const mode = state.cart.mode || "ADD";
  const cur = state.cart.items.get(product.productId) || 1;
  const maxAllowed = mode === "SELL" ? getStock(product.productId) : 99999;
  const html = `
    <form id="qtyForm">
      <div class="field">
        <label>${escapeHtml(product.name)} (${mode} quantity, ${escapeHtml(product.unit)})</label>
        <input class="input" type="number" step="any" id="qfInput" min="0" max="${maxAllowed}" value="${cur}" required />
      </div>
      <div style="display:flex;justify-content:flex-end;gap:10px;">
        <button type="button" class="btn btn-outline" id="qfCancel">Cancel</button>
        <button type="submit" class="btn btn-primary">Apply</button>
      </div>
    </form>`;
  openModal("Set Quantity", html, () => {
    document.getElementById("qfCancel").onclick = closeModal;
    document.getElementById("qtyForm").onsubmit = (e) => {
      e.preventDefault();
      const val = parseQtyInput(document.getElementById("qfInput").value || "0", 0);
      closeModal();
      tryAddOrUpdateCart(product.productId, mode, val, true);
    };
  });
}

// ---------- Renderers ----------
function renderAll() {
  const brandTitle = document.getElementById("brandTitleText");
  const brandMark = document.getElementById("brandMark");
  if (state.user && (state.account?.name || state.user?.businessName)) {
    const cname = state.account?.name || state.user.businessName;
    if (brandTitle) brandTitle.textContent = cname;
    if (brandMark) {
      const words = String(cname).trim().split(/\s+/);
      brandMark.textContent = words.length >= 2 ? (words[0][0] + words[1][0]).toUpperCase() : cname.slice(0, 2).toUpperCase();
    }
  } else {
    if (brandTitle) brandTitle.textContent = "WeldStock Inventory";
    if (brandMark) brandMark.textContent = "WS";
  }
  document.getElementById("brandSubText").textContent = t("brandSub");
  document.getElementById("langToggleBtn").textContent = state.lang === "en" ? "हिन्दी" : "English";

  const authView = document.getElementById("authSection");
  const appView = document.getElementById("appSection");
  const userControls = document.getElementById("userTopControls");

  if (!state.user) {
    authView.classList.remove("hidden");
    appView.classList.add("hidden");
    userControls.classList.add("hidden");
    document.getElementById("stickyCart").classList.add("hidden");
    renderDownloadsPortal("downloadsAuthHost");
    renderDownloadsHealthPanel();
    return;
  }

  authView.classList.add("hidden");
  appView.classList.remove("hidden");
  userControls.classList.remove("hidden");
  document.getElementById("userChip").textContent = `${state.user.fullName || state.user.username} • ${
    isAdmin() ? "ADMIN" : "OPERATOR"
  }`;
  document.getElementById("logoutBtn").textContent = t("logout");

  // Update tab labels & active states
  const cartCount = state.cart.items.size;
  document.getElementById("tabCatalog").textContent = t("navCatalog");
  document.getElementById("tabCart").textContent = cartCount > 0 ? `${t("navCart")} (${cartCount})` : t("navCart");
  document.getElementById("tabLedger").textContent = t("navLedger");
  document.getElementById("tabDownloads").textContent = t("navDownloads");

  document.querySelectorAll(".nav-tab").forEach((b) => {
    b.classList.toggle("active", b.dataset.tab === state.tab);
  });

  document.getElementById("viewCatalog").classList.toggle("hidden", state.tab !== "catalog");
  document.getElementById("viewCart").classList.toggle("hidden", state.tab !== "cart");
  document.getElementById("viewLedger").classList.toggle("hidden", state.tab !== "ledger");
  document.getElementById("viewDownloads").classList.toggle("hidden", state.tab !== "downloads");

  if (state.tab === "catalog") renderCatalog();
  if (state.tab === "cart") renderCartView();
  if (state.tab === "ledger") renderLedger();
  if (state.tab === "downloads") {
    renderDownloadsPortal("downloadsAppHost");
    renderDownloadsHealthPanel();
  }
  renderCartStickyBar();
}

function renderCatalog() {
  const depot = activeDepot();
  document.getElementById("activeDepotTitle").textContent = depot
    ? `${t("activeDepot")}: ${depot.name} (${depot.code})`
    : t("activeDepot");
  document.getElementById("activeDepotLoc").textContent = depot?.location || "";

  const addDepotBtn = document.getElementById("btnAddDepot");
  addDepotBtn.textContent = t("addDepot");
  addDepotBtn.classList.toggle("hidden", !isAdmin());
  const manageTeamBtn = document.getElementById("btnManageTeam");
  if (manageTeamBtn) manageTeamBtn.classList.toggle("hidden", !isAdmin());
  document.getElementById("btnAddProduct").textContent = t("addProduct");
  document.getElementById("searchInput").placeholder = t("searchPlaceholder");

  document.getElementById("depotChips").innerHTML = state.depots
    .map(
      (d) =>
        `<button type="button" class="depot-chip ${d.depotId === state.selectedDepotId ? "active" : ""}" data-depot-id="${escapeHtml(
          d.depotId
        )}">${escapeHtml(d.code)} • ${escapeHtml(d.name)}</button>`
    )
    .join("");

  document.querySelectorAll("[data-depot-id]").forEach((btn) => {
    btn.onclick = async () => {
      const nextId = btn.dataset.depotId;
      if (nextId === state.selectedDepotId) return;
      state.selectedDepotId = nextId;
      localStorage.setItem("weldstock_depot_id", nextId);
      state.cart.items.clear();
      state.cart.mode = null;
      await loadDepotStock();
      renderAll();
    };
  });

  // KPI strip
  const totalUnits = roundQty(state.products.reduce((acc, p) => acc + getStock(p.productId), 0));
  const lowCount = state.products.filter((p) => getStock(p.productId) <= roundQty(p.minStockAlert || 0)).length;
  document.getElementById("kpiSkus").textContent = state.products.length;
  document.getElementById("kpiUnits").textContent = fmtQty(totalUnits);
  document.getElementById("kpiLow").textContent = lowCount;
  document.getElementById("kpiTxns").textContent = state.transactions.length.toLocaleString("en-IN");
  document.getElementById("kpiSkusLbl").textContent = t("kpiSkus");
  document.getElementById("kpiUnitsLbl").textContent = t("kpiUnits");
  document.getElementById("kpiLowLbl").textContent = t("kpiLow");
  document.getElementById("kpiTxnsLbl").textContent = t("kpiTxns");

  // Categories
  const countsByCat = new Map();
  for (const p of state.products) {
    const prev = countsByCat.get(p.categoryId) || { skus: 0, units: 0 };
    prev.skus += 1;
    prev.units = roundQty(prev.units + getStock(p.productId));
    countsByCat.set(p.categoryId, prev);
  }

  document.getElementById("categoryGrid").innerHTML =
    `<button type="button" class="cat-card ${!state.selectedCategoryId ? "active" : ""}" data-cat-filter="">
       <div class="cat-icon" style="background:var(--emerald);">📦</div>
       <div class="cat-name">${t("allCategories")}</div>
       <div class="cat-meta">${state.products.length} SKUs • ${fmtQty(totalUnits)} units</div>
     </button>` +
    state.categories
      .map((c) => {
        const stats = countsByCat.get(c.categoryId) || { skus: 0, units: 0 };
        const icon = CAT_ICONS[c.iconKey] || "⚡";
        return `<button type="button" class="cat-card ${
          state.selectedCategoryId === c.categoryId ? "active" : ""
        }" data-cat-filter="${escapeHtml(c.categoryId)}">
          <div class="cat-icon" style="background:${escapeHtml(c.accentColorHex || "#0C831F")};">${icon}</div>
          <div class="cat-name">${escapeHtml(c.name)}</div>
          <div class="cat-meta">${stats.skus} SKUs • ${fmtQty(stats.units)} units</div>
        </button>`;
      })
      .join("");

  document.querySelectorAll("[data-cat-filter]").forEach((btn) => {
    btn.onclick = () => {
      state.selectedCategoryId = btn.dataset.catFilter;
      renderCatalog();
    };
  });

  // Products
  const q = state.searchQuery.trim().toLowerCase();
  const filtered = state.products.filter((p) => {
    if (state.selectedCategoryId && p.categoryId !== state.selectedCategoryId) return false;
    if (!q) return true;
    return [p.name, p.sku, p.brand, p.categoryName, p.sizeSpec]
      .filter(Boolean)
      .some((v) => String(v).toLowerCase().includes(q));
  });

  const grid = document.getElementById("productGrid");
  if (filtered.length === 0) {
    grid.innerHTML = `<div class="card" style="grid-column:1/-1;text-align:center;color:var(--slate-600);">No matching products found in ${escapeHtml(
      depot?.name || "this depot"
    )}.</div>`;
    return;
  }

  grid.innerHTML = filtered
    .map((p) => {
      const stock = getStock(p.productId);
      const badgeCls = stock <= 0 ? "zero" : stock <= Number(p.minStockAlert || 0) ? "low" : "healthy";
      const inCartQty = state.cart.items.get(p.productId) || 0;
      const cachedImg = state.imageCache.get(p.productId);
      const thumbImg = cachedImg
        ? `<img data-prod-img="${escapeHtml(p.productId)}" src="${cachedImg}" alt="" />`
        : `<img data-prod-img="${escapeHtml(p.productId)}" class="hidden" alt="" />`;

      const controls =
        inCartQty > 0
          ? `<div class="stepper ${state.cart.mode === "SELL" ? "sell" : "add"}">
               <button type="button" data-dec-id="${escapeHtml(p.productId)}">−</button>
               <span data-qty-badge="${escapeHtml(p.productId)}">${state.cart.mode} • ${inCartQty}</span>
               <button type="button" data-inc-id="${escapeHtml(p.productId)}">+</button>
             </div>`
          : `<div class="action-pair">
               <button type="button" class="btn btn-soft-emerald btn-sm" data-add-id="${escapeHtml(p.productId)}">${t("addBtn")}</button>
               <button type="button" class="btn btn-soft-crimson btn-sm" data-sell-id="${escapeHtml(p.productId)}" ${
                 stock <= 0 ? "disabled" : ""
               }>${t("sellBtn")}</button>
             </div>`;

      return `<article class="product-card">
        <div class="product-thumb" data-detail-id="${escapeHtml(p.productId)}">
          ${thumbImg}
          <div data-prod-placeholder="${escapeHtml(p.productId)}" class="${cachedImg ? "hidden" : ""}" style="font-size:34px;">📦</div>
          <span class="stock-badge ${badgeCls}">${fmtQty(stock)} ${escapeHtml(p.unit)}</span>
        </div>
        <div class="product-title" data-detail-id="${escapeHtml(p.productId)}">${escapeHtml(p.name)}</div>
        <div class="product-sub">${escapeHtml([p.brand, p.sizeSpec].filter(Boolean).join(" • ") || p.categoryName)}</div>
        <div class="product-sku">${escapeHtml(p.sku)}</div>
        ${controls}
      </article>`;
    })
    .join("");

  grid.querySelectorAll("[data-detail-id]").forEach((el) => {
    el.onclick = () => {
      const prod = state.products.find((p) => p.productId === el.dataset.detailId);
      if (prod) showProductDetailModal(prod);
    };
  });
  grid.querySelectorAll("[data-add-id]").forEach((el) => {
    el.onclick = () => tryAddOrUpdateCart(el.dataset.addId, "ADD", 1, false);
  });
  grid.querySelectorAll("[data-sell-id]").forEach((el) => {
    el.onclick = () => tryAddOrUpdateCart(el.dataset.sellId, "SELL", 1, false);
  });
  grid.querySelectorAll("[data-inc-id]").forEach((el) => {
    el.onclick = () => tryAddOrUpdateCart(el.dataset.incId, state.cart.mode || "ADD", 1, false);
  });
  grid.querySelectorAll("[data-dec-id]").forEach((el) => {
    el.onclick = () => tryAddOrUpdateCart(el.dataset.decId, state.cart.mode || "ADD", -1, false);
  });
  grid.querySelectorAll("[data-qty-badge]").forEach((el) => {
    el.onclick = () => {
      const prod = state.products.find((p) => p.productId === el.dataset.qtyBadge);
      if (prod) showQuantityPrompt(prod);
    };
  });
}

function renderCartStickyBar() {
  const bar = document.getElementById("stickyCart");
  if (!state.user || state.cart.items.size === 0 || state.tab === "cart") {
    bar.classList.add("hidden");
    return;
  }
  const units = roundQty(Array.from(state.cart.items.values()).reduce((a, b) => a + b, 0));
  bar.className = `sticky-cart ${state.cart.mode === "SELL" ? "sell" : "add"}`;
  document.getElementById("stickySummary").textContent = `${state.cart.mode} Batch • ${state.cart.items.size} items (${fmtQty(units)} units)`;
  document.getElementById("stickyReviewBtn").onclick = () => {
    state.tab = "cart";
    renderAll();
  };
}

function renderCartView() {
  const host = document.getElementById("cartContainer");
  if (state.cart.items.size === 0) {
    host.innerHTML = `<div class="card" style="text-align:center;padding:34px;">
      <h3 style="margin-bottom:8px;">Your Cart is Empty</h3>
      <p style="color:var(--slate-600);margin-bottom:14px;">Select <strong>${t("addBtn")}</strong> or <strong>${t(
      "sellBtn"
    )}</strong> on products in Catalog to begin a voucher.</p>
      <button class="btn btn-primary" id="btnBackToCatalog" type="button">Browse Catalog</button>
    </div>`;
    document.getElementById("btnBackToCatalog").onclick = () => {
      state.tab = "catalog";
      renderAll();
    };
    return;
  }

  const depot = activeDepot();
  const mode = state.cart.mode;
  let rowsHtml = "";
  let totalUnits = 0;

  for (const [productId, qty] of state.cart.items.entries()) {
    const p = state.products.find((x) => x.productId === productId);
    if (!p) continue;
    totalUnits = roundQty(totalUnits + qty);
    const stock = getStock(productId);
    rowsHtml += `<div class="kv-row" style="align-items:center;">
      <div>
        <strong>${escapeHtml(p.name)}</strong>
        <div style="font-size:12px;color:var(--slate-600);">${escapeHtml(p.sku)} • In Depot: ${fmtQty(stock)} ${escapeHtml(p.unit)}</div>
      </div>
      <div class="stepper ${mode === "SELL" ? "sell" : "add"}" style="min-width:130px;margin:0;">
        <button type="button" data-cart-dec="${escapeHtml(productId)}">−</button>
        <span>${fmtQty(qty)}</span>
        <button type="button" data-cart-inc="${escapeHtml(productId)}">+</button>
      </div>
    </div>`;
  }

  host.innerHTML = `
    <div class="grid-2">
      <section class="card">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px;">
          <div>
            <h3>${mode === "ADD" ? "Stock-In Batch (ADD)" : "Dispatch Batch (SELL)"}</h3>
            <div style="font-size:12px;color:var(--slate-600);">Depot: ${escapeHtml(depot?.name || "")} • ${fmtQty(totalUnits)} total units</div>
          </div>
          <button type="button" class="btn btn-outline btn-sm" id="btnClearCart">${t("clearCart")}</button>
        </div>
        <div class="kv-list">${rowsHtml}</div>
      </section>
      <section class="card">
        <h3 style="margin-bottom:12px;">Voucher Details</h3>
        <div id="checkoutErr" class="alert alert-error hidden"></div>
        <form id="checkoutForm">
          <div class="field">
            <label>${t("billNumber")}</label>
            <input class="input" id="coBill" placeholder="e.g. INV-2026-101" required />
          </div>
          <div class="field">
            <label>${t("challanNumber")}</label>
            <input class="input" id="coChallan" placeholder="e.g. CH-2026-88" required />
          </div>
          <div class="field">
            <label>${t("commentLabel")}</label>
            <textarea class="textarea" id="coComment" rows="3" placeholder="Supplier / Party / Truck number"></textarea>
          </div>
          <button type="submit" class="btn ${mode === "SELL" ? "btn-crimson" : "btn-primary"}" style="width:100%;" id="coSubmitBtn">
            ${mode === "SELL" ? t("submitSell") : t("submitAdd")}
          </button>
        </form>
      </section>
    </div>`;

  document.getElementById("btnClearCart").onclick = () => {
    state.cart.items.clear();
    state.cart.mode = null;
    renderAll();
  };
  host.querySelectorAll("[data-cart-inc]").forEach((b) => {
    b.onclick = () => tryAddOrUpdateCart(b.dataset.cartInc, mode, 1, false);
  });
  host.querySelectorAll("[data-cart-dec]").forEach((b) => {
    b.onclick = () => tryAddOrUpdateCart(b.dataset.cartDec, mode, -1, false);
  });
  document.getElementById("checkoutForm").onsubmit = async (e) => {
    e.preventDefault();
    const errBox = document.getElementById("checkoutErr");
    const btn = document.getElementById("coSubmitBtn");
    errBox.classList.add("hidden");
    btn.disabled = true;
    btn.textContent = "Submitting to Firestore...";
    try {
      await submitCartCheckout(
        document.getElementById("coBill").value,
        document.getElementById("coChallan").value,
        document.getElementById("coComment").value
      );
    } catch (err) {
      errBox.textContent = friendlyFirebaseError(err);
      errBox.classList.remove("hidden");
      btn.disabled = false;
      btn.textContent = mode === "SELL" ? t("submitSell") : t("submitAdd");
    }
  };
}

function renderLedger() {
  const depotFilter = document.getElementById("ledgerDepotFilter");
  if (depotFilter) {
    const prevVal = state.ledgerDepotFilter;
    depotFilter.innerHTML = `<option value="">All Depots</option>`;
    for (const d of state.depots) {
      const opt = document.createElement("option");
      opt.value = d.depotId;
      opt.textContent = `${d.code} • ${d.name}`;
      depotFilter.appendChild(opt);
    }
    depotFilter.value = prevVal;
  }

  const monthFilter = document.getElementById("ledgerMonthFilter");
  if (monthFilter) {
    const months = Array.from(new Set(state.transactions.map((t) => t.monthLabel).filter(Boolean)));
    const prevM = state.ledgerMonthFilter;
    monthFilter.innerHTML = `<option value="">All Months</option>`;
    for (const m of months) {
      const opt = document.createElement("option");
      opt.value = m;
      opt.textContent = m;
      monthFilter.appendChild(opt);
    }
    monthFilter.value = prevM;
  }

  const q = state.ledgerSearchQuery.trim().toLowerCase();
  const filtered = state.transactions.filter((tx) => {
    if (state.ledgerDepotFilter && tx.depotId !== state.ledgerDepotFilter) return false;
    if (state.ledgerTypeFilter && tx.txnType !== state.ledgerTypeFilter) return false;
    if (state.ledgerMonthFilter && tx.monthLabel !== state.ledgerMonthFilter) return false;
    if (!q) return true;
    const itemMatch = Array.isArray(tx.items) && tx.items.some((i) =>
      `${i.productName || ""} ${i.sku || ""}`.toLowerCase().includes(q)
    );
    return itemMatch || [tx.billNumber, tx.challanNumber, tx.comment, tx.partyName, tx.transactionCode, tx.depotName]
      .filter(Boolean)
      .some((v) => String(v).toLowerCase().includes(q));
  });

  const sub = document.getElementById("ledgerCountSub");
  if (sub) {
    sub.textContent = `Showing ${Math.min(filtered.length, state.ledgerLimit)} of ${filtered.length} matching transactions (${state.transactions.length} total)`;
  }

  const list = document.getElementById("ledgerList");
  if (filtered.length === 0) {
    list.innerHTML = `<div class="card" style="text-align:center;color:var(--slate-600);padding:32px;">No matching stock movement transactions found.</div>`;
    return;
  }

  const visible = filtered.slice(0, state.ledgerLimit);
  const cardsHtml = visible
    .map((tx) => {
      const itemsHtml = (tx.items || [])
        .map(
          (i) =>
            `<div class="line-row">
              <span>${escapeHtml(i.productName)} (${escapeHtml(i.sku)})</span>
              <strong>${tx.txnType === "ADD" ? "+" : "-"}${fmtQty(i.quantity)} ${escapeHtml(i.unit)} (${fmtQty(i.stockBefore)} → ${fmtQty(i.stockAfter)})</strong>
            </div>`
        )
        .join("");

      return `<article class="ledger-item">
        <div class="ledger-head">
          <div>
            <span class="pill ${tx.txnType === "ADD" ? "online" : "error"}">${escapeHtml(tx.txnType)}</span>
            <strong class="mono" style="margin-left:8px;">${escapeHtml(tx.transactionCode)}</strong>
            <span style="margin-left:8px;font-size:13px;color:var(--slate-600);">${escapeHtml(tx.depotName)}</span>
          </div>
          <div style="font-size:12px;color:var(--slate-600);">
            ${formatDate(tx.createdAt)} • by <strong>${escapeHtml(tx.createdByUsername)}</strong>
          </div>
        </div>
        <div style="font-size:13px;color:var(--slate-600);">
          Bill: <strong>${escapeHtml(tx.billNumber)}</strong> • Challan: <strong>${escapeHtml(tx.challanNumber)}</strong>
          ${tx.monthLabel ? ` • <span>${escapeHtml(tx.monthLabel)}</span>` : ""}
          ${tx.comment ? ` • Note: <em>${escapeHtml(tx.comment)}</em>` : ""}
        </div>
        <div class="line-items">${itemsHtml}</div>
      </article>`;
    })
    .join("");

  const moreBtn = filtered.length > state.ledgerLimit
    ? `<div style="text-align:center;padding:8px 0;">
         <button type="button" class="btn btn-outline" id="btnLedgerLoadMore">Show 60 More (${filtered.length - state.ledgerLimit} remaining)</button>
       </div>`
    : "";

  list.innerHTML = cardsHtml + moreBtn;
  const loadMoreEl = document.getElementById("btnLedgerLoadMore");
  if (loadMoreEl) {
    loadMoreEl.onclick = () => {
      state.ledgerLimit += 60;
      renderLedger();
    };
  }
}

function renderDownloadsHealthPanel() {
  const s = state.cloudStatus;
  document.querySelectorAll("[data-cloud-counts]").forEach((el) => {
    if (state.user) {
      el.textContent = `${state.depots.length} Godowns • ${state.categories.length} Categories • ${state.products.length} SKUs • ${state.transactions.length} Txns`;
    } else {
      el.textContent = s?.status === "UP" ? "Connected (Sign in to view company workspace)" : "Checking...";
    }
  });
  document.querySelectorAll("[data-cloud-latency]").forEach((el) => {
    el.textContent = s?.latencyMs ? `${s.latencyMs} ms` : "—";
  });
}

function renderDownloadsPortal(targetId) {
  const host = document.getElementById(targetId);
  if (!host) return;
  host.innerHTML = `
    <div class="grid-2">
      <section class="card">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;">
          <h3>Mobile App Builds (Android &amp; iOS)</h3>
          <span class="pill online"><span class="dot"></span> Spark Live</span>
        </div>
        <p style="font-size:13px;color:var(--slate-600);margin-bottom:12px;">
          Install the native Android APK or build/download the unsigned iOS IPA directly connected to <strong>weldstock-pushp</strong> (Firebase Auth + Firestore).
        </p>
        <div style="display:grid;gap:10px;margin-bottom:12px;">
          <a class="btn btn-amber" href="downloads/weldstock-inventory-testing.apk" download="weldstock-inventory-testing.apk">
            ⬇ Download Android Testing APK
          </a>
          <a class="btn btn-outline" href="https://github.com/pushpendrarait/weldstock-inventory/actions/workflows/ios-build.yml" target="_blank" rel="noopener">
             iOS Unsigned IPA (GitHub Actions macos-15)
          </a>
        </div>
        <div class="kv-list">
          <div class="kv-row"><span>APK Version</span><strong class="mono" data-apk-ver>v2.0.0-salasar (11.82 MB)</strong></div>
          <div class="kv-row"><span>APK SHA-256</span><strong class="mono" style="font-size:11px;word-break:break-all;" data-apk-sha>b2bf9a7b26a44dfdb17ffb392694e6939e65c4c3df81812386673faadf228088</strong></div>
        </div>
      </section>
      <section class="card">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;">
          <h3>100% Firebase Spark Architecture</h3>
          <button class="btn btn-outline btn-sm" type="button" data-recheck-health>Re-Check</button>
        </div>
        <div class="kv-list">
          <div class="kv-row"><span>Firebase Project</span><strong class="mono">weldstock-pushp</strong></div>
          <div class="kv-row"><span>Database</span><strong>Cloud Firestore (Free Tier Native)</strong></div>
          <div class="kv-row"><span>Auth</span><strong>Firebase Email/Password Auth</strong></div>
          <div class="kv-row"><span>Inventory Stats</span><strong data-cloud-counts>Checking...</strong></div>
          <div class="kv-row"><span>Latency</span><strong data-cloud-latency>—</strong></div>
        </div>
      </section>
    </div>`;

  host.querySelectorAll("[data-recheck-health]").forEach((btn) => {
    btn.onclick = checkCloudHealth;
  });
}

// ---------- Wire Events ----------
function initUiBindings() {
  document.getElementById("langToggleBtn").onclick = () => {
    state.lang = state.lang === "en" ? "hi" : "en";
    localStorage.setItem("weldstock_lang", state.lang);
    renderAll();
  };

  document.getElementById("authTabSignIn").onclick = () => {
    state.authTab = "signin";
    document.getElementById("signInForm").classList.remove("hidden");
    document.getElementById("signUpForm").classList.add("hidden");
    document.getElementById("authTabSignIn").classList.add("active");
    document.getElementById("authTabSignUp").classList.remove("active");
  };

  document.getElementById("authTabSignUp").onclick = () => {
    state.authTab = "signup";
    document.getElementById("signInForm").classList.add("hidden");
    document.getElementById("signUpForm").classList.remove("hidden");
    document.getElementById("authTabSignIn").classList.remove("active");
    document.getElementById("authTabSignUp").classList.add("active");
  };

  document.getElementById("signInForm").onsubmit = async (e) => {
    e.preventDefault();
    const err = document.getElementById("authError");
    const submitBtn = document.getElementById("signInBtn");
    err.classList.add("hidden");
    submitBtn.disabled = true;
    try {
      await handleSignIn(document.getElementById("loginUser").value, document.getElementById("loginPass").value);
    } catch (ex) {
      err.textContent = friendlyFirebaseError(ex);
      err.classList.remove("hidden");
    } finally {
      submitBtn.disabled = false;
    }
  };

  document.getElementById("signUpForm").onsubmit = async (e) => {
    e.preventDefault();
    const err = document.getElementById("authError");
    const submitBtn = document.getElementById("signUpBtn");
    err.classList.add("hidden");
    submitBtn.disabled = true;
    try {
      await handleRegister(
        document.getElementById("regFullName").value,
        document.getElementById("regBusiness").value,
        document.getElementById("regUsername").value,
        document.getElementById("regPassword").value
      );
    } catch (ex) {
      err.textContent = friendlyFirebaseError(ex);
      err.classList.remove("hidden");
    } finally {
      submitBtn.disabled = false;
    }
  };

  document.getElementById("logoutBtn").onclick = () => signOut(auth);

  document.querySelectorAll(".nav-tab").forEach((btn) => {
    btn.onclick = () => {
      state.tab = btn.dataset.tab;
      if (state.tab === "ledger") loadTransactions();
      renderAll();
    };
  });

  document.getElementById("searchInput").oninput = (e) => {
    state.searchQuery = e.target.value;
    renderCatalog();
  };

  document.getElementById("btnAddProduct").onclick = () => showProductFormModal(null);
  document.getElementById("btnAddDepot").onclick = showAddDepotModal;
  const btnManageTeam = document.getElementById("btnManageTeam");
  if (btnManageTeam) btnManageTeam.onclick = showTeamModal;
  document.getElementById("btnRefreshAll").onclick = () => Promise.all([loadCatalog(), loadTransactions()]);

  document.getElementById("ledgerDepotFilter").onchange = (e) => {
    state.ledgerDepotFilter = e.target.value;
    state.ledgerLimit = 60;
    renderLedger();
  };
  document.getElementById("ledgerTypeFilter").onchange = (e) => {
    state.ledgerTypeFilter = e.target.value;
    state.ledgerLimit = 60;
    renderLedger();
  };
  const monthFilterEl = document.getElementById("ledgerMonthFilter");
  if (monthFilterEl) {
    monthFilterEl.onchange = (e) => {
      state.ledgerMonthFilter = e.target.value;
      state.ledgerLimit = 60;
      renderLedger();
    };
  }
  const ledgerSearchEl = document.getElementById("ledgerSearchInput");
  if (ledgerSearchEl) {
    ledgerSearchEl.oninput = (e) => {
      state.ledgerSearchQuery = e.target.value;
      state.ledgerLimit = 60;
      renderLedger();
    };
  }
}

initUiBindings();
checkCloudHealth();

onAuthStateChanged(auth, async (fbUser) => {
  if (!fbUser) {
    state.user = null;
    state.account = null;
    state.depots = [];
    state.products = [];
    state.depotStockMap.clear();
    state.allDepotStockMap.clear();
    state.transactions = [];
    state.cart.items.clear();
    state.cart.mode = null;
    renderAll();
    return;
  }
  await hydrateUserProfile(fbUser);
  await Promise.all([loadCatalog(), loadTransactions()]);
  renderAll();
});
