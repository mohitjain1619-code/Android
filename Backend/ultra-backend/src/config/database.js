const { Pool } = require("pg");

const poolMax = parseInt(process.env.PG_POOL_MAX || "50", 10);

const poolConfig = process.env.DATABASE_URL
  ? {
      connectionString: process.env.DATABASE_URL,
      ssl: process.env.DATABASE_URL.includes("render.com") || process.env.NODE_ENV === "production"
        ? { rejectUnauthorized: false }
        : false,
      max: poolMax,
      idleTimeoutMillis: 30000,
      connectionTimeoutMillis: 5000,
    }
  : {
      host: process.env.POSTGRES_HOST || "localhost",
      port: parseInt(process.env.POSTGRES_PORT || "5432"),
      database: process.env.POSTGRES_DB || "camverz",
      user: process.env.POSTGRES_USER || "camverz",
      password: process.env.POSTGRES_PASSWORD || "camverz_dev_2024",
      max: poolMax,
      idleTimeoutMillis: 30000,
      connectionTimeoutMillis: 5000,
    };

const pool = new Pool(poolConfig);

// Test connection on startup
pool.on("connect", () => {
  console.log("✅ PostgreSQL connected");
});

pool.on("error", (err) => {
  console.error("❌ PostgreSQL pool error:", err);
});

// Helper: execute a query
async function query(text, params) {
  const start = Date.now();
  const res = await pool.query(text, params);
  const duration = Date.now() - start;
  if (process.env.NODE_ENV === "development" && duration > 100) {
    console.log(`⚠️ Slow query (${duration}ms):`, text.substring(0, 80));
  }
  return res;
}

// Helper: get a single row
async function queryOne(text, params) {
  const res = await query(text, params);
  return res.rows[0] || null;
}

// Helper: get multiple rows
async function queryMany(text, params) {
  const res = await query(text, params);
  return res.rows;
}

// Health check
async function healthCheck() {
  try {
    await pool.query("SELECT 1");
    return true;
  } catch {
    return false;
  }
}

// Run automatic migrations
async function runMigrations() {
  try {
    console.log("🔄 Checking database migrations...");
    
    // Check if users table exists (to detect fresh database)
    const checkTable = await pool.query(`
      SELECT EXISTS (
        SELECT FROM information_schema.tables 
        WHERE table_name = 'users'
      );
    `);
    const tableExists = checkTable.rows[0].exists;

    if (!tableExists) {
      console.log("🚀 Fresh database detected! Initializing base schema from schema.sql...");
      const fs = require("fs");
      const path = require("path");
      const schemaPath = path.join(__dirname, "../../db/schema.sql");
      const schemaSql = fs.readFileSync(schemaPath, "utf8");
      
      // Execute the schema SQL
      await pool.query(schemaSql);
      console.log("✅ Base schema imported successfully!");
    }

    // 1. Add has_free_trial to users if not exists
    await pool.query(`
      ALTER TABLE users 
      ADD COLUMN IF NOT EXISTS has_free_trial BOOLEAN NOT NULL DEFAULT true;
    `);
    
    // 2. Create user_devices table if not exists
    await pool.query(`
      CREATE TABLE IF NOT EXISTS user_devices (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        device_id TEXT NOT NULL,
        user_id UUID REFERENCES users(id) ON DELETE CASCADE,
        platform TEXT NOT NULL,
        ip_address TEXT DEFAULT '',
        user_agent TEXT DEFAULT '',
        first_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
        last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
        UNIQUE(device_id, user_id)
      );
    `);
    
    // 3. Create index on user_devices if not exists
    await pool.query(`
      CREATE INDEX IF NOT EXISTS idx_user_devices_device_id ON user_devices(device_id);
    `);

    // 4. Add is_premium to users if not exists
    await pool.query(`
      ALTER TABLE users 
      ADD COLUMN IF NOT EXISTS is_premium BOOLEAN NOT NULL DEFAULT false;
    `);

    // 7. Add country to users if not exists
    await pool.query(`
      ALTER TABLE users 
      ADD COLUMN IF NOT EXISTS country TEXT;
    `);

    // 8. Create ad_analytics_logs table if not exists
    await pool.query(`
      CREATE TABLE IF NOT EXISTS ad_analytics_logs (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        user_id UUID REFERENCES users(id) ON DELETE CASCADE,
        event_type TEXT NOT NULL,
        ad_type TEXT NOT NULL DEFAULT 'rewarded',
        ad_network TEXT DEFAULT 'admob',
        status TEXT NOT NULL DEFAULT 'DELIVERED',
        error_code TEXT DEFAULT '',
        error_message TEXT DEFAULT '',
        platform TEXT DEFAULT 'android',
        placement TEXT DEFAULT 'general',
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );
      ALTER TABLE ad_analytics_logs ADD COLUMN IF NOT EXISTS placement TEXT DEFAULT 'general';
      CREATE INDEX IF NOT EXISTS idx_ad_analytics_user_id ON ad_analytics_logs(user_id);
      CREATE INDEX IF NOT EXISTS idx_ad_analytics_created_at ON ad_analytics_logs(created_at);
      CREATE INDEX IF NOT EXISTS idx_ad_analytics_placement ON ad_analytics_logs(placement);

      -- Retroactive smart placement backfill for historical logs
      UPDATE ad_analytics_logs
      SET placement = 'connecting_native'
      WHERE (placement = 'general' OR placement IS NULL OR placement = '')
        AND ad_type = 'native';

      DO $$
      BEGIN
        IF EXISTS (SELECT FROM information_schema.tables WHERE table_name = 'call_logs') THEN
          UPDATE ad_analytics_logs l
          SET placement = 'call_duration_120s'
          FROM call_logs cl
          WHERE (l.placement = 'general' OR l.placement IS NULL OR l.placement = '' OR l.placement = 'call_exit')
            AND l.ad_type = 'interstitial'
            AND (l.user_id = cl.caller_id OR l.user_id = cl.receiver_id)
            AND cl.duration_seconds >= 120
            AND ABS(EXTRACT(EPOCH FROM (l.created_at - cl.created_at))) <= 180;

          UPDATE ad_analytics_logs l
          SET placement = 'call_count_threshold'
          FROM call_logs cl
          WHERE (l.placement = 'general' OR l.placement IS NULL OR l.placement = '' OR l.placement = 'call_exit')
            AND l.ad_type = 'interstitial'
            AND (l.user_id = cl.caller_id OR l.user_id = cl.receiver_id)
            AND cl.duration_seconds < 120
            AND ABS(EXTRACT(EPOCH FROM (l.created_at - cl.created_at))) <= 180;

          -- Interstitials with NO call log were preloaded on app start, NOT after a call
          UPDATE ad_analytics_logs l
          SET placement = 'app_start_preload'
          WHERE l.ad_type = 'interstitial'
            AND (l.placement = 'call_exit' OR l.placement = 'general' OR l.placement IS NULL OR l.placement = '')
            AND NOT EXISTS (
              SELECT 1 FROM call_logs cl
              WHERE (l.user_id = cl.caller_id OR l.user_id = cl.receiver_id)
                AND ABS(EXTRACT(EPOCH FROM (l.created_at - cl.created_at))) <= 180
            );
        ELSE
          UPDATE ad_analytics_logs
          SET placement = 'app_start_preload'
          WHERE (placement = 'general' OR placement IS NULL OR placement = '' OR placement = 'call_exit')
            AND ad_type = 'interstitial';
        END IF;
      END $$;

      UPDATE ad_analytics_logs
      SET placement = 'main_screen_reward'
      WHERE (placement = 'general' OR placement IS NULL OR placement = '')
        AND ad_type = 'rewarded';
    `);

    // 7. Add subscription fields to users
    await pool.query(`
      ALTER TABLE users 
      ADD COLUMN IF NOT EXISTS plan_name TEXT,
      ADD COLUMN IF NOT EXISTS plan_is_ad_free BOOLEAN NOT NULL DEFAULT false,
      ADD COLUMN IF NOT EXISTS plan_expires_at TIMESTAMPTZ,
      ADD COLUMN IF NOT EXISTS plan_started_at TIMESTAMPTZ;
    `);

    // 8. Add sex_preference and notifications_enabled to users
    await pool.query(`
      ALTER TABLE users 
      ADD COLUMN IF NOT EXISTS sex_preference TEXT NOT NULL DEFAULT 'Straight',
      ADD COLUMN IF NOT EXISTS notifications_enabled BOOLEAN NOT NULL DEFAULT true;
    `);

    // 9. Add database speed indexes to prevent slow queries on active feeds
    await pool.query(`
      CREATE INDEX IF NOT EXISTS idx_posts_expiry_at ON posts(expiry_at);
      CREATE INDEX IF NOT EXISTS idx_posts_created_at ON posts(created_at);
      CREATE INDEX IF NOT EXISTS idx_post_likes_post_id ON post_likes(post_id);
      CREATE INDEX IF NOT EXISTS idx_comments_post_id ON comments(post_id);
      CREATE INDEX IF NOT EXISTS idx_follows_follower_id ON follows(follower_id);
      CREATE INDEX IF NOT EXISTS idx_follows_following_id ON follows(following_id);
    `);

    // 10. Create Real Meet Community Posts Table
    await pool.query(`
      CREATE TABLE IF NOT EXISTS community_posts (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        type TEXT NOT NULL,
        purpose TEXT DEFAULT '',
        location TEXT DEFAULT '',
        meeting_time TEXT DEFAULT '',
        description TEXT DEFAULT '',
        capacity INTEGER DEFAULT 0,
        target_gender TEXT DEFAULT '',
        relationship_status TEXT DEFAULT '',
        interests TEXT DEFAULT '',
        list_visibility TEXT NOT NULL DEFAULT 'PRIVATE',
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );
      CREATE INDEX IF NOT EXISTS idx_community_posts_type ON community_posts(type);
      CREATE INDEX IF NOT EXISTS idx_community_posts_user_id ON community_posts(user_id);
    `);

    // 11. Create Real Meet Community Requests Table
    await pool.query(`
      CREATE TABLE IF NOT EXISTS community_requests (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        post_id UUID NOT NULL REFERENCES community_posts(id) ON DELETE CASCADE,
        poster_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        applicant_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        message TEXT DEFAULT '',
        contact_preference TEXT DEFAULT '',
        status TEXT NOT NULL DEFAULT 'PENDING',
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
        UNIQUE(post_id, applicant_user_id)
      );
      CREATE INDEX IF NOT EXISTS idx_community_requests_post_id ON community_requests(post_id);
      CREATE INDEX IF NOT EXISTS idx_community_requests_applicant ON community_requests(applicant_user_id);
    `);

    // 12. Create Saved Party Posts Table
    await pool.query(`
      CREATE TABLE IF NOT EXISTS saved_parties (
        user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        post_id UUID NOT NULL REFERENCES community_posts(id) ON DELETE CASCADE,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
        PRIMARY KEY (user_id, post_id)
      );
    `);

    // 13. Create Host Announcements for Parties Table
    await pool.query(`
      CREATE TABLE IF NOT EXISTS party_announcements (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        party_id UUID NOT NULL REFERENCES community_posts(id) ON DELETE CASCADE,
        host_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        text TEXT NOT NULL,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );
    `);

    // 14. Add community_post_id to notifications
    await pool.query(`
      ALTER TABLE notifications 
      ADD COLUMN IF NOT EXISTS community_post_id UUID REFERENCES community_posts(id) ON DELETE CASCADE;
    `);

    // 15. Create Stories Table
    await pool.query(`
      CREATE TABLE IF NOT EXISTS stories (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        type TEXT NOT NULL,
        media_url TEXT,
        text_content TEXT,
        text_color TEXT,
        bg_gradient TEXT,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
        expires_at TIMESTAMPTZ NOT NULL DEFAULT (NOW() + INTERVAL '24 hours')
      );
      CREATE INDEX IF NOT EXISTS idx_stories_expires_at ON stories(expires_at);
    `);

    // 16. Create Story Views Table
    await pool.query(`
      CREATE TABLE IF NOT EXISTS story_views (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        story_id UUID NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
        viewer_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
        UNIQUE(story_id, viewer_id)
      );
      CREATE INDEX IF NOT EXISTS idx_story_views_story_id ON story_views(story_id);
    `);

    // 17. Add FCM Token & Timestamp to Users for Push Notifications
    await pool.query(`
      ALTER TABLE users 
      ADD COLUMN IF NOT EXISTS fcm_token TEXT,
      ADD COLUMN IF NOT EXISTS fcm_updated_at TIMESTAMPTZ DEFAULT NOW();

      CREATE INDEX IF NOT EXISTS idx_users_fcm_token ON users(fcm_token) WHERE fcm_token IS NOT NULL;
    `);

    // 18. Add deleted_for column to messages table for per-user soft delete ("Delete for me")
    await pool.query(`
      ALTER TABLE messages 
      ADD COLUMN IF NOT EXISTS deleted_for UUID[] DEFAULT '{}';

      CREATE INDEX IF NOT EXISTS idx_messages_deleted_for ON messages USING GIN (deleted_for);
    `);

    // 19. Add Reply-To message support
    await pool.query(`
      ALTER TABLE messages 
      ADD COLUMN IF NOT EXISTS reply_to_id UUID,
      ADD COLUMN IF NOT EXISTS reply_to_text TEXT,
      ADD COLUMN IF NOT EXISTS reply_to_sender_name TEXT;

      CREATE INDEX IF NOT EXISTS idx_messages_reply_to_id ON messages(reply_to_id) WHERE reply_to_id IS NOT NULL;
    `);

    // 20. Ensure comments table, parent_id column for nested replies, and comment_likes table exist
    await pool.query(`
      CREATE TABLE IF NOT EXISTS comments (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
        user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        text TEXT NOT NULL,
        parent_id UUID,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );

      ALTER TABLE comments ADD COLUMN IF NOT EXISTS parent_id UUID REFERENCES comments(id) ON DELETE CASCADE;
      CREATE INDEX IF NOT EXISTS idx_comments_post_id ON comments(post_id);
      CREATE INDEX IF NOT EXISTS idx_comments_user_id ON comments(user_id);
      CREATE INDEX IF NOT EXISTS idx_comments_parent_id ON comments(parent_id);

      CREATE TABLE IF NOT EXISTS comment_likes (
        comment_id UUID NOT NULL REFERENCES comments(id) ON DELETE CASCADE,
        user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
        PRIMARY KEY (comment_id, user_id)
      );
      CREATE INDEX IF NOT EXISTS idx_comment_likes_comment ON comment_likes(comment_id);

      -- Bot Engine columns
      ALTER TABLE users ADD COLUMN IF NOT EXISTS is_bot BOOLEAN NOT NULL DEFAULT false;
      ALTER TABLE users ADD COLUMN IF NOT EXISTS bot_personality TEXT DEFAULT 'friendly';
      ALTER TABLE users ADD COLUMN IF NOT EXISTS last_active_at TIMESTAMPTZ DEFAULT NOW();
      CREATE INDEX IF NOT EXISTS idx_users_is_bot ON users(is_bot);
      CREATE INDEX IF NOT EXISTS idx_users_last_active ON users(last_active_at);
      CREATE INDEX IF NOT EXISTS idx_users_broadcast_pool
        ON users (LOWER(TRIM(gender)), last_active_at DESC NULLS LAST, id ASC)
        WHERE COALESCE(is_bot, false) = false AND COALESCE(notifications_enabled, true) = true;
      CREATE INDEX IF NOT EXISTS idx_call_logs_caller_created ON call_logs(caller_id, created_at DESC);
      CREATE INDEX IF NOT EXISTS idx_call_logs_receiver_created ON call_logs(receiver_id, created_at DESC);

      -- Level 4 Retention Push Notification Logs Table
      CREATE TABLE IF NOT EXISTS user_retention_logs (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        hook_type TEXT NOT NULL,
        bot_id UUID REFERENCES users(id) ON DELETE SET NULL,
        title TEXT,
        body TEXT,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );
      CREATE INDEX IF NOT EXISTS idx_retention_logs_user_hook ON user_retention_logs(user_id, hook_type, created_at);
    `);

    // Ensure bot profiles are seeded
    try {
      const botService = require("../services/botEngagementService");
      if (botService && botService.ensureBotsSeeded) {
        await botService.ensureBotsSeeded();
      }
    } catch (e) {
      console.warn("Bot seeding deferred:", e.message);
    }

    // Auto-clean any historical leaked AI meta-thought messages from DB
    try {
      await pool.query(`
        DELETE FROM messages 
        WHERE text ILIKE '%the user is asking%' 
           OR text ILIKE '%i need to respond as%' 
           OR text ILIKE '%the prompt allows%' 
           OR text ILIKE '%dirty talk without judgment%';
      `);
    } catch (e) {
      console.warn("Message leak cleanup notice:", e.message);
    }

    console.log("✅ Database migrations, FCM columns, message deleted_for, reply-to support, and speed indexing applied successfully!");
  } catch (err) {
    console.error("❌ Failed to apply database migrations or indexes:", err.message);
  }
}

// Trigger migrations only on primary worker in PM2 cluster
if (!process.env.NODE_APP_INSTANCE || process.env.NODE_APP_INSTANCE === "0") {
  runMigrations();
}

module.exports = { pool, query, queryOne, queryMany, healthCheck };
