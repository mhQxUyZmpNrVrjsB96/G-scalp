const admin = require("firebase-admin");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-qscalp-42cf9b6d-4fa8-40c4-8d8b-f8d99a3c1e4d";
const KRAKEN_TICKERS_URL =
  "https://futures.kraken.com/derivatives/api/v3/tickers";
const MOVE_THRESHOLD_PCT = Number(process.env.MOVE_THRESHOLD_PCT || "1.2");
const COOLDOWN_MINUTES = Number(process.env.COOLDOWN_MINUTES || "15");
const COOLDOWN_MS = COOLDOWN_MINUTES * 60 * 1000;
const DRY_RUN = process.env.DRY_RUN === "true";

function loadServiceAccount() {
  const raw = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
  if (!raw || !raw.trim()) {
    throw new Error(
      "Secret FIREBASE_SERVICE_ACCOUNT_JSON mancante. Aggiungilo in GitHub Repo -> Settings -> Secrets and variables -> Actions."
    );
  }
  const parsed = JSON.parse(raw);
  if (!parsed.project_id || !parsed.private_key || !parsed.client_email) {
    throw new Error(
      "FIREBASE_SERVICE_ACCOUNT_JSON non sembra un file Service Account Firebase valido."
    );
  }
  return parsed;
}

function normalizeTicker(contractId) {
  const clean = String(contractId || "")
    .toUpperCase()
    .replace(/^(PF_|PI_|FI_)/, "")
    .replace(/(USD|USDT|EUR)$/, "");
  return clean === "XBT" ? "BTC" : clean;
}

function formatPrice(value) {
  if (!Number.isFinite(value)) return "N/D";
  if (value >= 1000) return `$${value.toLocaleString("en-US", { maximumFractionDigits: 2 })}`;
  if (value >= 1) return `$${value.toFixed(4)}`;
  return `$${value.toFixed(6)}`;
}

async function main() {
  const serviceAccount = loadServiceAccount();
  admin.initializeApp({
    credential: admin.credential.cert(serviceAccount),
  });

  const db = getFirestore(admin.app(), DATABASE_ID);
  const messaging = admin.messaging();

  console.log(
    `[Q-SCALP] Controllo Kraken Derivatives (soglia: ${MOVE_THRESHOLD_PCT}%, cooldown: ${COOLDOWN_MINUTES}m)...`
  );

  const response = await fetch(KRAKEN_TICKERS_URL, {
    headers: { Accept: "application/json" },
  });
  if (!response.ok) {
    throw new Error(`Kraken API HTTP ${response.status}`);
  }

  const payload = await response.json();
  const tickers = Array.isArray(payload.tickers) ? payload.tickers : [];
  const currentPrices = {};
  for (const t of tickers) {
    if (!t.symbol || !String(t.symbol).startsWith("PF_")) continue;
    const price = Number(t.last || t.markPrice || 0);
    if (price > 0) {
      currentPrices[normalizeTicker(t.symbol)] = {
        contractId: t.symbol,
        price,
      };
    }
  }

  const stateRef = db.collection("_system").doc("kraken_alert_state");
  const stateSnap = await stateRef.get();
  const prevState = stateSnap.exists ? stateSnap.data() : {};
  const prevPrices = prevState.prices || {};
  const lastAlertAt = prevState.lastAlertAt || {};
  const now = Date.now();

  const movers = [];
  for (const [symbol, info] of Object.entries(currentPrices)) {
    const prev = Number(prevPrices[symbol] || 0);
    if (prev <= 0) continue;
    const deltaPct = ((info.price - prev) / prev) * 100;
    const lastSent = Number(lastAlertAt[symbol] || 0);
    if (
      Math.abs(deltaPct) >= MOVE_THRESHOLD_PCT &&
      now - lastSent >= COOLDOWN_MS
    ) {
      movers.push({
        symbol,
        contractId: info.contractId,
        price: info.price,
        deltaPct,
        direction: deltaPct >= 0 ? "LONG" : "SHORT",
      });
      lastAlertAt[symbol] = now;
    }
  }

  const nextPrices = {};
  for (const [symbol, info] of Object.entries(currentPrices)) {
    nextPrices[symbol] = info.price;
  }

  if (!DRY_RUN) {
    await stateRef.set({
      prices: nextPrices,
      lastAlertAt,
      updatedAt: now,
    });
  }

  if (Object.keys(prevPrices).length === 0) {
    console.log(
      `[Q-SCALP] Primo snapshot salvato (${Object.keys(nextPrices).length} perpetual). Al prossimo giro partiranno gli avvisi.`
    );
    return;
  }

  if (movers.length === 0) {
    console.log(
      `[Q-SCALP] Nessun movimento >= ${MOVE_THRESHOLD_PCT}% rilevato in questo intervallo.`
    );
    return;
  }

  console.log(
    "[Q-SCALP] Movimenti rilevati:",
    movers.map((m) => `${m.symbol} ${m.deltaPct >= 0 ? "+" : ""}${m.deltaPct.toFixed(2)}%`).join(", ")
  );

  const usersSnap = await db
    .collection("users")
    .where("notificationsEnabled", "==", true)
    .get();

  const messages = [];
  const messageUserRefs = [];
  for (const doc of usersSnap.docs) {
    const user = doc.data();
    const token = user.fcmToken;
    if (!token || typeof token !== "string") continue;

    const scope = user.notificationScope === "ALL" ? "ALL" : "FAVORITES";
    const favorites = new Set(
      Array.isArray(user.favoriteTickers)
        ? user.favoriteTickers.map((s) => String(s).toUpperCase())
        : []
    );

    for (const m of movers) {
      if (scope === "FAVORITES" && !favorites.has(m.symbol)) continue;
      const sign = m.deltaPct >= 0 ? "+" : "";
      messages.push({
        token,
        android: {
          priority: "high",
          notification: {
            channelId: "qscalp_favorable_setups",
          },
        },
        notification: {
          title: `Movimento ${m.direction} · ${m.symbol} (${sign}${m.deltaPct.toFixed(2)}%)`,
          body: `${m.contractId} a ${formatPrice(m.price)} · Apri Q-SCALP per analizzare il setup.`,
        },
        data: {
          symbol: m.symbol,
          contractId: m.contractId,
          direction: m.direction,
          timeframe: "5m",
          deltaPct: m.deltaPct.toFixed(2),
        },
      });
      messageUserRefs.push(doc.ref);
    }
  }

  if (messages.length === 0) {
    console.log(
      "[Q-SCALP] Nessun token FCM corrispondente alle preferenze utente (Solo preferite / Tutte)."
    );
    return;
  }

  if (DRY_RUN) {
    console.log(`[Q-SCALP] DRY_RUN attivo: ${messages.length} notifiche simulate.`);
    return;
  }

  let totalOk = 0;
  let totalFail = 0;
  const invalidTokenRefs = new Set();

  for (let i = 0; i < messages.length; i += 500) {
    const batch = messages.slice(i, i + 500);
    const refs = messageUserRefs.slice(i, i + 500);
    const res = await messaging.sendEach(batch);
    totalOk += res.successCount;
    totalFail += res.failureCount;

    res.responses.forEach((resp, idx) => {
      const code = resp.error && resp.error.code;
      if (
        code === "messaging/registration-token-not-registered" ||
        code === "messaging/invalid-registration-token"
      ) {
        invalidTokenRefs.add(refs[idx]);
      }
    });
  }

  for (const ref of invalidTokenRefs) {
    await ref.update({
      fcmToken: FieldValue.delete(),
    });
  }

  console.log(
    `[Q-SCALP] Invio completato: ${totalOk} riuscite, ${totalFail} fallite (${invalidTokenRefs.size} token scaduti puliti).`
  );
}

main().catch((err) => {
  console.error("[Q-SCALP] Errore monitor:", err.message || err);
  process.exit(1);
});
