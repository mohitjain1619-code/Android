const express = require("express");
const router = express.Router();
const crypto = require("crypto");
const axios = require("axios");
const { query } = require("../config/database");
const redisModule = require("../config/redis");

// Ensure rewarded_ad_logs table exists
query(`
  CREATE TABLE IF NOT EXISTS rewarded_ad_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    ad_unit TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
  )
`).catch(err => console.error("Error creating rewarded_ad_logs table:", err));

let cachedKeys = null;
let keysExpiryTime = 0;

async function getAdMobKeys() {
  const currentTime = Date.now();
  if (cachedKeys && currentTime < keysExpiryTime) {
    return cachedKeys;
  }

  try {
    const response = await axios.get("https://www.gstatic.com/admob/reward/verifier-keys.json");
    if (response.data && response.data.keys) {
      cachedKeys = response.data.keys;
      keysExpiryTime = currentTime + 24 * 60 * 60 * 1000; // Cache 24h
      return cachedKeys;
    }
  } catch (err) {
    console.error("❌ Failed to fetch AdMob verifier keys:", err.message);
  }
  return cachedKeys || [];
}

function base64urlToBase64(base64url) {
  let base64 = base64url.replace(/-/g, "+").replace(/_/g, "/");
  while (base64.length % 4) {
    base64 += "=";
  }
  return base64;
}

// SSV Callback verify endpoint
router.get("/verify-reward", async (req, res) => {
  const queryParams = { ...req.query };
  const signature = queryParams.signature;
  const keyId = queryParams.key_id;

  if (!signature || !keyId) {
    console.error("❌ AdMob SSV: Missing signature or key_id");
    return res.status(400).send("Missing signature or key_id");
  }

  // 1. Fetch verifier keys from Google
  const keys = await getAdMobKeys();
  const matchedKey = keys.find(k => String(k.keyId) === String(keyId));

  if (!matchedKey) {
    console.error(`❌ AdMob SSV: Key not found for keyId ${keyId}`);
    return res.status(400).send("Invalid key_id");
  }

  // 2. Reconstruct original query string alphabetically
  delete queryParams.signature;
  delete queryParams.key_id;

  const sortedKeys = Object.keys(queryParams).sort();
  const message = sortedKeys
    .map(key => `${key}=${queryParams[key]}`)
    .join("&");

  // 3. Verify signature using ECDSA SHA256
  try {
    const signatureBuffer = Buffer.from(base64urlToBase64(signature), "base64");
    const verifier = crypto.createVerify("SHA256");
    verifier.update(message);

    const isValid = verifier.verify(matchedKey.pem, signatureBuffer);

    if (!isValid) {
      console.error("❌ AdMob SSV: Invalid signature");
      return res.status(400).send("Invalid signature");
    }

    // 4. Reward User
    // Google passes custom_data or user_id containing user's UUID
    const userId = queryParams.custom_data || queryParams.user_id;
    const adUnit = queryParams.ad_unit || "unknown";

    if (!userId) {
      console.warn("⚠️ AdMob SSV: Missing user identifier (custom_data/user_id) - Likely verification test ping");
      return res.status(200).send("OK");
    }

    // Validate if user exists in the database
    const userResult = await query("SELECT id FROM users WHERE id = $1", [userId]);
    if (!userResult.rows || userResult.rows.length === 0) {
      console.warn(`⚠️ AdMob SSV: User ${userId} not found in database - Skipping reward`);
      return res.status(200).send("OK");
    }

    // Record the rewarded ad watch
    await query(
      "INSERT INTO rewarded_ad_logs (user_id, ad_unit) VALUES ($1, $2)",
      [userId, adUnit]
    );

    // Also record in ad_analytics_logs
    await query(
      `INSERT INTO ad_analytics_logs (user_id, event_type, ad_type, ad_network, status, platform, placement)
       VALUES ($1, 'COMPLETED', 'rewarded', 'admob', 'DELIVERED', 'android', 'rewarded_ssv')`,
      [userId]
    ).catch(e => console.error("Error logging rewarded completion to ad_analytics_logs:", e));

    console.log(`🎉 [AdMob Reward Credited] User: ${userId}, AdUnit: ${adUnit}`);
    return res.status(200).send("OK");

  } catch (err) {
    console.error("❌ AdMob SSV error:", err.message);
    return res.status(500).send("Internal verification error");
  }
});

// Track Ad Lifecycle Event (REQUEST, IMPRESSION, COMPLETED, FAILED)
router.post("/track", async (req, res) => {
  try {
    const { userId, user_id, eventType, adType, adNetwork, status, errorCode, errorMessage, platform, placement } = req.body;
    
    if (!eventType) {
      return res.status(400).json({ error: "eventType is required" });
    }

    let userUUID = userId || user_id;
    if (!userUUID && req.user && req.user.id) {
      userUUID = req.user.id;
    }

    const finalEventType = String(eventType).toUpperCase();
    const finalStatus = status || (finalEventType === 'FAILED' ? 'FAILED' : 'DELIVERED');
    const finalAdType = String(adType || 'rewarded').toLowerCase();
    const finalNetwork = String(adNetwork || 'admob').toLowerCase();
    const finalPlatform = String(platform || 'android').toLowerCase();
    const finalPlacement = placement ? String(placement).trim() : 'general';

    // Deduplicate rapid double-callbacks from ad SDKs (5s window per user/event/type/placement)
    if (userUUID && (finalEventType === 'IMPRESSION' || finalEventType === 'COMPLETED' || finalEventType === 'FAILED' || finalEventType === 'REQUEST')) {
      try {
        const dedupKey = `camverz:ad_dedup:${userUUID}:${finalEventType}:${finalAdType}:${finalPlacement}`;
        const setOk = await redisModule.redis.set(dedupKey, "1", "EX", 5, "NX");
        if (!setOk) {
          return res.status(200).json({ ok: true, deduplicated: true });
        }
      } catch (_) {}
    }

    await query(
      `INSERT INTO ad_analytics_logs 
       (user_id, event_type, ad_type, ad_network, status, error_code, error_message, platform, placement)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)`,
      [
        userUUID || null,
        finalEventType,
        finalAdType,
        finalNetwork,
        String(finalStatus).toUpperCase(),
        errorCode ? String(errorCode) : '',
        errorMessage ? String(errorMessage) : '',
        finalPlatform,
        finalPlacement
      ]
    );

    return res.status(200).json({ success: true, message: "Ad event logged" });
  } catch (err) {
    console.error("❌ Error logging ad event:", err.message);
    return res.status(500).json({ error: "Failed to log ad event" });
  }
});

module.exports = router;
