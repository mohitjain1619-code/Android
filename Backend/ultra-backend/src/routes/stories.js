const express = require("express");
const multer = require("multer");
const fs = require("fs");
const path = require("path");
const { execFile } = require("child_process");
const { queryOne, queryMany, query } = require("../config/database");
const redisModule = require("../config/redis");
const { requireAuth } = require("../middleware/auth");
const botEngagementService = require("../services/botEngagementService");

const ACTIVE_STORIES_CACHE_KEY = "camverz:active_stories:v1";

/**
 * Compress uploaded story media (video -> 720p H.264 faststart, image -> 1080px JPEG)
 * using ffmpeg when available; falls back cleanly to original file on failure.
 */
function compressStoryMedia(filePath, type) {
  return new Promise((resolve) => {
    const ext = type === "VIDEO" ? ".mp4" : ".jpg";
    const dir = path.dirname(filePath);
    const base = path.basename(filePath, path.extname(filePath));
    const outPath = path.join(dir, `${base}-opt${ext}`);

    const args = type === "VIDEO"
      ? [
          "-y", "-v", "error", "-i", filePath,
          "-vf", "scale='min(720,iw)':-2",
          "-c:v", "libx264", "-preset", "veryfast", "-crf", "27",
          "-movflags", "+faststart",
          "-c:a", "aac", "-b:a", "96k",
          outPath,
        ]
      : [
          "-y", "-v", "error", "-i", filePath,
          "-vf", "scale='min(1080,iw)':-2",
          "-q:v", "4",
          outPath,
        ];

    execFile("ffmpeg", args, { timeout: 45000 }, (err) => {
      if (err || !fs.existsSync(outPath)) {
        try { if (fs.existsSync(outPath)) fs.unlinkSync(outPath); } catch (_) {}
        return resolve(path.basename(filePath));
      }
      try {
        const origSize = fs.statSync(filePath).size;
        const newSize = fs.statSync(outPath).size;
        if (newSize > 1024 && newSize < origSize) {
          fs.unlinkSync(filePath);
          return resolve(path.basename(outPath));
        }
        fs.unlinkSync(outPath);
      } catch (_) {}
      resolve(path.basename(filePath));
    });
  });
}

const router = express.Router();

// Ensure uploads directory exists
const storiesDir = path.join(__dirname, "../../uploads/stories");
if (!fs.existsSync(storiesDir)) {
  fs.mkdirSync(storiesDir, { recursive: true });
}

// Multer storage configuration for stories uploads
const storage = multer.diskStorage({
  destination: (req, file, cb) => {
    cb(null, storiesDir);
  },
  filename: (req, file, cb) => {
    const uniqueSuffix = Date.now() + "-" + Math.round(Math.random() * 1e9);
    let ext = path.extname(file.originalname || "");
    if (!ext || ext.length === 0) {
      if (file.mimetype === "video/mp4" || (file.mimetype && file.mimetype.startsWith("video/"))) {
        ext = ".mp4";
      } else if (file.mimetype === "image/png") {
        ext = ".png";
      } else if (file.mimetype === "image/webp") {
        ext = ".webp";
      } else {
        ext = ".jpg";
      }
    }
    cb(null, `story-${uniqueSuffix}${ext}`);
  }
});

const upload = multer({
  storage: storage,
  limits: { fileSize: 15 * 1024 * 1024 } // Max 15MB file size
});

router.use(requireAuth);

// Admin Email Constraint constant
const ADMIN_EMAIL = "mohitjain1619@gmail.com";

// ============================================
// GET /api/stories/active — Fetch Active Stories grouped by user
// ============================================
router.get("/active", async (req, res) => {
  try {
    // Reviewer Sandbox: keep stories pristine and clean during review
    if (req.user && req.user.isReviewer) {
      return res.json({ ok: true, usersWithStories: [], stories: [] });
    }

    const currentUserId = req.user ? req.user.userId : null;

    // 1. Fetch base active stories from Redis cache (30s TTL) or PostgreSQL
    let baseRows = null;
    try {
      const cached = await redisModule.redis.get(ACTIVE_STORIES_CACHE_KEY);
      if (cached) {
        baseRows = JSON.parse(cached);
      }
    } catch (_) {}

    if (!baseRows) {
      baseRows = await queryMany(
        `SELECT s.*, u.name as user_name, u.avatar as user_avatar, u.photo_url as user_photo_url, u.email as user_email,
                (SELECT COUNT(*)::int
                 FROM story_views v
                 JOIN users vu ON vu.id = v.viewer_id
                 WHERE v.story_id = s.id AND v.viewer_id != s.user_id AND COALESCE(vu.is_bot, false) = false) as views_count
         FROM stories s
         JOIN users u ON u.id = s.user_id
         WHERE s.expires_at > NOW()
         ORDER BY s.created_at ASC`
      );
      try {
        await redisModule.redis.set(ACTIVE_STORIES_CACHE_KEY, JSON.stringify(baseRows), "EX", 30);
      } catch (_) {}
    }

    // 2. Fetch which stories this user has already viewed (tiny indexed lookup)
    const viewedSet = new Set();
    if (currentUserId && baseRows.length > 0) {
      const storyIds = baseRows.map((r) => r.id);
      const viewedRows = await queryMany(
        `SELECT story_id FROM story_views WHERE viewer_id = $1 AND story_id = ANY($2::uuid[])`,
        [currentUserId, storyIds]
      ).catch(() => []);
      for (const vr of viewedRows) {
        viewedSet.add(vr.story_id);
      }
    }

    const grouped = {};
    for (const r of baseRows) {
      // Validate local media existence if type is IMAGE or VIDEO
      if ((r.type === "IMAGE" || r.type === "VIDEO") && r.media_url) {
        let cleanMedia = r.media_url.replace(/^\/+/, "");
        if (cleanMedia.startsWith("uploads/")) {
          const diskPath = path.join(__dirname, "../../", cleanMedia);
          if (!fs.existsSync(diskPath)) {
            query("DELETE FROM stories WHERE id = $1", [r.id]).catch(() => {});
            try { await redisModule.redis.del(ACTIVE_STORIES_CACHE_KEY); } catch (_) {}
            continue;
          }
        }
      }

      const uId = r.user_id;
      if (!grouped[uId]) {
        grouped[uId] = {
          userId: uId,
          userName: r.user_name,
          userAvatar: r.user_avatar,
          userPhotoUrl: r.user_photo_url,
          userEmail: r.user_email,
          stories: []
        };
      }
      grouped[uId].stories.push({
        id: r.id,
        userId: r.user_id,
        type: r.type,
        mediaUrl: r.media_url,
        textContent: r.text_content,
        textColor: r.text_color,
        bgGradient: r.bg_gradient,
        viewsCount: r.views_count || 0,
        hasViewed: viewedSet.has(r.id),
        createdAt: new Date(r.created_at).getTime(),
        expiresAt: new Date(r.expires_at).getTime()
      });
    }

    res.json({ ok: true, usersWithStories: Object.values(grouped) });
  } catch (err) {
    console.error("Get active stories error:", err);
    res.status(500).json({ ok: false, error: "Internal server error" });
  }
});

// ============================================
// POST /api/stories/:id/view — Record story view
// ============================================
router.post("/:id/view", async (req, res) => {
  try {
    const storyId = req.params.id;
    const viewerId = req.user.userId;

    if (!storyId || !viewerId) {
      return res.status(400).json({ ok: false, error: "Missing storyId or viewerId" });
    }

    // Do NOT count the story author viewing their own story
    const story = await queryOne("SELECT user_id FROM stories WHERE id = $1", [storyId]);
    if (!story || story.user_id === viewerId) {
      return res.json({ ok: true, message: "Own story view ignored" });
    }

    const insertRes = await query(
      `INSERT INTO story_views (story_id, viewer_id)
       VALUES ($1, $2)
       ON CONFLICT (story_id, viewer_id) DO NOTHING
       RETURNING id`,
      [storyId, viewerId]
    );

    if (insertRes && insertRes.rowCount > 0) {
      try { await redisModule.redis.del(ACTIVE_STORIES_CACHE_KEY); } catch (_) {}
      const io = req.app.get("io");
      if (io) {
        io.emit("story-viewed", { storyId, viewerId });
        io.emit("realmeet-stories-updated");
      }
    }

    res.json({ ok: true, message: "Story view recorded" });
  } catch (err) {
    console.error("Record story view error:", err);
    res.status(500).json({ ok: false, error: "Internal server error" });
  }
});

// ============================================
// GET /api/stories/:id/viewers — Get story viewers list
// ============================================
router.get("/:id/viewers", async (req, res) => {
  try {
    const storyId = req.params.id;
    const story = await queryOne("SELECT * FROM stories WHERE id = $1", [storyId]);
    if (!story) {
      return res.status(404).json({ ok: false, error: "Story not found" });
    }

    if (story.user_id !== req.user.userId && req.user.email !== ADMIN_EMAIL) {
      return res.status(403).json({ ok: false, error: "Access denied" });
    }

    const viewers = await queryMany(
      `SELECT v.created_at as viewed_at, (EXTRACT(EPOCH FROM v.created_at)*1000)::bigint as viewed_at_ms, u.id, u.name, u.avatar, u.photo_url
       FROM story_views v
       JOIN users u ON u.id = v.viewer_id
       WHERE v.story_id = $1 AND v.viewer_id != $2 AND COALESCE(u.is_bot, false) = false
       ORDER BY v.created_at DESC`,
      [storyId, story.user_id]
    );

    res.json({ ok: true, viewCount: viewers.length, viewers });
  } catch (err) {
    console.error("Get story viewers error:", err);
    res.status(500).json({ ok: false, error: "Internal server error" });
  }
});

// ============================================
// POST /api/stories/upload — Upload/Publish Story (Admin-Only)
// ============================================
router.post("/upload", upload.single("media"), async (req, res) => {
  try {
    if (req.user.email !== ADMIN_EMAIL) {
      return res.status(403).json({ ok: false, error: "Access denied. Admin only." });
    }

    const { type, textContent, textColor, bgGradient } = req.body;
    if (!type) {
      return res.status(400).json({ ok: false, error: "Missing story type" });
    }

    let mediaUrl = null;
    if (type === "IMAGE" || type === "VIDEO") {
      if (!req.file) {
        return res.status(400).json({ ok: false, error: "Missing media file attachment" });
      }
      const uploadedPath = path.join(storiesDir, req.file.filename);
      const finalFilename = await compressStoryMedia(uploadedPath, type);
      mediaUrl = `/uploads/stories/${finalFilename}`;
    }

    const inserted = await queryOne(
      `INSERT INTO stories (user_id, type, media_url, text_content, text_color, bg_gradient)
       VALUES ($1, $2, $3, $4, $5, $6)
       RETURNING *`,
      [req.user.userId, type, mediaUrl, textContent || "", textColor || "#FFFFFF", bgGradient || ""]
    );

    try { await redisModule.redis.del(ACTIVE_STORIES_CACHE_KEY); } catch (_) {}

    const io = req.app.get("io");
    if (io) {
      io.emit("realmeet-stories-updated");
    }

    res.json({ ok: true, story: inserted });
  } catch (err) {
    console.error("Upload story error:", err);
    res.status(500).json({ ok: false, error: "Internal server error" });
  }
});

// ============================================
// DELETE /api/stories/:id — Delete Story (Admin-Only)
// ============================================
router.delete("/:id", async (req, res) => {
  try {
    if (req.user.email !== ADMIN_EMAIL) {
      return res.status(403).json({ ok: false, error: "Access denied. Admin only." });
    }

    const story = await queryOne("SELECT * FROM stories WHERE id = $1", [req.params.id]);
    if (!story) {
      return res.status(404).json({ ok: false, error: "Story not found" });
    }

    if (story.media_url) {
      const filename = path.basename(story.media_url);
      const filePath = path.join(storiesDir, filename);
      if (fs.existsSync(filePath)) {
        fs.unlinkSync(filePath);
      }
    }

    await query("DELETE FROM stories WHERE id = $1", [req.params.id]);
    try { await redisModule.redis.del(ACTIVE_STORIES_CACHE_KEY); } catch (_) {}

    const io = req.app.get("io");
    if (io) {
      io.emit("realmeet-stories-updated");
    }

    res.json({ ok: true, message: "Story deleted successfully" });
  } catch (err) {
    console.error("Delete story error:", err);
    res.status(500).json({ ok: false, error: "Internal server error" });
  }
});

module.exports = router;
