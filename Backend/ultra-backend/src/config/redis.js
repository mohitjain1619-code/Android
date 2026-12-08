const Redis = require("ioredis");

const redis = new Redis({
  host: process.env.REDIS_HOST || "localhost",
  port: parseInt(process.env.REDIS_PORT || "6379"),
  password: process.env.REDIS_PASSWORD || undefined,
  maxRetriesPerRequest: 3,
  retryStrategy(times) {
    const delay = Math.min(times * 200, 5000);
    return delay;
  },
  lazyConnect: false,
});

redis.on("connect", () => {
  console.log("✅ Redis connected");
});

redis.on("error", (err) => {
  console.error("❌ Redis error:", err.message);
});

// ============================================
// ONLINE USERS
// ============================================
const ONLINE_KEY = "camverz:online";
const USER_SOCKET_KEY = "camverz:user_socket";

async function setUserOnline(uid, socketId) {
  await redis.hset(USER_SOCKET_KEY, uid, socketId);
  await redis.sadd(ONLINE_KEY, uid);
}

async function setUserOffline(uid) {
  await redis.hdel(USER_SOCKET_KEY, uid);
  await redis.srem(ONLINE_KEY, uid);
}

async function getUserSocket(uid) {
  return await redis.hget(USER_SOCKET_KEY, uid);
}

async function getOnlineCount() {
  return await redis.scard(ONLINE_KEY);
}

async function isUserOnline(uid) {
  return await redis.sismember(ONLINE_KEY, uid);
}

// ============================================
// MATCHMAKING QUEUE (Partitioned Sets)
// ============================================
const USER_QUEUE_KEY = "camverz:user_queue_key";

function getQueueKeys(gender, category) {
  const gen = String(gender || "").toLowerCase().trim();
  const cat = String(category || "").toLowerCase().trim();
  let myQueueKey = "";
  let targetQueueKey = "";

  if (cat === "straight") {
    myQueueKey = `camverz:queue:straight:${gen}`;
    targetQueueKey = `camverz:queue:straight:${gen === "male" ? "female" : "male"}`;
  } else if (cat === "gay") {
    myQueueKey = "camverz:queue:gay";
    targetQueueKey = "camverz:queue:gay";
  } else if (cat === "lesbian") {
    myQueueKey = "camverz:queue:lesbian";
    targetQueueKey = "camverz:queue:lesbian";
  } else {
    // Fallback for general matching
    myQueueKey = "camverz:queue:general";
    targetQueueKey = "camverz:queue:general";
  }

  return { myQueueKey, targetQueueKey };
}

async function addToQueue(uid, gender, category) {
  const { myQueueKey } = getQueueKeys(gender, category);
  
  // Track which queue key this user is inside
  await redis.hset(USER_QUEUE_KEY, uid, myQueueKey);
  // Add user to their partitioned queue set
  await redis.sadd(myQueueKey, uid);
}

async function removeFromQueue(uid) {
  const myQueueKey = await redis.hget(USER_QUEUE_KEY, uid);
  if (myQueueKey) {
    await redis.srem(myQueueKey, uid);
  }
  await redis.hdel(USER_QUEUE_KEY, uid);
}

async function popFromQueue(queueKey) {
  return await redis.spop(queueKey);
}

// ============================================
// ROOM STATE
// ============================================
const ROOM_KEY = "camverz:rooms";

async function setRoomState(room, state) {
  await redis.hset(ROOM_KEY, room, JSON.stringify(state));
  await redis.expire(ROOM_KEY, 86400);
}

async function getRoomState(room) {
  const data = await redis.hget(ROOM_KEY, room);
  return data ? JSON.parse(data) : null;
}

async function deleteRoom(room) {
  await redis.hdel(ROOM_KEY, room);
}

async function getAllRooms() {
  const all = await redis.hgetall(ROOM_KEY);
  const rooms = {};
  for (const [key, val] of Object.entries(all)) {
    rooms[key] = JSON.parse(val);
  }
  return rooms;
}

// ============================================
// RATE LIMITING
// ============================================
async function checkRateLimit(key, maxRequests, windowSeconds) {
  const current = await redis.incr(key);
  if (current === 1) {
    await redis.expire(key, windowSeconds);
  }
  return current <= maxRequests;
}

// ============================================
// HEALTH CHECK
// ============================================
async function healthCheck() {
  try {
    await redis.ping();
    return true;
  } catch {
    return false;
  }
}

// ============================================
// AUTOLOGIN TOKENS
// ============================================
async function setAutologinToken(token, userId) {
  const key = `camverz:autologin:${token}`;
  await redis.set(key, userId, "EX", 300); // Expires in 5 minutes (300 seconds)
}

async function getAutologinUser(token) {
  const key = `camverz:autologin:${token}`;
  const userId = await redis.get(key);
  if (userId) {
    await redis.del(key); // One-time use token
  }
  return userId;
}

// ============================================
// ACTIVE CALL & MATCH PERMUTATION / COOLDOWNS
// ============================================
const ACTIVE_CALL_PREFIX = "camverz:active_call:";
const SEARCHING_PREFIX = "camverz:searching:";
const LAST_ACTIVE_SYNC_PREFIX = "camverz:last_active_sync:";
const CONNECTED_SET_PREFIX = "camverz:match_connected:";
const PAIR_COOLDOWN_PREFIX = "camverz:bcast_pair_cd:";
const RECV_COOLDOWN_PREFIX = "camverz:bcast_recv_cd:";
const CURSOR_PREFIX = "camverz:bcast_cursor:";

async function setUserSearching(uid, isSearching) {
  if (!uid) return;
  if (isSearching) {
    await redis.set(`${SEARCHING_PREFIX}${uid}`, "1", "EX", 60);
  } else {
    await redis.del(`${SEARCHING_PREFIX}${uid}`);
  }
}

async function isUserSearching(uid) {
  if (!uid) return false;
  return !!(await redis.get(`${SEARCHING_PREFIX}${uid}`));
}

async function touchUserLastActive(uid, queryFn) {
  if (!uid || !queryFn) return;
  try {
    const acquired = await redis.set(`${LAST_ACTIVE_SYNC_PREFIX}${uid}`, "1", "EX", 300, "NX");
    if (acquired === "OK") {
      queryFn("UPDATE users SET last_active_at = NOW() WHERE id = $1", [uid]).catch(() => {});
    }
  } catch (e) {}
}

async function setUserInCall(uid, room) {
  if (!uid) return;
  await redis.set(`${ACTIVE_CALL_PREFIX}${uid}`, room || "active", "EX", 3600);
}

async function clearUserInCall(uid) {
  if (!uid) return;
  await redis.del(`${ACTIVE_CALL_PREFIX}${uid}`);
}

async function isUserInCall(uid) {
  if (!uid) return false;
  const [active, session] = await redis.mget(`${ACTIVE_CALL_PREFIX}${uid}`, `camverz:call_session:${uid}`);
  return !!(active || session);
}

function normalizeCat(category) {
  const c = String(category || "straight").toLowerCase().trim();
  return (c === "gay" || c === "lesbian") ? c : "straight";
}

async function markMatchConnected(uidA, uidB, category) {
  if (!uidA || !uidB || uidA === uidB) return;
  const cat = normalizeCat(category);
  const keyA = `${CONNECTED_SET_PREFIX}${uidA}:${cat}`;
  const keyB = `${CONNECTED_SET_PREFIX}${uidB}:${cat}`;
  const pipe = redis.pipeline();
  pipe.sadd(keyA, uidB);
  pipe.expire(keyA, 604800); // 7 days
  pipe.sadd(keyB, uidA);
  pipe.expire(keyB, 604800);
  await pipe.exec();
}

async function isMatchConnected(uidA, uidB, category) {
  if (!uidA || !uidB) return false;
  const keyA = `${CONNECTED_SET_PREFIX}${uidA}:${normalizeCat(category)}`;
  return (await redis.sismember(keyA, uidB)) === 1;
}

async function getConnectedSet(uid, category) {
  if (!uid) return new Set();
  const key = `${CONNECTED_SET_PREFIX}${uid}:${normalizeCat(category)}`;
  const members = await redis.smembers(key);
  return new Set(members || []);
}

async function resetConnectedSet(uid, category) {
  if (!uid) return;
  const cat = normalizeCat(category);
  await redis.del(`${CONNECTED_SET_PREFIX}${uid}:${cat}`);
  await redis.del(`${CURSOR_PREFIX}${uid}:${cat}`);
}

async function getBroadcastCursor(uid, category) {
  if (!uid) return 0;
  const val = await redis.get(`${CURSOR_PREFIX}${uid}:${normalizeCat(category)}`);
  const parsed = parseInt(val || "0", 10);
  return Number.isFinite(parsed) && parsed >= 0 ? parsed : 0;
}

async function setBroadcastCursor(uid, category, offset) {
  if (!uid) return;
  await redis.set(`${CURSOR_PREFIX}${uid}:${normalizeCat(category)}`, String(Math.max(0, offset)), "EX", 86400);
}

async function getBroadcastFilterState(callerUid, candidateIds) {
  if (!candidateIds || candidateIds.length === 0) {
    return { activeCallMap: new Set(), searchingMap: new Set(), pairCdMap: new Set(), recvCdMap: new Set(), socketMap: {} };
  }
  const pipe = redis.pipeline();
  for (const id of candidateIds) pipe.get(`${ACTIVE_CALL_PREFIX}${id}`);
  for (const id of candidateIds) pipe.get(`camverz:call_session:${id}`);
  for (const id of candidateIds) pipe.get(`${PAIR_COOLDOWN_PREFIX}${callerUid}:${id}`);
  for (const id of candidateIds) pipe.get(`${RECV_COOLDOWN_PREFIX}${id}`);
  for (const id of candidateIds) pipe.get(`${SEARCHING_PREFIX}${id}`);
  pipe.hmget(USER_SOCKET_KEY, ...candidateIds);

  const results = await pipe.exec();
  const n = candidateIds.length;
  const activeCallMap = new Set();
  const searchingMap = new Set();
  const pairCdMap = new Set();
  const recvCdMap = new Set();
  const socketMap = {};

  for (let i = 0; i < n; i++) {
    const activeVal = results[i] && results[i][1];
    const sessVal = results[n + i] && results[n + i][1];
    if (activeVal || sessVal) activeCallMap.add(candidateIds[i]);
    if (results[2 * n + i] && results[2 * n + i][1]) pairCdMap.add(candidateIds[i]);
    if (results[3 * n + i] && results[3 * n + i][1]) recvCdMap.add(candidateIds[i]);
    if (results[4 * n + i] && results[4 * n + i][1]) searchingMap.add(candidateIds[i]);
  }
  const socketArr = (results[5 * n] && results[5 * n][1]) || [];
  for (let i = 0; i < n; i++) {
    if (socketArr[i]) socketMap[candidateIds[i]] = socketArr[i];
  }

  return { activeCallMap, searchingMap, pairCdMap, recvCdMap, socketMap };
}

async function markBroadcastNotified(callerUid, candidateIds, pairCooldownSec = 600, recvCooldownSec = 20) {
  if (!callerUid || !candidateIds || candidateIds.length === 0) return;
  const pipe = redis.pipeline();
  for (const id of candidateIds) {
    pipe.set(`${PAIR_COOLDOWN_PREFIX}${callerUid}:${id}`, "1", "EX", pairCooldownSec);
    pipe.set(`${RECV_COOLDOWN_PREFIX}${id}`, "1", "EX", recvCooldownSec);
  }
  await pipe.exec();
}

module.exports = {
  redis,
  setUserOnline,
  setUserOffline,
  getUserSocket,
  getOnlineCount,
  isUserOnline,
  addToQueue,
  removeFromQueue,
  getQueueKeys,
  popFromQueue,
  setRoomState,
  getRoomState,
  deleteRoom,
  getAllRooms,
  checkRateLimit,
  setAutologinToken,
  getAutologinUser,
  healthCheck,
  setUserInCall,
  clearUserInCall,
  isUserInCall,
  setUserSearching,
  isUserSearching,
  touchUserLastActive,
  markMatchConnected,
  isMatchConnected,
  getConnectedSet,
  resetConnectedSet,
  getBroadcastCursor,
  setBroadcastCursor,
  getBroadcastFilterState,
  markBroadcastNotified,
};
