const { onSchedule } = require("firebase-functions/v2/scheduler");
const logger = require("firebase-functions/logger");
const admin = require("firebase-admin");
const { getFirestore } = require("firebase-admin/firestore");

admin.initializeApp();

const DATABASE_ID = "ai-studio-android-qscalp-42cf9b6d-4fa8-40c4-8d8b-f8d99a3c1e4d";
const KRAKEN_TICKERS_URL = "https://futures.kraken.com/derivatives/api/v3/tickers";
const MOVE_THRESHOLD_PCT = 1.2; // Trigger push alert on >= 1.2% price swing since last check
const COOLDOWN_MS = 15 * 60 * 1000; // 15-minute cooldown per symbol

function normalizeTicker(contractId) {
  const clean = String(contractId || "")
    .toUpperCase()
    .replace(/^(PF_|PI_|FI_)/, "")
    .replace(/(USD|USDT|EUR)$/, "");
  return clean === "XBT" ? "BTC" : clean;
}

exports.monitorKrakenMovements = onSchedule(
  {
    schedule: "every 1 minutes",
    region: "europe-west1",
    timeoutSeconds: 50,
    memory: "256MiB",
  },
  async () => {
    const db = getFirestore(admin.app(), DATABASE_ID);
    const messaging = admin.messaging();

    const response = await fetch(KRAKEN_TICKERS_URL, {
      headers: { Accept: "application/json" },
    });
    if (!response.ok) {
      logger.warn("Kraken tickers fetch failed", { status: response.status });
      return;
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
          change24h: Number(t.change24h || 0),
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
      if (Math.abs(deltaPct) >= MOVE_THRESHOLD_PCT && now - lastSent >= COOLDOWN_MS) {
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

    // Persist latest snapshot for next run
    const nextPrices = {};
    for (const [symbol, info] of Object.entries(currentPrices)) {
      nextPrices[symbol] = info.price;
    }
    await stateRef.set({
      prices: nextPrices,
      lastAlertAt,
      updatedAt: now,
    });

    if (movers.length === 0) {
      logger.info("No notable Kraken movements this minute.");
      return;
    }

    const usersSnap = await db
      .collection("users")
      .where("notificationsEnabled", "==", true)
      .get();

    const messages = [];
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
            body: `${m.contractId} a ${m.price} · Apri Q-SCALP per analizzare il setup.`,
          },
          data: {
            symbol: m.symbol,
            contractId: m.contractId,
            direction: m.direction,
            timeframe: "1m",
            deltaPct: m.deltaPct.toFixed(2),
          },
        });
      }
    }

    if (messages.length === 0) {
      logger.info("Movers detected, but no subscribed tokens matched scope.", {
        movers: movers.map((m) => m.symbol),
      });
      return;
    }

    // Batch send in chunks of 500 (FCM limit)
    for (let i = 0; i < messages.length; i += 500) {
      const batch = messages.slice(i, i + 500);
      const res = await messaging.sendEach(batch);
      logger.info("FCM batch sent", {
        successCount: res.successCount,
        failureCount: res.failureCount,
      });
    }
  }
);
