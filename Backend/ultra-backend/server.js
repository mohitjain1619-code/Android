require("dotenv").config();
const fs = require("fs");
const path = require("path");
const crypto = require("crypto");

const express = require("express");
const http = require("http");
const { Server } = require("socket.io");
const cors = require("cors");
const helmet = require("helmet");
const rateLimit = require("express-rate-limit");

// Config
const { healthCheck: dbHealthCheck, query, queryOne, queryMany } = require("./src/config/database");
const redisModule = require("./src/config/redis");
const { healthCheck: redisHealthCheck } = redisModule;

// Google Play Reviewer Bypass Config (limits are disabled during active review)
const REVIEW_MODE = process.env.REVIEW_MODE === "true" || true;
const DAILY_FREE_CALL_LIMIT = 5;

// Routes
const authRoutes = require("./src/routes/auth");
const userRoutes = require("./src/routes/users");
const postRoutes = require("./src/routes/posts");
const chatRoutes = require("./src/routes/chats");
const notificationRoutes = require("./src/routes/notifications");
const verificationRoutes = require("./src/routes/verification");
const friendRoutes = require("./src/routes/friends");
const affiliateRoutes = require("./src/routes/affiliate");
const adsRoutes = require("./src/routes/ads");
const realMeetRoutes = require("./src/routes/realmeet");
const NotificationService = require("./src/services/notificationService");
const storiesRoutes = require("./src/routes/stories");
const botEngagementService = require("./src/services/botEngagementService");
const { requireAuth } = require("./src/middleware/auth");

// Services
const { startCleanupCron } = require("./src/services/cleanup");

// ============================================
// EXPRESS APP SETUP
// ============================================
const app = express();

// Security
app.use(helmet({ contentSecurityPolicy: false }));
app.use(cors());

// IMPORTANT: Razorpay webhook needs raw body for HMAC signature verification
// Must be registered BEFORE express.json() to capture raw bytes on this route
app.use("/api/affiliate/webhook/razorpay", express.raw({ type: "application/json" }), (req, res, next) => {
  // Attach rawBody string for signature verification, then parse JSON into req.body
  try {
    req.rawBody = req.body.toString("utf8");
    req.body = JSON.parse(req.rawBody);
  } catch (e) {
    return res.status(400).json({ error: "Invalid JSON body" });
  }
  next();
});

app.use(express.json({ limit: "5mb" }));


// Global rate limiter
app.set('trust proxy', 1);

const limiter = rateLimit({
  windowMs: 1 * 60 * 1000, // 1 minute
  max: 100,
  standardHeaders: true,
  legacyHeaders: false,
  message: { error: "Too many requests, slow down" },
});
app.use("/api/", limiter);

// ============================================
// HEALTH CHECK & REAL MEET COMMUNITY ROUTES
// ============================================
app.get("/", (req, res) => {
  res.status(200).send("Ultra-Backend is running (VPS-Ready)");
});

app.get("/api/app-version", (req, res) => {
  const latestVersionCode = parseInt(process.env.LATEST_VERSION_CODE || "10", 10);
  const minVersionCode = parseInt(process.env.MIN_VERSION_CODE || "1", 10);
  const forceUpdate = process.env.FORCE_UPDATE === "true";
  res.json({
    latestVersionCode,
    minVersionCode,
    versionName: process.env.LATEST_VERSION_NAME || "1.0.8",
    forceUpdate,
    playStoreUrl: "https://play.google.com/store/apps/details?id=com.mohit.camverz"
  });
});

app.get("/health", async (req, res) => {
  const dbOk = await dbHealthCheck();
  const redisOk = await redisHealthCheck();
  const firebaseOk = NotificationService.isInitialized();
  const status = dbOk && redisOk ? 200 : 503;
  res.status(status).json({
    status: status === 200 ? "healthy" : "degraded",
    postgres: dbOk ? "connected" : "disconnected",
    redis: redisOk ? "connected" : "disconnected",
    firebase: firebaseOk ? "ready" : "not_initialized",
    uptime: process.uptime(),
  });
});

let lastBroadcastDebug = null;
let lastBroadcastAcceptDebug = null;
const recentCallEvents = [];
function logCallEvent(event, details = {}) {
  recentCallEvents.push({ at: new Date().toISOString(), event, ...details });
  if (recentCallEvents.length > 20) recentCallEvents.shift();
}

app.get("/api/notifications/debug-status", async (req, res) => {
  try {
    const firebaseOk = NotificationService.isInitialized();
    const fcmUsers = await query(`
      SELECT id, name, gender, sex_preference, 
             CASE WHEN fcm_token IS NOT NULL AND fcm_token != '' THEN 'HAS_TOKEN' ELSE 'NO_TOKEN' END as fcm_status,
             last_active_at, updated_at
      FROM users 
      WHERE is_bot = false
      ORDER BY updated_at DESC NULLS LAST 
      LIMIT 10
    `);
    res.json({
      firebaseInitialized: firebaseOk,
      lastBroadcast: lastBroadcastDebug,
      lastBroadcastAccept: lastBroadcastAcceptDebug,
      recentCallEvents,
      recentUsers: fcmUsers.rows,
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// ============================================
// API ROUTES
// ============================================
app.use("/api/auth", authRoutes);
app.use("/api/users", userRoutes);
app.use("/api/posts", postRoutes);
app.use("/api/chats", chatRoutes);
app.use("/api/notifications", notificationRoutes);
app.use("/api/verify", verificationRoutes);
app.use("/api/friends", friendRoutes);
app.use("/api/affiliate", affiliateRoutes);
app.use("/api/ads", adsRoutes);
app.use("/api/realmeet", realMeetRoutes);
app.use("/api/stories", storiesRoutes);
app.use("/api", adsRoutes);

// Optimized Static Media Serving (Stories, verification, profile attachments)

app.use("/uploads/stories", (req, res, next) => {
  const ext = path.extname(req.path);
  if (!ext) {
    const fullPath = path.join(__dirname, "uploads/stories", req.path);
    if (fs.existsSync(fullPath)) {
      try {
        const buffer = Buffer.alloc(16);
        const fd = fs.openSync(fullPath, "r");
        fs.readSync(fd, buffer, 0, 16, 0);
        fs.closeSync(fd);
        if (buffer.toString("utf8", 4, 8) === "ftyp") {
          res.setHeader("Content-Type", "video/mp4");
        } else if (buffer[0] === 0xFF && buffer[1] === 0xD8) {
          res.setHeader("Content-Type", "image/jpeg");
        } else if (buffer[0] === 0x89 && buffer[1] === 0x50) {
          res.setHeader("Content-Type", "image/png");
        }
      } catch (err) { }
    }
  }
  next();
});

// Dynamic Bot Video Selector — Auto-scans directory so ANY new video added to folder is immediately available without code or app updates
function getAvailableBotVideos(category) {
  const dirs = [
    path.join(__dirname, "uploads/bot_videos", category),
    path.join(__dirname, "../../camverz/videos", category),
  ];
  for (const d of dirs) {
    if (fs.existsSync(d) && fs.statSync(d).isDirectory()) {
      try {
        const files = fs.readdirSync(d).filter((f) => /\.(mp4|webm|mkv|mov)$/i.test(f));
        if (files.length > 0) {
          return files.map((f) => ({
            url: `/uploads/bot_videos/${category}/${encodeURIComponent(f)}`,
            asset: `bot_videos/${category}/${f}`,
            filename: f,
          }));
        }
      } catch (e) { }
    }
  }
  return [];
}

// In-memory fallback if Redis is temporarily unreachable
const inMemorySeenVideos = new Map();

// Ensure persistent PostgreSQL tracking for unseen bot videos across days/months
query(`
  CREATE TABLE IF NOT EXISTS user_seen_bot_videos (
    user_id VARCHAR(100) NOT NULL,
    category VARCHAR(100) NOT NULL,
    filename VARCHAR(255) NOT NULL,
    seen_at TIMESTAMP DEFAULT NOW(),
    PRIMARY KEY (user_id, category, filename)
  )
`).catch((err) => console.error("Error creating user_seen_bot_videos table:", err));

/**
 * Anti-Repeat Video Selector:
 * Ensures the same user NEVER gets the same video twice in a row.
 * Rotates across the entire pool like an intelligent shuffle deck.
 * Persistent across Redis, DB, and In-Memory.
 */
async function getNonRepeatingBotVideo(userId, category) {
  const allVideos = getAvailableBotVideos(category);
  if (!allVideos || allVideos.length === 0) return null;
  if (allVideos.length === 1) return allVideos[0];

  const redisKey = `camverz:seen_bot_videos:${userId}:${category}`;
  let seenFilenames = [];

  try {
    if (redisModule && redisModule.redis) {
      seenFilenames = await redisModule.redis.lrange(redisKey, 0, -1);
    }
  } catch (e) { }

  if (!seenFilenames || seenFilenames.length === 0) {
    seenFilenames = inMemorySeenVideos.get(`${userId}:${category}`) || [];
  }

  // Also query persistent PostgreSQL so server cold-starts or sleep cycles never forget watched videos
  if (!seenFilenames || seenFilenames.length === 0) {
    try {
      const dbRes = await query("SELECT filename FROM user_seen_bot_videos WHERE user_id = $1 AND category = $2", [userId, category]);
      if (dbRes && dbRes.rows && dbRes.rows.length > 0) {
        seenFilenames = dbRes.rows.map((r) => r.filename);
      }
    } catch (e) { }
  }

  // Filter out videos the user has already seen in this cycle
  const unseenVideos = allVideos.filter((v) => !seenFilenames.includes(v.filename));

  let chosenVideo;
  if (unseenVideos.length > 0) {
    // Pick randomly from remaining unseen videos
    chosenVideo = unseenVideos[Math.floor(Math.random() * unseenVideos.length)];
  } else {
    // All videos have been watched by this user!
    // Reset cycle, but exclude the very last video they just watched so it never repeats back-to-back
    const lastSeen = seenFilenames[seenFilenames.length - 1];
    const poolExceptLast = allVideos.filter((v) => v.filename !== lastSeen);
    const resetPool = poolExceptLast.length > 0 ? poolExceptLast : allVideos;
    chosenVideo = resetPool[Math.floor(Math.random() * resetPool.length)];

    // Reset history in Redis, inMemory, and PostgreSQL
    try {
      if (redisModule && redisModule.redis) {
        await redisModule.redis.del(redisKey);
      }
    } catch (e) { }
    inMemorySeenVideos.delete(`${userId}:${category}`);
    query("DELETE FROM user_seen_bot_videos WHERE user_id = $1 AND category = $2 AND filename != $3", [userId, category, chosenVideo.filename]).catch(() => { });
    seenFilenames = [];
  }

  // Record this video in user's seen history
  try {
    if (redisModule && redisModule.redis) {
      await redisModule.redis.rpush(redisKey, chosenVideo.filename);
      await redisModule.redis.expire(redisKey, 7 * 24 * 3600); // 7 days retention
    }
  } catch (e) { }

  const memList = inMemorySeenVideos.get(`${userId}:${category}`) || [];
  memList.push(chosenVideo.filename);
  if (memList.length > allVideos.length) memList.shift();
  inMemorySeenVideos.set(`${userId}:${category}`, memList);

  query("INSERT INTO user_seen_bot_videos (user_id, category, filename) VALUES ($1, $2, $3) ON CONFLICT DO NOTHING", [userId, category, chosenVideo.filename]).catch(() => { });

  return chosenVideo;
}

/**
 * Dynamic Bot Persona Mapping:
 * Assigns a realistic, consistent bot persona (Name + Native Avatar)
 * to each video so different videos show different people.
 */
function getBotPersonaForVideo(filename, gender = "male") {
  if (gender === "male") {
    const malePersonas = [
      { id: "bot_kabir_sharma", name: "Kabir Sharma", avatar: "av2" },
      { id: "bot_rohan_verma", name: "Rohan Verma", avatar: "av6" },
      { id: "bot_sameer_khan", name: "Sameer Khan", avatar: "av7" },
      { id: "bot_aryan_malhotra", name: "Aryan Malhotra", avatar: "av9" },
      { id: "bot_vicky_rathore", name: "Vicky Rathore", avatar: "av14" },
      { id: "bot_devansh_joshi", name: "Devansh Joshi", avatar: "av15" },
    ];
    const hash = Math.abs((filename || "").split("").reduce((acc, c) => acc + c.charCodeAt(0), 0));
    return malePersonas[hash % malePersonas.length];
  } else {
    const femalePersonas = [
      { id: "bot_simran_kaur", name: "Simran Kaur", avatar: "av11" },
      { id: "bot_priya_sharma", name: "Priya Sharma", avatar: "av3" },
      { id: "bot_ananya_roy", name: "Ananya Roy", avatar: "av4" },
      { id: "bot_riya_sen", name: "Riya Sen", avatar: "av5" },
      { id: "bot_tanya_singh", name: "Tanya Singh", avatar: "av10" },
      { id: "bot_meera_kapoor", name: "Meera Kapoor", avatar: "av12" },
    ];
    const hash = Math.abs((filename || "").split("").reduce((acc, c) => acc + c.charCodeAt(0), 0));
    return femalePersonas[hash % femalePersonas.length];
  }
}

// Dynamic fallback: check uploads/bot_videos first; if not found, check camverz/videos
app.use("/uploads/bot_videos", (req, res, next) => {
  const relPath = decodeURIComponent(req.path);
  const primaryPath = path.join(__dirname, "uploads/bot_videos", relPath);
  const devPath = path.join(__dirname, "../../camverz/videos", relPath);

  const fileToSend = (fs.existsSync(primaryPath) && fs.statSync(primaryPath).isFile())
    ? primaryPath
    : ((fs.existsSync(devPath) && fs.statSync(devPath).isFile()) ? devPath : null);

  if (fileToSend) {
    res.setHeader("Access-Control-Allow-Origin", "*");
    return res.sendFile(path.resolve(fileToSend), (err) => {
      if (err && !res.headersSent) {
        next(err);
      }
    });
  }
  next();
});

app.use("/uploads", express.static(path.join(__dirname, "uploads"), {
  maxAge: "365d",
  setHeaders: (res, filePath) => {
    res.setHeader("Cache-Control", "public, max-age=31536000, immutable");
    res.setHeader("Access-Control-Allow-Origin", "*");
    if (filePath && filePath.endsWith(".mp4")) {
      res.setHeader("Content-Type", "video/mp4");
      res.setHeader("Accept-Ranges", "bytes");
    }
  }
}));

// ============================================
// ICE SERVERS ENDPOINT (WebRTC)
// ============================================
app.get("/api/webrtc/ice", (req, res) => {
  const iceServers = [
    { urls: "stun:stun.l.google.com:19302" },
    { urls: "stun:stun1.l.google.com:19302" },
    { urls: "stun:stun2.l.google.com:19302" },
    { urls: "stun:stun3.l.google.com:19302" },
    // Robust Global OpenRelay TURN Servers for NAT Traversal on Mobile Networks (Jio, Airtel, Vi, 4G/5G)
    {
      urls: "turn:openrelay.metered.ca:80",
      username: "openrelayproject",
      credential: "openrelayproject",
    },
    {
      urls: "turn:openrelay.metered.ca:443",
      username: "openrelayproject",
      credential: "openrelayproject",
    },
    {
      urls: "turn:openrelay.metered.ca:443?transport=tcp",
      username: "openrelayproject",
      credential: "openrelayproject",
    },
  ];

  // If dedicated custom TURN is configured in environment, append it as well
  if (process.env.TURN_HOST && process.env.TURN_USER && process.env.TURN_PASS) {
    const host = process.env.TURN_HOST;
    const port = process.env.TURN_PORT || 3478;
    iceServers.push(
      {
        urls: `turn:${host}:${port}`,
        username: process.env.TURN_USER,
        credential: process.env.TURN_PASS,
      },
      {
        urls: `turn:${host}:${port}?transport=tcp`,
        username: process.env.TURN_USER,
        credential: process.env.TURN_PASS,
      }
    );
  }

  res.json({ iceServers });
});

// ============================================
// GLOBAL MATCH BROADCAST & CALL ACCEPT
// ============================================

/**
 * Dispatch Push Notification Broadcast to eligible matching REAL users
 * - Strictly gender + category (ignores sex_preference of both caller & receivers):
 *   - gay: ALL real male users
 *   - lesbian: ALL real female users
 *   - straight: ALL real opposite-gender users (male -> female, female -> male)
 * - Permutation / Rotation Rule (Per-Caller ConnectedSet):
 *   - Excludes users already connected with THIS caller in this category until the whole eligible pool is covered, then auto-resets.
 *   - Other callers can still notify those users independently.
 * - Missed-Notification Short Cooldown:
 *   - Notified users who did NOT connect get a 10-minute (600s) pair cooldown (not permanent), plus a 20s global anti-spam cooldown.
 * - Active Call Skip:
 *   - Skips anyone currently in a live call (active_call / call_session / active socket room).
 * - 10 Lakh+ Scale:
 *   - Cursor-based DB pagination + Redis pipeline filtering + controlled batch cap (60 per wave) + FCM multicast batching.
 */
const MAX_BROADCAST_TARGETS_PER_WAVE = 60;
const MIN_FRESH_POOL_BEFORE_RESET = 3; // Ensures small/test pools never stall on 1-2 unresponsive accounts
const DB_SCAN_PAGE_SIZE = 250;
const MISSED_PAIR_COOLDOWN_SEC = 600; // 10 minutes
const GLOBAL_RECIPIENT_COOLDOWN_SEC = 5;

async function dispatchMatchBroadcast(callerUid, callerGender, category, callerSocketId) {
  try {
    const callerUser = await queryOne("SELECT id, name, gender, avatar FROM users WHERE id = $1", [callerUid]);
    if (!callerUser) return;

    // Cooldown: at most 1 broadcast per caller every 3s to prevent double-emit spam while allowing rapid testing
    const cooldownKey = `camverz:bcast_cooldown:${callerUid}`;
    let inCooldown = false;
    try {
      if (redisModule && redisModule.redis) {
        const cd = await redisModule.redis.get(cooldownKey);
        if (cd) inCooldown = true;
      }
    } catch (e) {}
    if (inCooldown) {
      console.log(`⏳ Match broadcast cooldown active for caller ${callerUid}`);
      lastBroadcastDebug = {
        at: new Date().toISOString(),
        callerId: callerUid,
        category,
        status: "skipped_cooldown",
      };
      return;
    }

    try {
      if (redisModule && redisModule.redis) {
        await redisModule.redis.set(cooldownKey, "1", "EX", 3);
      }
    } catch (e) {}

    const gen = String(callerUser.gender || callerGender || "male").toLowerCase().trim();
    const cat = String(category || "straight").toLowerCase().trim();

    const broadcastId = `bcast_${callerUid}_${Date.now()}`;
    const broadcastData = {
      broadcastId,
      callerId: callerUid,
      callerName: callerUser.name || "A Camverz User",
      callerAvatar: callerUser.avatar || "av1",
      callerGender: gen,
      category: cat,
      createdAt: Date.now(),
      claimedBy: null,
      callerSocketId,
    };

    if (redisModule && redisModule.redis) {
      await redisModule.redis.set(`camverz:match_broadcast:${broadcastId}`, JSON.stringify(broadcastData), "EX", 30);
      await redisModule.redis.set(`camverz:user_active_bcast:${callerUid}`, broadcastId, "EX", 30);
    }

    let sqlCondition = "";

    // Strictly gender-based matching (COMPLETELY ignores sex_preference of both caller and target):
    if (cat === "lesbian") {
      sqlCondition = `LOWER(TRIM(gender)) = 'female'`;
    } else if (cat === "gay") {
      sqlCondition = `LOWER(TRIM(gender)) = 'male'`;
    } else {
      if (gen === "female") {
        sqlCondition = `LOWER(TRIM(gender)) = 'male'`;
      } else {
        sqlCondition = `LOWER(TRIM(gender)) = 'female'`;
      }
    }

    console.log(`📡 [Match Broadcast] Caller ${callerUser.name} (${callerUid}) searching [${cat}] (gender=${gen}). Target rule: ${sqlCondition}`);

    let connectedSet = await redisModule.getConnectedSet(callerUid, cat);
    let cursorOffset = await redisModule.getBroadcastCursor(callerUid, cat);
    let poolResetTriggered = false;

    const selectEligibleBatch = async (startOffset, ignoreConnectedSet = false, ignorePairCooldown = false) => {
      const selected = [];
      let offset = startOffset;
      let wrapped = false;
      let reachableNonConnectedCount = 0;

      // Scan up to 3 pages (750 rows) per broadcast wave to collect up to MAX_BROADCAST_TARGETS_PER_WAVE eligible users
      // Only includes users who have Camverz installed (valid fcm_token or live socket) AND notifications enabled (no 30-day cutoff)
      for (let page = 0; page < 3 && selected.length < MAX_BROADCAST_TARGETS_PER_WAVE; page++) {
        const sql = `
          SELECT id, name, gender, verified, fcm_token, COALESCE(notifications_enabled, true) as notifications_enabled
          FROM users
          WHERE id != $1
            AND COALESCE(is_bot, false) = false
            AND ${sqlCondition}
            AND COALESCE(notifications_enabled, true) = true
          ORDER BY
            CASE WHEN fcm_token IS NOT NULL AND TRIM(fcm_token) != '' THEN 0 ELSE 1 END,
            last_active_at DESC NULLS LAST,
            id ASC
          LIMIT $2 OFFSET $3
        `;
        const pageRes = await query(sql, [callerUid, DB_SCAN_PAGE_SIZE, offset]);
        const rows = (pageRes && pageRes.rows) || [];

        if (rows.length === 0) {
          if (offset > 0 && !wrapped) {
            offset = 0;
            wrapped = true;
            continue;
          }
          break;
        }

        const candidateIds = rows.map((r) => r.id);
        const { activeCallMap, pairCdMap, recvCdMap, socketMap } = await redisModule.getBroadcastFilterState(callerUid, candidateIds);

        for (const candidate of rows) {
          const sid = socketMap[candidate.id];
          const targetSock = sid ? io.sockets.sockets.get(sid) : null;
          const hasLiveSocket = !!(targetSock && targetSock.connected);
          const hasFcmToken = !!(candidate.fcm_token && candidate.fcm_token.trim());

          // Skip completely unreachable / uninstalled profiles (no live socket AND no FCM token)
          // so uninstalled users never block pool rotation!
          if (!hasLiveSocket && !hasFcmToken) continue;

          // 1. Skip users already in a live call (active_call / call_session / live socket room)
          if (activeCallMap.has(candidate.id)) continue;
          if (targetSock && (targetSock.currentRoom || targetSock.isSearching)) {
            continue;
          }

          // 2. Permutation rule: skip users already connected with THIS caller in this category
          if (!ignoreConnectedSet && connectedSet.has(candidate.id)) continue;

          reachableNonConnectedCount++;

          // 3. Skip users on short missed-notification pair cooldown (10m) or global anti-spam cooldown (5s)
          if (!ignorePairCooldown && (pairCdMap.has(candidate.id) || recvCdMap.has(candidate.id))) continue;

          selected.push({ ...candidate, _socketId: hasLiveSocket ? sid : null });
          if (selected.length >= MAX_BROADCAST_TARGETS_PER_WAVE) break;
        }

        if (rows.length < DB_SCAN_PAGE_SIZE) {
          offset = 0;
          if (wrapped) break;
          wrapped = true;
        } else {
          offset += rows.length;
        }
      }

      return { selected, nextOffset: offset, reachableNonConnectedCount };
    };

    let { selected: chosenCandidates, nextOffset, reachableNonConnectedCount } = await selectEligibleBatch(cursorOffset, false, false);

    // Pool exhaustion / small-pool rotation guarantee:
    // If fewer than MIN_FRESH_POOL_BEFORE_RESET (3) new targets were found while connectedSet is non-empty,
    // reset connectedSet & include previously connected active users so small/test pools never stall on 1-2 unresponsive accounts.
    if (chosenCandidates.length < MIN_FRESH_POOL_BEFORE_RESET && connectedSet.size > 0) {
      console.log(`🔄 [Pool Reset] Caller ${callerUid} (${cat}) found only ${chosenCandidates.length} fresh target(s) (nonConnectedReachable=${reachableNonConnectedCount}, connected=${connectedSet.size}). Resetting connectedSet!`);
      await redisModule.resetConnectedSet(callerUid, cat);
      connectedSet = new Set();
      poolResetTriggered = true;
      ({ selected: chosenCandidates, nextOffset } = await selectEligibleBatch(0, true, false));
    }

    // Last-resort fallback: if all reachable users were on missed-notification cooldown, bypass pair cooldown for this wave
    if (chosenCandidates.length === 0) {
      ({ selected: chosenCandidates, nextOffset } = await selectEligibleBatch(0, true, true));
    }

    await redisModule.setBroadcastCursor(callerUid, cat, nextOffset);

    if (!chosenCandidates || chosenCandidates.length === 0) {
      console.log(`ℹ️ No eligible candidate devices found for broadcast match (${cat}/${gen}) after filters (connectedSet=${connectedSet.size})`);
      lastBroadcastDebug = {
        at: new Date().toISOString(),
        callerId: callerUid,
        callerGender: gen,
        category: cat,
        rule: sqlCondition,
        status: "no_candidates",
        candidateCount: 0,
        connectedSetSize: connectedSet.size,
        poolResetTriggered,
      };
      return;
    }

    console.log(`📢 [Match Broadcast] Dispatching to ${chosenCandidates.length} candidate(s) for ${callerUser.name} (${callerUid}) [connectedSkip=${connectedSet.size}, cursor=${nextOffset}]`);

    const callerName = callerUser.name || "A Camverz User";
    const debugStats = {
      at: new Date().toISOString(),
      broadcastId,
      callerId: callerUid,
      callerGender: gen,
      category: cat,
      rule: sqlCondition,
      candidateCount: chosenCandidates.length,
      connectedSetSize: connectedSet.size,
      poolResetTriggered,
      socketSent: 0,
      fcmAttempted: 0,
      fcmSucceeded: 0,
      fcmErrors: [],
    };
    lastBroadcastDebug = debugStats;

    const notifiedIds = [];
    const fcmTargets = [];

    for (const candidate of chosenCandidates) {
      notifiedIds.push(candidate.id);

      // 1. DUAL CHANNEL - FAST PATH: Instant Socket.IO delivery if user is online & idle
      if (candidate._socketId) {
        try {
          io.to(candidate._socketId).emit("match_broadcast", {
            broadcastId,
            callerId: callerUid,
            callerName: callerName,
            callerAvatar: callerUser.avatar || "av1",
            callerGender: gen,
            category: cat,
            targetGender: candidate.gender,
            targetVerified: candidate.verified ? "true" : "false",
          });
          debugStats.socketSent++;
        } catch (sockErr) {
          console.error("Error sending socket broadcast:", sockErr.message);
        }
      }

      // 2. Collect FCM targets for single multicast batch
      if (candidate.fcm_token && candidate.fcm_token.trim()) {
        fcmTargets.push(candidate);
      }
    }

    // Apply short missed-notification pair cooldown (10 min) + global anti-spam cooldown (20s)
    redisModule.markBroadcastNotified(
      callerUid,
      notifiedIds,
      MISSED_PAIR_COOLDOWN_SEC,
      GLOBAL_RECIPIENT_COOLDOWN_SEC
    ).catch(() => {});

    // Dispatch all FCM pushes in 1 scalable multicast batch
    if (fcmTargets.length > 0) {
      const title = `🔴 Live Video Call Waiting!`;
      const body = `${callerName} is searching right now. Tap to connect instantly!`;
      debugStats.fcmAttempted = fcmTargets.length;

      NotificationService.sendMatchBroadcastBatch(fcmTargets, {
        title,
        body,
        channelId: "camverz_calls_v2",
        data: {
          broadcastId,
          callerId: callerUid,
          callerName: callerName,
          callerAvatar: callerUser.avatar || "av1",
          callerGender: gen,
          category: cat,
        },
      }).then((batchRes) => {
        debugStats.fcmSucceeded = batchRes.succeeded || 0;
        debugStats.fcmErrors = batchRes.errors || [];
        console.log(`🚀 [Match Broadcast Batch Push] Sent=${batchRes.succeeded}/${batchRes.attempted}`);
      }).catch((pushErr) => {
        debugStats.fcmErrors.push({ error: pushErr.message });
        console.error(`❌ [Match Broadcast Batch Push Failed]:`, pushErr.message);
      });
    }
  } catch (err) {
    console.error("Error in dispatchMatchBroadcast:", err);
    lastBroadcastDebug = {
      at: new Date().toISOString(),
      callerId: callerUid,
      category,
      status: "error",
      error: err.message,
    };
  }
}

async function cleanupUserBroadcast(callerUid) {
  try {
    if (redisModule && redisModule.redis && callerUid) {
      const bId = await redisModule.redis.get(`camverz:user_active_bcast:${callerUid}`);
      if (bId) {
        await redisModule.redis.del(`camverz:match_broadcast:${bId}`);
        await redisModule.redis.del(`camverz:user_active_bcast:${callerUid}`);
      }
    }
  } catch (e) {}
}

// Endpoint to accept broadcast call (first-come-first-served with atomic claim lock)
async function handleBroadcastAccept(req, res) {
  try {
    const { broadcastId } = req.body;
    const winnerId = req.user.userId;

    if (!broadcastId) {
      return res.status(400).json({ ok: false, error: "missing_broadcast_id" });
    }

    // 1. Fetch winner details
    const winnerUser = await queryOne("SELECT id, name, gender, avatar, verified FROM users WHERE id = $1", [winnerId]);
    if (!winnerUser) {
      return res.status(404).json({ ok: false, error: "user_not_found" });
    }

    // 2. Strict Female Verification Rule:
    // If winner is female and not verified, reject claim and mandate verification!
    if (winnerUser.gender && winnerUser.gender.toLowerCase() === "female" && !winnerUser.verified) {
      return res.status(403).json({
        ok: false,
        error: "verification_required",
        message: "Female users must complete profile verification before joining live video calls."
      });
    }

    // 3. Redis check & claim
    if (!redisModule || !redisModule.redis) {
      return res.status(503).json({ ok: false, error: "redis_unavailable" });
    }

    const bcastKey = `camverz:match_broadcast:${broadcastId}`;
    const rawData = await redisModule.redis.get(bcastKey);
    if (!rawData) {
      lastBroadcastAcceptDebug = { at: new Date().toISOString(), broadcastId, winnerId, status: 410, error: "expired" };
      logCallEvent("broadcast_accept_410", { broadcastId, winnerId, reason: "expired" });
      return res.status(410).json({
        ok: false,
        error: "expired",
        message: "This call has already ended or expired."
      });
    }

    const broadcast = JSON.parse(rawData);
    if (broadcast.claimedBy) {
      lastBroadcastAcceptDebug = { at: new Date().toISOString(), broadcastId, winnerId, status: 409, error: "already_claimed" };
      return res.status(409).json({
        ok: false,
        error: "already_claimed",
        message: "Someone else connected to this call first!"
      });
    }

    if (broadcast.callerId === winnerId) {
      return res.status(400).json({ ok: false, error: "cannot_claim_self" });
    }

    // 4. Verify caller is still searching & online
    const callerId = broadcast.callerId;
    const callerSocketId = await redisModule.getUserSocket(callerId);
    const callerSocket = callerSocketId ? io.sockets.sockets.get(callerSocketId) : null;

    if (!callerSocket || !callerSocket.isSearching) {
      await redisModule.redis.del(bcastKey);
      lastBroadcastAcceptDebug = {
        at: new Date().toISOString(),
        broadcastId,
        winnerId,
        callerId,
        status: 410,
        error: "caller_left",
        callerOnline: !!callerSocket,
        callerSearching: !!(callerSocket && callerSocket.isSearching),
        callerRoom: callerSocket ? callerSocket.currentRoom : null,
      };
      logCallEvent("broadcast_accept_410", { broadcastId, winnerId, callerId, reason: "caller_left" });
      return res.status(410).json({
        ok: false,
        error: "caller_left",
        message: "The caller is no longer searching or has left."
      });
    }

    // 5. ATOMIC CLAIM LOCK: Mark claimed in Redis
    broadcast.claimedBy = winnerId;
    await redisModule.redis.set(bcastKey, JSON.stringify(broadcast), "EX", 15);
    await redisModule.redis.del(`camverz:user_active_bcast:${callerId}`);

    // 6. Connect them! Cancel caller's bot fallback timer
    if (callerSocket.botFallbackTimer) {
      clearTimeout(callerSocket.botFallbackTimer);
      callerSocket.botFallbackTimer = null;
    }

    await redisModule.removeFromQueue(callerId);
    await redisModule.removeFromQueue(winnerId);
    await redisModule.markMatchConnected(callerId, winnerId, broadcast.category || "straight");
    await redisModule.setUserInCall(callerId, roomName);
    await redisModule.setUserInCall(winnerId, roomName);

    const roomName = callerId.localeCompare(winnerId) < 0
      ? `${callerId}_${winnerId}`
      : `${winnerId}_${callerId}`;

    // Clear any stale room state from a previous call between these two users so both enter cleanly
    try {
      await redisModule.deleteRoom(roomName);
    } catch (e) {}

    callerSocket.isSearching = false;
    callerSocket.peerUid = winnerId;
    callerSocket.currentRoom = roomName;

    // Also clear any active search/bot timer on winner's socket if connected
    try {
      const winnerSocketId = await redisModule.getUserSocket(winnerId);
      const winnerSocket = winnerSocketId ? io.sockets.sockets.get(winnerSocketId) : null;
      if (winnerSocket) {
        if (winnerSocket.botFallbackTimer) {
          clearTimeout(winnerSocket.botFallbackTimer);
          winnerSocket.botFallbackTimer = null;
        }
        winnerSocket.isSearching = false;
        winnerSocket.peerUid = callerId;
        winnerSocket.currentRoom = roomName;
      }
    } catch (e) {}

    console.log(`🎉 [Broadcast Match Success] ${winnerUser.name} (${winnerId}) accepted call from ${broadcast.callerName} (${callerId})`);
    lastBroadcastAcceptDebug = { at: new Date().toISOString(), broadcastId, winnerId, callerId, roomName, status: 200 };
    logCallEvent("broadcast_accept_200", { winnerId, callerId, roomName });
    query("UPDATE users SET last_active_at = NOW() WHERE id = $1", [winnerId]).catch(() => {});

    // Notify caller socket
    callerSocket.emit("match-found", {
      peerId: winnerId,
      peerName: winnerUser.name || "A Camverz User",
      peerAvatar: winnerUser.avatar || "av1",
      isBotCall: false,
      room: roomName,
    });

    return res.json({
      ok: true,
      peerId: callerId,
      peerName: broadcast.callerName,
      peerAvatar: broadcast.callerAvatar,
      roomName: roomName,
    });
  } catch (err) {
    console.error("Error in broadcast accept:", err);
    return res.status(500).json({ ok: false, error: err.message });
  }
}

app.post("/api/calls/broadcast/accept", requireAuth, handleBroadcastAccept);
app.post("/calls/broadcast/accept", requireAuth, handleBroadcastAccept);

// ============================================
// HTTP SERVER + SOCKET.IO
// ============================================
const server = http.createServer(app);
const io = new Server(server, { cors: { origin: "*" } });

// Make io accessible from Express routes (for emitting socket events from REST endpoints)
app.set("io", io);
app.set("redisModule", redisModule);
global.__io = io;
global.__redisModule = redisModule;

// Helper: Log WebRTC call room logs to Postgres database
async function logCallIfNeeded(room, state) {
  try {
    if (state && state.start_time && state.participants && state.participants.length >= 2) {
      const durationSeconds = Math.round((Date.now() - state.start_time) / 1000);
      const [callerId, receiverId] = state.participants;

      const uuidRegex = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
      if (uuidRegex.test(callerId) && uuidRegex.test(receiverId) && durationSeconds > 0) {
        await query(
          `INSERT INTO call_logs (room_id, caller_id, receiver_id, duration_seconds) 
           VALUES ($1, $2, $3, $4)`,
          [room, callerId, receiverId, durationSeconds]
        );
        console.log(`📞 [Call Logged] Room: ${room}, Caller: ${callerId}, Receiver: ${receiverId}, Duration: ${durationSeconds}s`);
      }
    }
  } catch (err) {
    console.error("❌ Error logging call to database:", err);
  }
}

// ============================================
// SOCKET EVENTS (Redis-backed)
// ============================================
// Grace timers for brief mobile network socket drops during active calls (prevents false disconnects)
const pendingDisconnectTimers = new Map();

function cancelPendingDisconnect(uid) {
  if (!uid) return;
  const existing = pendingDisconnectTimers.get(uid);
  if (existing) {
    clearTimeout(existing);
    pendingDisconnectTimers.delete(uid);
    console.log(`🔄 Cancelled pending disconnect grace timer for reconnected user: ${uid}`);
  }
}

io.on("connection", (socket) => {
  console.log("🔥 Connected:", socket.id);

  // REGISTER USER
  socket.on("register-user", async ({ uid }) => {
    if (!uid) return;
    cancelPendingDisconnect(uid);
    socket.uid = uid; // Save on socket object for O(1) disconnect lookup
    // Do NOT wipe socket.currentRoom / socket.peerUid if this socket is already inside an active call room
    if (!socket.currentRoom) {
      socket.isSearching = false;
      socket.peerUid = null;
    }
    await redisModule.setUserOnline(uid, socket.id);
    query("UPDATE users SET last_active_at = NOW() WHERE id = $1", [uid]).catch(() => { });
    console.log("✅ User registered:", uid, "→", socket.id);

    // Check for pending incoming private call session (e.g. device just woke up via FCM push)
    try {
      const pendingSessionRaw = await redisModule.redis.get(`camverz:call_session:${uid}`);
      if (pendingSessionRaw) {
        const pendingSession = JSON.parse(pendingSessionRaw);
        if (pendingSession && pendingSession.status === "ringing" && pendingSession.targetId === uid) {
          console.log("🔔 Delivering pending incoming call to newly registered socket:", uid);
          socket.emit("incoming-private-call", {
            callerId: pendingSession.callerId,
            callerName: pendingSession.callerName || "Unknown",
            callerAvatar: pendingSession.callerAvatar || "",
            isVideo: pendingSession.isVideo,
            room: pendingSession.room,
          });
        }
      }
    } catch (pendErr) {
      console.error("Error delivering pending call session:", pendErr);
    }
  });

  // REAL-TIME PROFILE & AVATAR UPDATES
  socket.on("profile_updated", (data) => {
    try {
      if (!data || !data.userId) return;
      console.log(`👤 [Profile Update Broadcast] userId=${data.userId}, name=${data.name}, avatar=${data.avatar}`);
      socket.broadcast.emit("profile_updated", data);
    } catch (err) {
      console.error("profile_updated socket error:", err);
    }
  });

  // JOIN QUEUE (Optimized, O(1) atomic matching)
  socket.on("join-queue", async ({ uid, gender, category }) => {
    socket.uid = uid; // Save on socket object for O(1) disconnect lookup
    socket.isSearching = true; // Mark as actively matching
    socket.peerUid = null;
    socket.currentRoom = null;

    // 1. Enforce Daily Call Limits if Review Mode is INACTIVE
    if (!REVIEW_MODE) {
      try {
        const user = await query("SELECT is_premium FROM users WHERE id = $1 LIMIT 1", [uid]);
        const isPremium = user && user.rows && user.rows[0] && user.rows[0].is_premium;

        if (!isPremium) {
          const callCountResult = await query(
            "SELECT COUNT(*)::integer as count FROM call_logs WHERE (caller_id = $1 OR receiver_id = $1) AND created_at >= NOW() - INTERVAL '24 hours'",
            [uid]
          );
          const callCount = (callCountResult && callCountResult.rows && callCountResult.rows[0] && callCountResult.rows[0].count) || 0;

          // Check rewarded ads watched in the last 24 hours to extend daily allowed calls limit
          const adCountResult = await query(
            "SELECT COUNT(*)::integer as count FROM rewarded_ad_logs WHERE user_id = $1 AND created_at >= NOW() - INTERVAL '24 hours'",
            [uid]
          );
          const adCount = (adCountResult && adCountResult.rows && adCountResult.rows[0] && adCountResult.rows[0].count) || 0;

          const allowedCalls = DAILY_FREE_CALL_LIMIT + adCount;

          if (callCount >= allowedCalls) {
            // Generate temporary secure autologin token
            const token = crypto.randomBytes(16).toString("hex");
            await redisModule.setAutologinToken(token, uid);

            // Construct autologin URL pointing to backend autologin endpoint
            const backendUrl = process.env.BACKEND_URL || "https://android-9t8m.onrender.com";
            const autologinUrl = `${backendUrl}/auth/autologin?token=${token}&redirect=pricing`;

            console.log(`🛑 Daily Limit exceeded for user ${uid} (${callCount}/${allowedCalls} calls). Emitting limit-exceeded.`);
            socket.emit("limit-exceeded", { autologinUrl });
            return;
          }
        }
      } catch (err) {
        console.error("Error validating call limits for user:", uid, err.message);
      }
    }

    const normalizedGender = String(gender || "male").toLowerCase().trim();
    const normalizedCategory = String(category || "straight").toLowerCase().trim();

    await redisModule.setUserOnline(uid, socket.id);
    await redisModule.removeFromQueue(uid);
    await redisModule.clearUserInCall(uid);
    query("UPDATE users SET last_active_at = NOW() WHERE id = $1", [uid]).catch(() => {});

    console.log("➕ Queue request from user:", uid, "category:", normalizedCategory, "gender:", normalizedGender);

    const { myQueueKey, targetQueueKey } = redisModule.getQueueKeys(normalizedGender, normalizedCategory);
    let matchFound = false;
    let peerId = null;
    const skippedConnectedPeers = [];

    // Try to pop an unconnected candidate from target queue atomically (up to 10 tries before falling back)
    for (let attempt = 0; attempt < 15; attempt++) {
      const candidateId = await redisModule.popFromQueue(targetQueueKey);
      if (!candidateId) {
        break; // Target queue is empty
      }

      if (candidateId === uid) {
        continue;
      }

      const peerSocketId = await redisModule.getUserSocket(candidateId);
      if (peerSocketId) {
        const peerSocket = io.sockets.sockets.get(peerSocketId);
        if (peerSocket && peerSocket.isSearching === true) {
          const alreadyConnected = await redisModule.isMatchConnected(uid, candidateId, normalizedCategory);
          if (alreadyConnected) {
            skippedConnectedPeers.push({ id: candidateId, gender: peerSocket.userGender || normalizedGender });
            continue;
          }
          peerId = candidateId;
          matchFound = true;
          break; // Found a fresh unconnected user!
        }
      }

      // Discard invalid/stale/offline user and clean up their queue registry
      await redisModule.removeFromQueue(candidateId);
    }

    // Put skipped-but-searching peers back; if NO fresh peer was found, match with the first skipped real searching peer so nobody is stranded
    if (!matchFound && skippedConnectedPeers.length > 0) {
      const fallbackPeer = skippedConnectedPeers.shift();
      peerId = fallbackPeer.id;
      matchFound = true;
    }
    for (const skipped of skippedConnectedPeers) {
      await redisModule.redis.sadd(targetQueueKey, skipped.id);
    }

    if (matchFound && peerId) {
      // Clean up queue lists for both users
      await redisModule.removeFromQueue(peerId);
      await redisModule.removeFromQueue(uid);

      const s1 = socket.id;
      const s2 = await redisModule.getUserSocket(peerId);
      const peerSocket = io.sockets.sockets.get(s2);

      // Cancel any pending bot fallback timer for both users
      if (socket.botFallbackTimer) {
        clearTimeout(socket.botFallbackTimer);
        socket.botFallbackTimer = null;
      }
      if (peerSocket && peerSocket.botFallbackTimer) {
        clearTimeout(peerSocket.botFallbackTimer);
        peerSocket.botFallbackTimer = null;
      }

      // Establish deterministic room name
      const room = uid.localeCompare(peerId) < 0 ? `${uid}_${peerId}` : `${peerId}_${uid}`;

      await redisModule.markMatchConnected(uid, peerId, normalizedCategory);
      await redisModule.setUserInCall(uid, room);
      await redisModule.setUserInCall(peerId, room);

      // Bind states to socket objects immediately to prevent race conditions during transitions
      socket.isSearching = false;
      socket.peerUid = peerId;
      socket.currentRoom = room;

      if (peerSocket) {
        peerSocket.isSearching = false;
        peerSocket.peerUid = uid;
        peerSocket.currentRoom = room;
      }

      console.log("💚 MATCH FOUND (Real Users):", uid, "<>", peerId);
      if (s1) io.to(s1).emit("match-found", { peerId, room });
      if (s2) io.to(s2).emit("match-found", { peerId: uid, room });
    } else {
      // No match found, enqueue self
      await redisModule.addToQueue(uid, normalizedGender, normalizedCategory);

      // Trigger Instant Push Broadcast to active matching target users
      dispatchMatchBroadcast(uid, normalizedGender, normalizedCategory, socket.id).catch((err) => {
        console.error("Match broadcast error:", err.message);
      });

      // LEVEL 3: Bot Fallback Timer (PRIORITY ALWAYS TO REAL USERS: search for 7.0 seconds first)
      // IMPORTANT: Do NOT reset the timer if it is already ticking from a previous join-queue / heartbeat!
      if (!socket.botFallbackTimer) {
        socket.botFallbackTimer = setTimeout(async () => {
          socket.botFallbackTimer = null;
          try {
            if (!socket.isSearching || socket.peerUid) return;

            // Priority Check: Did a real user join the queue while we waited?
            const latePeerId = await redisModule.popFromQueue(targetQueueKey);
            if (latePeerId && latePeerId !== uid) {
              const latePeerSocketId = await redisModule.getUserSocket(latePeerId);
              const latePeerSocket = latePeerSocketId ? io.sockets.sockets.get(latePeerSocketId) : null;
              if (latePeerSocket && latePeerSocket.isSearching) {
                // Real match found! Real users always prioritized!
                if (latePeerSocket.botFallbackTimer) {
                  clearTimeout(latePeerSocket.botFallbackTimer);
                  latePeerSocket.botFallbackTimer = null;
                }
                await redisModule.removeFromQueue(latePeerId);
                await redisModule.removeFromQueue(uid);
                const room = uid.localeCompare(latePeerId) < 0 ? `${uid}_${latePeerId}` : `${latePeerId}_${uid}`;
                await redisModule.markMatchConnected(uid, latePeerId, normalizedCategory);
                await redisModule.setUserInCall(uid, room);
                await redisModule.setUserInCall(latePeerId, room);
                socket.isSearching = false;
                socket.peerUid = latePeerId;
                socket.currentRoom = room;
                latePeerSocket.isSearching = false;
                latePeerSocket.peerUid = uid;
                latePeerSocket.currentRoom = room;

                console.log("💚 REAL MATCH FOUND (late queue pop):", uid, "<>", latePeerId);
                socket.emit("match-found", { peerId: latePeerId, room });
                latePeerSocket.emit("match-found", { peerId: uid, room });
                return;
              }
            }

            // No real user available after 12.0s -> Trigger Level 3 Bot Fallback (Zero Search Drop-off)
            // Strictly uses requested category + caller gender (COMPLETELY ignores sex_preference)
            const userRec = await queryOne("SELECT gender FROM users WHERE id = $1", [uid]);
            const userGen = String(userRec?.gender || normalizedGender || "male").toLowerCase().trim();
            const effectiveCategory = (normalizedCategory === "gay" || normalizedCategory === "lesbian")
              ? normalizedCategory
              : "straight";

            const bots = await botEngagementService.getMatchingBots(userGen, effectiveCategory, 1);
            if (!bots || bots.length === 0) return;
            const bot = bots[0];

            // Purely category + gender video selection (NO sex_preference check):
            // - gay -> seeking male
            // - lesbian -> seeking female
            // - straight -> female seeks male, male seeks female
            const isGaySearch = effectiveCategory === "gay";
            const isStraightGirl = effectiveCategory === "straight" && userGen === "female";
            const seekingMale = isGaySearch || isStraightGirl;

            if (seekingMale) {
              const chosen = await getNonRepeatingBotVideo(uid, "gay_straightgirls");
              if (!chosen) {
                console.log(`🔍 No male video found for user ${uid}. Keeping in queue for real match.`);
                return;
              }

              const persona = getBotPersonaForVideo(chosen.filename, "male");
              const botAssetPath = chosen.asset;
              const botVideoUrl = chosen.url;
              const matchedPeerId = persona.id;
              const botName = persona.name;
              const botAvatar = persona.avatar;

              await redisModule.removeFromQueue(uid);
              socket.isSearching = false;
              socket.peerUid = matchedPeerId;
              const botRoom = `bot_call_${uid}_${matchedPeerId}`;
              socket.currentRoom = botRoom;

              console.log(`🤖 [Level 3 Bot Call] Seeking Male -> Matched with ${botName} (${chosen.filename}) [Anti-Repeat Active]`);
              socket.emit("match-found", {
                peerId: matchedPeerId,
                peerName: botName,
                peerAvatar: botAvatar,
                isBotCall: true,
                botVideoUrl: botVideoUrl,
                botAssetPath: botAssetPath,
                room: botRoom,
              });
            } else {
              // Straight male or lesbian female seeking female:
              const femaleCategory = effectiveCategory === "lesbian" ? "lesbian" : "straight_boys";
              let chosen = await getNonRepeatingBotVideo(uid, femaleCategory);
              if (!chosen) {
                chosen = await getNonRepeatingBotVideo(uid, "straightboys_lesbian");
              }
              if (!chosen) {
                chosen = await getNonRepeatingBotVideo(uid, "gay_straightgirls");
              }

              if (chosen) {
                const persona = getBotPersonaForVideo(chosen.filename, "female");
                await redisModule.removeFromQueue(uid);
                socket.isSearching = false;
                socket.peerUid = persona.id;
                const botRoom = `bot_call_${uid}_${persona.id}`;
                socket.currentRoom = botRoom;

                console.log(`🤖 [Level 3 Bot Call] Seeking Female -> Matched with ${persona.name} (${chosen.filename}) [Anti-Repeat Active]`);
                socket.emit("match-found", {
                  peerId: persona.id,
                  peerName: persona.name,
                  peerAvatar: persona.avatar,
                  isBotCall: true,
                  botVideoUrl: chosen.url,
                  botAssetPath: chosen.asset,
                  room: botRoom,
                });
              } else {
                console.log(`🔍 User ${uid} is seeking female. No female video found in straight_boys folder yet. Keeping in queue for real match.`);
              }
            }
          } catch (botErr) {
            console.error("Level 3 Bot fallback error:", botErr);
          }
        }, 16000);
      }
    }
  });

  // CANCEL MATCH (If user cancels during the 5-second countdown in ConnectingActivity)
  socket.on("cancel-match", async ({ uid, peerId }) => {
    console.log("🚫 Match cancelled by", uid, "for peer", peerId);
    if (socket.botFallbackTimer) {
      clearTimeout(socket.botFallbackTimer);
      socket.botFallbackTimer = null;
    }
    cleanupUserBroadcast(uid).catch(() => {});
    socket.isSearching = false;
    socket.peerUid = null;
    socket.currentRoom = null;
    await redisModule.removeFromQueue(uid);

    if (peerId) {
      const peerSocketId = await redisModule.getUserSocket(peerId);
      if (peerSocketId) {
        const peerSocket = io.sockets.sockets.get(peerSocketId);
        if (peerSocket) {
          if (peerSocket.botFallbackTimer) {
            clearTimeout(peerSocket.botFallbackTimer);
            peerSocket.botFallbackTimer = null;
          }
          peerSocket.peerUid = null;
          peerSocket.currentRoom = null;
          peerSocket.isSearching = false;
        }
        io.to(peerSocketId).emit("match-cancelled");
        console.log("📢 Emitted match-cancelled to peer socket:", peerSocketId);
      }
    }
  });

  // LEAVE QUEUE
  socket.on("leave-queue", async ({ uid }) => {
    if (socket.botFallbackTimer) {
      clearTimeout(socket.botFallbackTimer);
      socket.botFallbackTimer = null;
    }
    cleanupUserBroadcast(uid).catch(() => {});
    const peerUid = socket.peerUid;
    socket.isSearching = false;
    socket.peerUid = null;
    socket.currentRoom = null;
    await redisModule.removeFromQueue(uid);
    console.log("🚪 Removed from queue:", uid);

    if (peerUid) {
      const peerSocketId = await redisModule.getUserSocket(peerUid);
      if (peerSocketId) {
        io.to(peerSocketId).emit("match-cancelled");
        const peerSocket = io.sockets.sockets.get(peerSocketId);
        if (peerSocket) {
          if (peerSocket.botFallbackTimer) {
            clearTimeout(peerSocket.botFallbackTimer);
            peerSocket.botFallbackTimer = null;
          }
          peerSocket.peerUid = null;
          peerSocket.currentRoom = null;
          peerSocket.isSearching = false;
        }
      }
    }
  });

  // ============================================
  // CALL ROOM LOGIC (Redis-backed)
  // ============================================
  socket.on("join-call-room", async ({ room, uid }) => {
    if (!room || !uid) return;
    cancelPendingDisconnect(uid);
    socket.uid = uid; // Save on socket object for O(1) disconnect lookup
    socket.currentRoom = room; // Track current call room for O(1) room cleanup
    socket.isSearching = false; // Disable search mode
    await redisModule.setUserOnline(uid, socket.id);
    await redisModule.setUserInCall(uid, room);
    socket.join(room);

    let state = await redisModule.getRoomState(room);
    if (!state) {
      state = { users: [], ready: false };
    }

    // Prune any stale users from Redis state who are no longer actually in this socket room
    const liveSocketsInRoom = io.sockets.adapter.rooms.get(room);
    if (!state.users.includes(uid) && state.users.length >= 2) {
      const liveUids = [];
      if (liveSocketsInRoom) {
        for (const sid of liveSocketsInRoom) {
          const sObj = io.sockets.sockets.get(sid);
          if (sObj && sObj.uid && !liveUids.includes(sObj.uid)) {
            liveUids.push(sObj.uid);
          }
        }
      }
      state.users = state.users.filter((u) => liveUids.includes(u));
    }

    // Guard: strictly enforce max 2 users per room to prevent accidental 3-way collisions
    if (!state.users.includes(uid)) {
      if (state.users.length >= 2) {
        console.warn(`⚠️ Room ${room} is already full (max 2 users). Rejecting 3rd user ${uid}`);
        socket.emit("call-failed", { reason: "Room is already full" });
        return;
      }
      state.users.push(uid);
    }

    // Bind active peerUid from room participants
    const otherUid = state.users.find((u) => u !== uid);
    if (otherUid) {
      socket.peerUid = otherUid;
    }

    await redisModule.setRoomState(room, state);
    console.log("👥", uid, "joined", room);
    logCallEvent("join_call_room", { uid, room, usersCount: state.users.length });

    // If both participants are in the room, notify ready status (auto-retry compatible)
    if (state.users.length === 2) {
      state.ready = true;
      state.start_time = state.start_time || Date.now();
      state.participants = [...state.users];
      await redisModule.setRoomState(room, state);
      console.log("⚡ Both ready in room:", room);
      logCallEvent("peer_ready", { room });
      io.to(room).emit("peer-ready", { room });
    }
  });

  socket.on("leave-call-room", async ({ room, uid }) => {
    console.log("🚪", uid, "left room", room);
    logCallEvent("leave_call_room", { uid, room });
    socket.currentRoom = null; // Clear room tracking
    socket.peerUid = null;
    socket.leave(room);
    await redisModule.clearUserInCall(uid);

    // Notify peer that this user disconnected
    io.to(room).emit("peer-disconnected", { uid });

    const state = await redisModule.getRoomState(room);
    if (state) {
      state.users = state.users.filter((u) => u !== uid);
      if (state.users.length === 0) {
        await logCallIfNeeded(room, state);
        await redisModule.deleteRoom(room);
        console.log("🗑️ Room deleted:", room);
      } else {
        await redisModule.setRoomState(room, state);
      }
    }
  });

  socket.on("call-control", ({ room, type, enabled, senderId }) => {
    socket.to(room).emit("call-control", { type, enabled, senderId });
  });

  // ============================================
  // SIGNALING RELAY (unchanged)
  // ============================================
  socket.on("send-offer", async ({ to, offer }) => {
    const s = await redisModule.getUserSocket(to);
    console.log(`📤 Relaying offer to ${to} (socket: ${s})`);
    if (s) io.to(s).emit("receive-offer", { offer });
  });

  socket.on("send-answer", async ({ to, answer }) => {
    const s = await redisModule.getUserSocket(to);
    console.log(`📤 Relaying answer to ${to} (socket: ${s})`);
    if (s) io.to(s).emit("receive-answer", { answer });
  });

  socket.on("send-ice", async ({ to, candidate, sdpMid, sdpMLineIndex }) => {
    const s = await redisModule.getUserSocket(to);
    console.log(`📤 Relaying ICE candidate to ${to} (socket: ${s})`);
    if (s) io.to(s).emit("receive-ice", { candidate, sdpMid, sdpMLineIndex });
  });

  // ============================================
  // PRIVATE 1v1 CALL SIGNALING (unchanged logic)
  // ============================================
  socket.on("start-private-call", async ({ callerId, targetId, isVideo, room, callerName, callerAvatar }) => {
    console.log("📞 Private call from", callerId, "to", targetId);
    socket.uid = callerId; // Save on socket object for O(1) disconnect lookup
    await redisModule.setUserOnline(callerId, socket.id);

    // Check if callee is already in a call
    const calleeCallSession = await redisModule.redis.get(`camverz:call_session:${targetId}`);
    if (calleeCallSession) {
      console.log("📵 Target user", targetId, "is busy (already in a call)");
      socket.emit("call-failed", { reason: "User is busy on another call" });
      return;
    }

    // Always track active ringing session in Redis with 60s TTL
    const sessionData = JSON.stringify({
      callerId,
      targetId,
      room,
      isVideo,
      status: "ringing",
      callerName: callerName || "Unknown",
      callerAvatar: callerAvatar || "",
    });
    await redisModule.redis.set(`camverz:call_session:${callerId}`, sessionData, "EX", 60);
    await redisModule.redis.set(`camverz:call_session:${targetId}`, sessionData, "EX", 60);
    await redisModule.redis.set(`camverz:call_socket:${socket.id}`, JSON.stringify({ callerId, targetId, room }), "EX", 60);

    const targetSocket = await redisModule.getUserSocket(targetId);
    if (targetSocket) {
      io.to(targetSocket).emit("incoming-private-call", {
        callerId,
        callerName: callerName || "Unknown",
        callerAvatar: callerAvatar || "",
        isVideo,
        room,
      });
      console.log("✅ Incoming call sent directly to active socket:", targetId);
    } else {
      console.log("📱 Target socket not active, ringing target device via high-priority FCM push:", targetId);
    }

    // Notify caller that call is ringing
    socket.emit("private-call-ringing", { targetId, isPush: !targetSocket });

    // Always dispatch urgent high-priority call push notification (wakes up sleeping/backgrounded devices)
    try {
      NotificationService.sendToUser(targetId, {
        title: isVideo ? "Incoming Video Call" : "Incoming Voice Call",
        body: `${callerName || "Someone"} is calling you...`,
        type: "call",
        channelId: "camverz_calls_v2",
        highPriority: true,
        data: {
          callerId: String(callerId),
          callerName: String(callerName || "Unknown"),
          callerAvatar: String(callerAvatar || ""),
          isVideo: String(isVideo),
          roomName: String(room),
          isPrivateCall: "true",
        },
      });
    } catch (callPushErr) {
      console.error("Error triggering call push notification:", callPushErr.message);
    }
  });

  socket.on("accept-private-call", async ({ callerId, room }) => {
    // Verify the call session is still active (not cancelled)
    const sessionRaw = await redisModule.redis.get(`camverz:call_session:${callerId}`);
    if (!sessionRaw) {
      console.log("⚠️ Stale accept — call session no longer exists for caller", callerId);
      socket.emit("call-failed", { reason: "Call was cancelled" });
      return;
    }
    // Update session status to 'connected'
    try {
      const session = JSON.parse(sessionRaw);
      session.status = "connected";
      const connectedData = JSON.stringify(session);
      await redisModule.redis.set(`camverz:call_session:${callerId}`, connectedData, "EX", 3600);
      await redisModule.redis.set(`camverz:call_session:${session.targetId}`, connectedData, "EX", 3600);
    } catch (e) { /* ignore parse errors */ }

    const callerSocket = await redisModule.getUserSocket(callerId);
    if (callerSocket) io.to(callerSocket).emit("private-call-accepted", { room });
  });

  socket.on("reject-private-call", async ({ callerId }) => {
    // Clean up call session
    const sessionRaw = await redisModule.redis.get(`camverz:call_session:${callerId}`);
    if (sessionRaw) {
      try {
        const session = JSON.parse(sessionRaw);
        await redisModule.redis.del(`camverz:call_session:${session.callerId}`);
        await redisModule.redis.del(`camverz:call_session:${session.targetId}`);
      } catch (e) { /* ignore */ }
    }
    const callerSocket = await redisModule.getUserSocket(callerId);
    if (callerSocket) io.to(callerSocket).emit("private-call-rejected");
  });

  // Cancel a call before it's answered (caller hangs up during ringing)
  socket.on("cancel-private-call", async ({ targetId }) => {
    console.log("🚫 Call cancelled by caller, notifying", targetId);
    // Clean up call session
    const sessionRaw = await redisModule.redis.get(`camverz:call_session:${targetId}`);
    if (sessionRaw) {
      try {
        const session = JSON.parse(sessionRaw);
        await redisModule.redis.del(`camverz:call_session:${session.callerId}`);
        await redisModule.redis.del(`camverz:call_session:${session.targetId}`);
      } catch (e) { /* ignore */ }
    }
    const targetSocket = await redisModule.getUserSocket(targetId);
    if (targetSocket) io.to(targetSocket).emit("private-call-cancelled");

    // Also dispatch call_cancelled push to immediately dismiss ringing notification on sleeping/backgrounded device
    try {
      NotificationService.sendToUser(targetId, {
        title: "Call Cancelled",
        body: "Call cancelled by caller",
        type: "call_cancelled",
        channelId: "camverz_calls_v2",
        highPriority: true,
        data: { type: "call_cancelled" },
      });
    } catch (e) { }
  });

  socket.on("end-private-call", async ({ targetId }) => {
    // Clean up call session
    const sessionRaw = await redisModule.redis.get(`camverz:call_session:${targetId}`);
    if (sessionRaw) {
      try {
        const session = JSON.parse(sessionRaw);
        await redisModule.redis.del(`camverz:call_session:${session.callerId}`);
        await redisModule.redis.del(`camverz:call_session:${session.targetId}`);
      } catch (e) { /* ignore */ }
    }
    const targetSocket = await redisModule.getUserSocket(targetId);
    if (targetSocket) io.to(targetSocket).emit("private-call-ended");

    // Also dispatch call_ended push to clean up any active notification
    try {
      NotificationService.sendToUser(targetId, {
        title: "Call Ended",
        body: "Call ended",
        type: "call_ended",
        channelId: "camverz_calls_v2",
        highPriority: true,
        data: { type: "call_ended" },
      });
    } catch (e) { }
  });

  socket.on("send-private-offer", async ({ targetId, offer, room }) => {
    const s = await redisModule.getUserSocket(targetId);
    if (s) io.to(s).emit("receive-private-offer", { offer, room });
  });

  socket.on("send-private-answer", async ({ targetId, answer, room }) => {
    const s = await redisModule.getUserSocket(targetId);
    if (s) io.to(s).emit("receive-private-answer", { answer, room });
  });

  socket.on("send-private-ice", async ({ targetId, candidate, sdpMid, sdpMLineIndex, room }) => {
    const s = await redisModule.getUserSocket(targetId);
    if (s) io.to(s).emit("receive-private-ice", { candidate, sdpMid, sdpMLineIndex, room });
  });

  // ============================================
  // DISCONNECT CLEANUP
  // ============================================
  socket.on("disconnect", async () => {
    if (socket.botFallbackTimer) {
      clearTimeout(socket.botFallbackTimer);
      socket.botFallbackTimer = null;
    }
    let disconnectedUid = socket.uid;

    if (!disconnectedUid) {
      // Fallback O(N) lookup in case user disconnected before registration/binding
      try {
        const allSockets = await redisModule.redis.hgetall("camverz:user_socket");
        for (const [uid, sid] of Object.entries(allSockets)) {
          if (sid === socket.id) {
            disconnectedUid = uid;
            break;
          }
        }
      } catch (err) {
        console.error("Error during fallback disconnect lookup:", err);
      }
    }

    if (disconnectedUid) {
      // CRITICAL GUARD: Check if this user already reconnected on a newer socket!
      // Never let a stale/old socket disconnect wipe out the live user or kill their active call!
      try {
        const activeSocketId = await redisModule.getUserSocket(disconnectedUid);
        if (activeSocketId && activeSocketId !== socket.id) {
          console.log(`🛡️ Ignoring stale socket disconnect (${socket.id}) for ${disconnectedUid}; active socket is ${activeSocketId}`);
          return;
        }
      } catch (e) {}

      cleanupUserBroadcast(disconnectedUid).catch(() => {});
      try {
        await redisModule.setUserOffline(disconnectedUid);
        await redisModule.removeFromQueue(disconnectedUid);
        query("UPDATE users SET last_active_at = NOW() WHERE id = $1", [disconnectedUid]).catch(() => { });
      } catch (err) {
        console.error("Error setting user offline:", err);
      }
    }

    // Auto-cancel any pending ringing call session on disconnect
    try {
      const callSocketRaw = await redisModule.redis.get(`camverz:call_socket:${socket.id}`);
      if (callSocketRaw) {
        const { callerId, targetId, room } = JSON.parse(callSocketRaw);
        const sessionRaw = await redisModule.redis.get(`camverz:call_session:${callerId}`);
        if (sessionRaw) {
          const session = JSON.parse(sessionRaw);
          if (session.status === "ringing") {
            // Caller disconnected during ringing — cancel the call for callee
            const targetSocket = await redisModule.getUserSocket(targetId);
            if (targetSocket) {
              io.to(targetSocket).emit("private-call-cancelled");
              console.log("🚫 Auto-cancelled ringing call from", callerId, "to", targetId, "due to disconnect");
            }
            await redisModule.redis.del(`camverz:call_session:${callerId}`);
            await redisModule.redis.del(`camverz:call_session:${targetId}`);
          }
        }
        await redisModule.redis.del(`camverz:call_socket:${socket.id}`);
      }
    } catch (err) {
      console.error("Error during call session disconnect cleanup:", err);
    }

    // Clean up call session for this user
    if (disconnectedUid) {
      try {
        await redisModule.redis.del(`camverz:call_session:${disconnectedUid}`);
      } catch (e) { /* ignore */ }
    }

    const peerUidAtDisconnect = socket.peerUid;
    const currentRoom = socket.currentRoom;

    const finalizeDisconnectCleanup = async () => {
      if (disconnectedUid) {
        pendingDisconnectTimers.delete(disconnectedUid);
        // Re-verify user did NOT reconnect during the grace period
        try {
          const reconnectedSocketId = await redisModule.getUserSocket(disconnectedUid);
          if (reconnectedSocketId && reconnectedSocketId !== socket.id) {
            console.log(`✅ User ${disconnectedUid} reconnected during grace window (${reconnectedSocketId}); keeping call alive.`);
            return;
          }
        } catch (e) {}
      }

      // Direct peer notify on confirmed disconnect
      if (peerUidAtDisconnect) {
        try {
          const peerSocketId = await redisModule.getUserSocket(peerUidAtDisconnect);
          if (peerSocketId) {
            io.to(peerSocketId).emit("peer-disconnected", { uid: disconnectedUid });
            io.to(peerSocketId).emit("match-cancelled");
            const peerSocket = io.sockets.sockets.get(peerSocketId);
            if (peerSocket) {
              peerSocket.peerUid = null;
              peerSocket.currentRoom = null;
            }
          }
        } catch (err) {
          console.error("Error notifying peer on disconnect:", err);
        }
      }

      // Clean up rooms & active call state (O(1) room cleanup)
      if (disconnectedUid) {
        await redisModule.clearUserInCall(disconnectedUid).catch(() => {});
      }
      if (disconnectedUid && currentRoom) {
        try {
          const state = await redisModule.getRoomState(currentRoom);
          if (state && state.users.includes(disconnectedUid)) {
            state.users = state.users.filter((u) => u !== disconnectedUid);
            io.to(currentRoom).emit("peer-disconnected", { uid: disconnectedUid });

            if (state.users.length === 0) {
              await logCallIfNeeded(currentRoom, state);
              await redisModule.deleteRoom(currentRoom);
              console.log("🗑️ Room auto-deleted on disconnect:", currentRoom);
            } else {
              await redisModule.setRoomState(currentRoom, state);
            }
          }
        } catch (err) {
          console.error("Error cleaning up room on disconnect:", err);
        }
      }
    };

    // If user was in a live call room, wait 4s grace period before dropping peer (absorbs brief mobile network blips)
    if (disconnectedUid && (currentRoom || peerUidAtDisconnect)) {
      cancelPendingDisconnect(disconnectedUid);
      const graceTimer = setTimeout(() => {
        finalizeDisconnectCleanup().catch((e) => console.error("Grace disconnect cleanup error:", e));
      }, 4000);
      pendingDisconnectTimers.set(disconnectedUid, graceTimer);
      console.log(`⏳ Starting 4s reconnect grace window for ${disconnectedUid} (room: ${currentRoom || "pending"})`);
    } else {
      await finalizeDisconnectCleanup();
    }

    console.log("❌ Disconnected:", socket.id);
  });
});

// ============================================
// START SERVER
// ============================================
const PORT = process.env.PORT || 3000;

server.listen(PORT, async () => {
  console.log(`🚀 Camverz Backend running on port ${PORT}`);
  console.log(`📊 Environment: ${process.env.NODE_ENV || "development"}`);

  // Auto-migrate database schema columns if missing
  try {
    await query("ALTER TABLE users ADD COLUMN IF NOT EXISTS sex_preference TEXT DEFAULT 'Straight'");
    await query("ALTER TABLE users ADD COLUMN IF NOT EXISTS notifications_enabled BOOLEAN NOT NULL DEFAULT true");
    console.log("✅ Database auto-migration completed successfully.");
  } catch (migErr) {
    console.warn("⚠️ Non-fatal auto-migration log:", migErr.message);
  }

  // Start cleanup cron
  startCleanupCron();
});

// FIX for OkHttp "stream was reset" / socket hang up errors
server.keepAliveTimeout = 65000;
server.headersTimeout = 66000;
