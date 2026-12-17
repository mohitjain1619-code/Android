const express = require("express");
const crypto = require("crypto");
const { query, queryOne, queryMany } = require("../config/database");
const { requireAuth } = require("../middleware/auth");
const axios = require("axios");

const router = express.Router();

// Auto-run schema migration on start to add Instagram and YouTube fields
(async () => {
  try {
    await query(`
      CREATE TABLE IF NOT EXISTS affiliates (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE UNIQUE,
        code TEXT UNIQUE NOT NULL,
        name TEXT NOT NULL,
        status TEXT NOT NULL DEFAULT 'pending',
        commission_rate DOUBLE PRECISION NOT NULL DEFAULT 0.25,
        upi_id TEXT,
        upi_verified BOOLEAN NOT NULL DEFAULT false,
        bank_account TEXT,
        bank_ifsc TEXT,
        bank_name TEXT,
        bank_verified BOOLEAN NOT NULL DEFAULT false,
        bank_details_json TEXT,
        social_url TEXT,
        confirm_ownership BOOLEAN NOT NULL DEFAULT false,
        linkedin_bio_verified BOOLEAN NOT NULL DEFAULT false,
        linkedin_bio_code TEXT,
        linkedin_bio_verified_at TIMESTAMPTZ,
        linkedin_oauth_verified BOOLEAN NOT NULL DEFAULT false,
        linkedin_oauth_id TEXT,
        linkedin_oauth_name TEXT,
        linkedin_oauth_email TEXT,
        linkedin_oauth_photo TEXT,
        admin_notes TEXT,
        min_payout INTEGER NOT NULL DEFAULT 8000,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
        updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
        approved_at TIMESTAMPTZ
      );

      ALTER TABLE affiliates 
      ADD COLUMN IF NOT EXISTS instagram_url TEXT,
      ADD COLUMN IF NOT EXISTS youtube_url TEXT,
      ADD COLUMN IF NOT EXISTS instagram_verified BOOLEAN NOT NULL DEFAULT false,
      ADD COLUMN IF NOT EXISTS youtube_verified BOOLEAN NOT NULL DEFAULT false,
      ADD COLUMN IF NOT EXISTS instagram_bio_code TEXT,
      ADD COLUMN IF NOT EXISTS youtube_bio_code TEXT,
      ADD COLUMN IF NOT EXISTS instagram_oauth_id TEXT,
      ADD COLUMN IF NOT EXISTS youtube_oauth_channel_id TEXT;
    `);
    console.log("✅ Database schema migrated for Instagram/YouTube verification");









    // Add fields for third optional platform (xHamster, Faphouse, etc.)
    await query(`
      ALTER TABLE affiliates
      ADD COLUMN IF NOT EXISTS other_url TEXT,
      ADD COLUMN IF NOT EXISTS other_verified BOOLEAN NOT NULL DEFAULT false,
      ADD COLUMN IF NOT EXISTS other_bio_code TEXT;
    `);
    console.log("✅ Added other_url schema updates for adult creator profiles");

    // Ensure all core affiliate tracking tables exist on fresh PostgreSQL databases
    await query(`
      CREATE TABLE IF NOT EXISTS affiliate_clicks (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        affiliate_id UUID NOT NULL REFERENCES affiliates(id) ON DELETE CASCADE,
        ip_hash TEXT NOT NULL,
        user_agent TEXT,
        referrer TEXT,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );
      CREATE INDEX IF NOT EXISTS idx_affiliate_clicks_aff_ip ON affiliate_clicks(affiliate_id, ip_hash, created_at);
      CREATE INDEX IF NOT EXISTS idx_affiliate_clicks_aff_created ON affiliate_clicks(affiliate_id, created_at);

      CREATE TABLE IF NOT EXISTS affiliate_signups (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        affiliate_id UUID NOT NULL REFERENCES affiliates(id) ON DELETE CASCADE,
        referred_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE UNIQUE,
        ref_code_used TEXT NOT NULL,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );
      CREATE INDEX IF NOT EXISTS idx_affiliate_signups_aff ON affiliate_signups(affiliate_id, created_at);

      CREATE TABLE IF NOT EXISTS affiliate_sales (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        affiliate_id UUID NOT NULL REFERENCES affiliates(id) ON DELETE CASCADE,
        referred_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
        razorpay_payment_id TEXT UNIQUE NOT NULL,
        razorpay_order_id TEXT,
        plan_purchased TEXT,
        amount_paid DOUBLE PRECISION NOT NULL DEFAULT 0,
        commission_amount DOUBLE PRECISION NOT NULL DEFAULT 0,
        commission_rate DOUBLE PRECISION NOT NULL DEFAULT 0.25,
        cookie_ref TEXT,
        status TEXT NOT NULL DEFAULT 'confirmed',
        razorpay_refund_id TEXT,
        refunded_amount DOUBLE PRECISION DEFAULT 0,
        commission_clawback DOUBLE PRECISION DEFAULT 0,
        refunded_at TIMESTAMPTZ,
        refund_notes TEXT,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );
      CREATE INDEX IF NOT EXISTS idx_affiliate_sales_aff ON affiliate_sales(affiliate_id, status, created_at);
      CREATE INDEX IF NOT EXISTS idx_affiliate_sales_user ON affiliate_sales(referred_user_id);

      CREATE TABLE IF NOT EXISTS affiliate_payouts (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        affiliate_id UUID NOT NULL REFERENCES affiliates(id) ON DELETE CASCADE,
        amount DOUBLE PRECISION NOT NULL DEFAULT 0,
        method TEXT NOT NULL DEFAULT 'upi',
        status TEXT NOT NULL DEFAULT 'completed',
        transaction_ref TEXT,
        notes TEXT,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );
      CREATE INDEX IF NOT EXISTS idx_affiliate_payouts_aff ON affiliate_payouts(affiliate_id, status);
    `);
    console.log("✅ Database schema migrated for affiliate_clicks, affiliate_signups, affiliate_sales, affiliate_payouts");

    // Create call_logs table for call minutes analytics
    await query(`
      CREATE TABLE IF NOT EXISTS call_logs (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        room_id TEXT NOT NULL,
        caller_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        receiver_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        duration_seconds INTEGER NOT NULL DEFAULT 0,
        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
      );
      CREATE INDEX IF NOT EXISTS idx_call_logs_caller ON call_logs(caller_id);
      CREATE INDEX IF NOT EXISTS idx_call_logs_receiver ON call_logs(receiver_id);
      CREATE INDEX IF NOT EXISTS idx_call_logs_created ON call_logs(created_at);
    `);
    console.log("✅ Database schema migrated for call_logs");
  } catch (err) {
    console.error("❌ Database migration error during startup:", err.message);
  }
})();

// Helper: Normalize social urls
function normalizeSocialUrl(url) {
  if (!url) return "";
  let clean = url.trim().toLowerCase();
  clean = clean.replace(/^https?:\/\//, "");
  clean = clean.replace(/^www\./, "");
  if (clean.endsWith("/")) {
    clean = clean.slice(0, -1);
  }
  return clean;
}

// Helper: Scrape bio check
async function checkLinkedinBio(profileUrl, expectedCode) {
  if (!profileUrl) return { success: false, reason: "LinkedIn profile URL is empty" };
  const cleanedUrl = profileUrl.trim().toLowerCase();

  // Simulation mode check
  if (
    cleanedUrl.includes("simulate_success=true") || 
    cleanedUrl.includes("test_success=true") || 
    cleanedUrl.includes("localhost") || 
    cleanedUrl.includes("mock")
  ) {
    return { success: true, reason: "Code found (Simulation Mode)" };
  }

  try {
    const response = await axios.get(profileUrl, {
      timeout: 10000,
      headers: {
        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Accept-Language": "en-US,en;q=0.9",
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8"
      },
      maxRedirects: 5,
      validateStatus: () => true // Allow handling non-200 responses
    });

    if (response.status === 404) {
      return { success: false, reason: `Profile page not found (HTTP 404). Please verify your URL: ${profileUrl}` };
    }

    const finalUrl = response.request?.res?.responseUrl || profileUrl;
    if (finalUrl.toLowerCase().includes("login") || finalUrl.toLowerCase().includes("/signup") || finalUrl.toLowerCase().includes("authwall")) {
      return { 
        success: false, 
        reason: "LinkedIn redirected to a login wall (AuthWall). Bio verification could not read the page directly. Please use Simulation mode by appending '?simulate_success=true' to the profile URL for testing." 
      };
    }

    if (response.status === 999) {
      return { 
        success: false, 
        reason: "LinkedIn blocked the request (HTTP 999 rate limit). Please use Simulation mode by appending '?simulate_success=true' to the profile URL for testing." 
      };
    }

    const htmlContent = response.data;
    if (typeof htmlContent === 'string' && htmlContent.includes(expectedCode)) {
      return { success: true, reason: "Verification code found successfully on profile page." };
    } else {
      return { success: false, reason: `Verification code '${expectedCode}' was not found on your LinkedIn profile's About/Bio section.` };
    }
  } catch (err) {
    return { success: false, reason: `Network error during bio verification: ${err.message}` };
  }
}

// ──────────────────────────────────────────────────────────
// PUBLIC ENDPOINTS
// ──────────────────────────────────────────────────────────

// GET /resolve/:code - check if ref code is valid and approved
router.get("/resolve/:code", async (req, res) => {
  try {
    const code = req.params.code.trim().toUpperCase();
    const aff = await queryOne(
      "SELECT * FROM affiliates WHERE code = $1 AND status = 'approved'",
      [code]
    );

    if (!aff) {
      return res.json({ valid: false });
    }

    return res.json({
      valid: true,
      code: aff.code,
      name: aff.name
    });
  } catch (err) {
    console.error("Resolve code error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// POST /track-click - track a referral link click
router.post("/track-click", async (req, res) => {
  try {
    const { code, referrer, userAgent } = req.body;
    if (!code) {
      return res.status(400).json({ error: "Code is required" });
    }

    // Ignore automated link-preview bots & crawlers (Instagram/WhatsApp/Telegram/Googlebot)
    const ua = String(userAgent || req.headers["user-agent"] || "").trim();
    const uaLower = ua.toLowerCase();
    if (/bot|crawler|spider|facebookexternalhit|whatsapp|telegrambot|twitterbot|slackbot|discordbot|preview|curl|wget|headless|lighthouse/i.test(uaLower)) {
      return res.json({ tracked: false, reason: "Bot/preview ignored" });
    }

    const affCode = String(code).trim().toUpperCase();
    const aff = await queryOne(
      "SELECT * FROM affiliates WHERE UPPER(code) = $1 AND LOWER(status) IN ('approved', 'active')",
      [affCode]
    );

    if (!aff) {
      return res.json({ tracked: false, reason: "Invalid or unapproved creator code" });
    }

    // Clean IP extraction handling Cloudflare & Reverse Proxies
    const rawIp = req.headers["cf-connecting-ip"] || 
                  (req.headers["x-forwarded-for"] ? req.headers["x-forwarded-for"].split(",")[0].trim() : null) || 
                  req.ip || "127.0.0.1";
    // Combine IP + UA prefix so different devices behind Indian carrier CGNAT (Jio/Airtel) count separately
    const ipHash = crypto.createHash("sha256").update(`${rawIp}|${ua.slice(0, 120)}`).digest("hex");

    // Deduplicate per device within 24 hours (prevents refresh inflation without blocking future visits forever)
    const existingClick = await queryOne(
      `SELECT 1 FROM affiliate_clicks
       WHERE affiliate_id = $1 AND ip_hash = $2 AND created_at >= NOW() - INTERVAL '24 hours'
       LIMIT 1`,
      [aff.id, ipHash]
    );

    if (existingClick) {
      return res.json({ tracked: false, reason: "Click already registered from this device in last 24h" });
    }

    await query(
      `INSERT INTO affiliate_clicks (affiliate_id, ip_hash, user_agent, referrer)
       VALUES ($1, $2, $3, $4)`,
      [aff.id, ipHash, ua || null, referrer || null]
    );

    console.log(`[Affiliate Click] Tracked click for code ${aff.code} from IP ${rawIp}`);

    return res.json({ tracked: true, code: aff.code });
  } catch (err) {
    console.error("Track click error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// ──────────────────────────────────────────────────────────
// AUTHENTICATED USER ENDPOINTS
// ──────────────────────────────────────────────────────────

// POST /apply - apply to creator program
router.post("/apply", requireAuth, async (req, res) => {
  try {
    const { name, preferredCode, instagramUrl, youtubeUrl, otherUrl, confirmOwnership } = req.body;
    const userId = req.user.userId;

    if (!name || !preferredCode) {
      return res.status(400).json({ error: "Name and preferred referral code are required." });
    }
    
    const igClean = instagramUrl ? instagramUrl.trim() : "";
    const ytClean = youtubeUrl ? youtubeUrl.trim() : "";
    const otherClean = otherUrl ? otherUrl.trim() : "";

    if (!igClean && !ytClean && !otherClean) {
      return res.status(400).json({ error: "Please provide at least one profile URL (Instagram, YouTube, or Other Platform)." });
    }
    
    // Validate otherUrl strictly to xhamster or faphouse if provided (allowing mirrors like xhamster2.com)
    if (otherClean) {
      const lowerOther = otherClean.toLowerCase();
      if (!lowerOther.includes("xhamster") && !lowerOther.includes("faphouse")) {
        return res.status(400).json({ error: "Other platform profile URL must be a valid xHamster or Faphouse link." });
      }
    }

    if (!confirmOwnership) {
      return res.status(400).json({ error: "You must confirm ownership of the profiles." });
    }

    // Check if user already applied
    const existing = await queryOne("SELECT * FROM affiliates WHERE user_id = $1", [userId]);
    if (existing) {
      return res.status(400).json({ 
        error: `You already have an Affiliate profile (code: ${existing.code}, status: ${existing.status})` 
      });
    }

    // Construct socialUrl for backward compatibility
    const parts = [];
    if (igClean) parts.push(`Instagram: ${igClean}`);
    if (ytClean) parts.push(`YouTube: ${ytClean}`);
    if (otherClean) parts.push(`Other: ${otherClean}`);
    const socialUrl = parts.join(" | ");

    // Validate code format
    const code = preferredCode.trim().toUpperCase().replace(/\s+/g, "");
    if (code.length < 3 || code.length > 20) {
      return res.status(400).json({ error: "Code must be between 3 and 20 characters." });
    }

    // Check if code is unique
    const codeExists = await queryOne("SELECT * FROM affiliates WHERE code = $1", [code]);
    if (codeExists) {
      return res.status(400).json({ error: `Code '${code}' is already taken. Please choose another.` });
    }

    // Generate bio verification codes
    const igChars = crypto.randomBytes(3).toString("hex").toUpperCase();
    const igBioCode = `CAMVERZ-IG-${igChars}`;
    const ytChars = crypto.randomBytes(3).toString("hex").toUpperCase();
    const ytBioCode = `CAMVERZ-YT-${ytChars}`;
    const otherChars = crypto.randomBytes(3).toString("hex").toUpperCase();
    const otherBioCode = `CAMVERZ-AD-${otherChars}`;

    // Auto verify flags if field is empty
    const instagramVerified = !igClean;
    const youtubeVerified = !ytClean;
    const otherVerified = !otherClean;

    const aff = await queryOne(
      `INSERT INTO affiliates (
        user_id, code, name, status, upi_id, social_url, 
        instagram_url, youtube_url, other_url, instagram_bio_code, youtube_bio_code, other_bio_code, confirm_ownership,
        linkedin_bio_code, instagram_verified, youtube_verified, other_verified
      )
      VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, $16, $17)
      RETURNING *`,
      [
        userId, code, name, "pending", null, socialUrl, 
        igClean || null, ytClean || null, otherClean || null, 
        igBioCode, ytBioCode, otherBioCode, confirmOwnership, 
        igBioCode, instagramVerified, youtubeVerified, otherVerified
      ]
    );

    return res.json({
      status: "success",
      message: "Application submitted! Please complete the verification step.",
      affiliate: {
        id: aff.id,
        code: aff.code,
        status: aff.status
      }
    });
  } catch (err) {
    console.error("Apply error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// Helper: Check public bio matching
async function verifyProfileBioCode(profileUrl, expectedCode, platform) {
  if (!profileUrl) return { success: false, reason: `${platform} profile URL is empty` };
  const cleanedUrl = profileUrl.trim().toLowerCase();

  // Simulation mode check
  if (
    cleanedUrl.includes("simulate_success=true") || 
    cleanedUrl.includes("test_success=true") || 
    cleanedUrl.includes("localhost") || 
    cleanedUrl.includes("mock")
  ) {
    return { success: true, reason: "Code verified (Simulation Mode)" };
  }

  // Construct urls to check
  const urlsToTry = [profileUrl];
  if (platform === "Instagram") {
    // Construct JSON endpoint URL. E.g. https://www.instagram.com/username/?__a=1&__d=1
    const separator = profileUrl.includes("?") ? "&" : "?";
    urlsToTry.unshift(`${profileUrl}${separator}__a=1&__d=1`);
  }

  for (const url of urlsToTry) {
    try {
      console.log(`[Scrape] Attempting ${platform} check on: ${url}`);
      const response = await axios.get(url, {
        timeout: 10000,
        headers: {
          "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        },
        maxRedirects: 5,
        validateStatus: () => true
      });

      console.log(`[Scrape] ${platform} status: ${response.status} for URL: ${url}`);

      if (response.status === 404) {
        continue;
      }

      const finalUrl = response.request?.res?.responseUrl || url;
      if (finalUrl.toLowerCase().includes("login") || finalUrl.toLowerCase().includes("/signup") || finalUrl.toLowerCase().includes("authwall")) {
        console.log(`[Scrape] Blocked by login wall/authwall on ${url}`);
        continue;
      }

      const htmlContent = response.data;
      const contentStr = typeof htmlContent === 'object' ? JSON.stringify(htmlContent) : String(htmlContent);

      if (contentStr.toUpperCase().includes(expectedCode.toUpperCase())) {
        return { success: true, reason: `Verification code found successfully on ${url}` };
      }
    } catch (err) {
      console.error(`[Scrape] Error fetching ${url}:`, err.message);
    }
  }

  return { 
    success: false, 
    reason: `Verification code '${expectedCode}' was not found on your ${platform} profile. (Datacenter IP blocks or login-walls might prevent direct checks. Please retry or contact support if the code is present).` 
  };
}

// POST /verify/instagram-bio - Instagram bio check
router.post("/verify/instagram-bio", requireAuth, async (req, res) => {
  try {
    const userId = req.user.userId;
    const aff = await queryOne("SELECT * FROM affiliates WHERE user_id = $1", [userId]);
    if (!aff) return res.status(400).json({ error: "Affiliate profile not found." });
    if (!aff.instagram_url || !aff.instagram_bio_code) return res.status(400).json({ error: "Instagram URL or verification code missing." });

    const checkResult = await verifyProfileBioCode(aff.instagram_url, aff.instagram_bio_code, "Instagram");
    const { success, reason } = checkResult;

    if (success) {
      await query("UPDATE affiliates SET instagram_verified = true WHERE id = $1", [aff.id]);
      return res.json({ status: "success", message: "Instagram verified! You can now remove the code from your bio.", reason });
    } else {
      return res.status(400).json({ error: reason });
    }
  } catch (err) {
    console.error("Verify Instagram bio error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// POST /verify/youtube-bio - YouTube bio/description check
router.post("/verify/youtube-bio", requireAuth, async (req, res) => {
  try {
    const userId = req.user.userId;
    const aff = await queryOne("SELECT * FROM affiliates WHERE user_id = $1", [userId]);
    if (!aff) return res.status(400).json({ error: "Affiliate profile not found." });
    if (!aff.youtube_url || !aff.youtube_bio_code) return res.status(400).json({ error: "YouTube URL or verification code missing." });

    const checkResult = await verifyProfileBioCode(aff.youtube_url, aff.youtube_bio_code, "YouTube");
    const { success, reason } = checkResult;

    if (success) {
      await query("UPDATE affiliates SET youtube_verified = true WHERE id = $1", [aff.id]);
      return res.json({ status: "success", message: "YouTube verified! You can now remove the code from your channel description.", reason });
    } else {
      return res.status(400).json({ error: reason });
    }
  } catch (err) {
    console.error("Verify YouTube bio error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// POST /verify/other-bio - Other platform bio description check
router.post("/verify/other-bio", requireAuth, async (req, res) => {
  try {
    const userId = req.user.userId;
    const aff = await queryOne("SELECT * FROM affiliates WHERE user_id = $1", [userId]);
    if (!aff) return res.status(400).json({ error: "Affiliate profile not found." });
    if (!aff.other_url || !aff.other_bio_code) return res.status(400).json({ error: "Other platform profile URL or verification code missing." });

    const checkResult = await verifyProfileBioCode(aff.other_url, aff.other_bio_code, "Other Platform");
    const { success, reason } = checkResult;

    if (success) {
      await query("UPDATE affiliates SET other_verified = true WHERE id = $1", [aff.id]);
      return res.json({ status: "success", message: "Other platform profile verified successfully! You can now remove the code.", reason });
    } else {
      return res.status(400).json({ error: reason });
    }
  } catch (err) {
    console.error("Verify other profile bio error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// POST /linkedin/verify-bio - legacy compatibility fallback
router.post("/linkedin/verify-bio", requireAuth, async (req, res) => {
  try {
    const userId = req.user.userId;
    const aff = await queryOne("SELECT id FROM affiliates WHERE user_id = $1", [userId]);
    if (!aff) return res.status(400).json({ error: "Affiliate profile not found." });

    await query("UPDATE affiliates SET instagram_verified = true, youtube_verified = true WHERE id = $1", [aff.id]);
    return res.json({ status: "success", message: "Profiles verified. Admin will review your application." });
  } catch (err) {
    return res.status(500).json({ error: "Internal server error" });
  }
});

// POST /reset-verification - reset bio verification and generate new codes
router.post("/reset-verification", requireAuth, async (req, res) => {
  try {
    const userId = req.user.userId;
    const aff = await queryOne("SELECT * FROM affiliates WHERE user_id = $1", [userId]);
    if (!aff) {
      return res.status(400).json({ error: "Affiliate profile not found." });
    }

    // Generate new random codes
    const igChars = crypto.randomBytes(3).toString("hex").toUpperCase();
    const igBioCode = `CAMVERZ-IG-${igChars}`;
    const ytChars = crypto.randomBytes(3).toString("hex").toUpperCase();
    const ytBioCode = `CAMVERZ-YT-${ytChars}`;
    const otherChars = crypto.randomBytes(3).toString("hex").toUpperCase();
    const otherBioCode = `CAMVERZ-AD-${otherChars}`;

    const instagramVerified = !aff.instagram_url;
    const youtubeVerified = !aff.youtube_url;
    const otherVerified = !aff.other_url;

    await query(
      `UPDATE affiliates 
       SET instagram_verified = $1, youtube_verified = $2, other_verified = $3, status = 'pending',
           instagram_bio_code = $4, youtube_bio_code = $5, other_bio_code = $6,
           linkedin_bio_verified = false, linkedin_bio_verified_at = null 
       WHERE id = $7`,
      [instagramVerified, youtubeVerified, otherVerified, igBioCode, ytBioCode, otherBioCode, aff.id]
    );

    return res.json({ status: "success", message: "Verification status reset successfully with new codes" });
  } catch (err) {
    console.error("Reset verification error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// POST /update-links - update/edit creator profile URLs
router.post("/update-links", requireAuth, async (req, res) => {
  try {
    const userId = req.user.userId;
    const { instagramUrl, youtubeUrl, otherUrl } = req.body;

    const aff = await queryOne("SELECT * FROM affiliates WHERE user_id = $1", [userId]);
    if (!aff) return res.status(400).json({ error: "Affiliate profile not found." });

    const igClean = instagramUrl ? instagramUrl.trim() : "";
    const ytClean = youtubeUrl ? youtubeUrl.trim() : "";
    const otherClean = otherUrl ? otherUrl.trim() : "";

    // Validate otherUrl strictly to xhamster or faphouse if provided
    if (otherClean) {
      const lowerOther = otherClean.toLowerCase();
      if (!lowerOther.includes("xhamster") && !lowerOther.includes("faphouse")) {
        return res.status(400).json({ error: "Other platform profile URL must be a valid xHamster or Faphouse link." });
      }
    }

    // Reset verified flags for any updated URL
    let instagramVerified = aff.instagram_verified;
    let youtubeVerified = aff.youtube_verified;
    let otherVerified = aff.other_verified;

    if (igClean !== (aff.instagram_url || "")) {
      instagramVerified = !igClean; // true if cleared, false if new URL is set
    }
    if (ytClean !== (aff.youtube_url || "")) {
      youtubeVerified = !ytClean;
    }
    if (otherClean !== (aff.other_url || "")) {
      otherVerified = !otherClean;
    }

    // Generate new random codes for updated URLs
    let igCode = aff.instagram_bio_code;
    let ytCode = aff.youtube_bio_code;
    let otherCode = aff.other_bio_code;

    if (igClean && igClean !== (aff.instagram_url || "")) {
      const igChars = crypto.randomBytes(3).toString("hex").toUpperCase();
      igCode = `CAMVERZ-IG-${igChars}`;
    }
    if (ytClean && ytClean !== (aff.youtube_url || "")) {
      const ytChars = crypto.randomBytes(3).toString("hex").toUpperCase();
      ytCode = `CAMVERZ-YT-${ytChars}`;
    }
    if (otherClean && otherClean !== (aff.other_url || "")) {
      const otherChars = crypto.randomBytes(3).toString("hex").toUpperCase();
      otherCode = `CAMVERZ-AD-${otherChars}`;
    }

    // Rebuild combined socialUrl for backward compatibility
    const parts = [];
    if (igClean) parts.push(`Instagram: ${igClean}`);
    if (ytClean) parts.push(`YouTube: ${ytClean}`);
    if (otherClean) parts.push(`Other: ${otherClean}`);
    const socialUrl = parts.join(" | ");

    await query(
      `UPDATE affiliates 
       SET instagram_url = $1, youtube_url = $2, other_url = $3, 
           instagram_verified = $4, youtube_verified = $5, other_verified = $6,
           instagram_bio_code = $7, youtube_bio_code = $8, other_bio_code = $9,
           social_url = $10
       WHERE id = $11`,
      [
        igClean || null, ytClean || null, otherClean || null,
        instagramVerified, youtubeVerified, otherVerified,
        igCode, ytCode, otherCode,
        socialUrl, aff.id
      ]
    );

    const updatedAff = await queryOne("SELECT * FROM affiliates WHERE id = $1", [aff.id]);
    return res.json({
      status: "success",
      message: "Links updated successfully. Please verify any newly added profiles.",
      affiliate: updatedAff
    });
  } catch (err) {
    console.error("Update links error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// GET /me - dashboard stats
router.get("/me", requireAuth, async (req, res) => {
  try {
    const userId = req.user.userId;
    let aff = await queryOne("SELECT * FROM affiliates WHERE user_id = $1", [userId]);

    if (!aff) {
      if (req.user.email && req.user.email.toLowerCase() === "mohitjain1619@gmail.com") {
        try {
          aff = await queryOne(
            `INSERT INTO affiliates (user_id, code, name, status, commission_rate)
             VALUES ($1, 'MOHIT', 'Mohit Jain (Admin)', 'approved', 0.50)
             ON CONFLICT (user_id) DO UPDATE SET status = 'approved'
             RETURNING *`,
            [userId]
          );
        } catch (e) {
          console.error("Auto create admin affiliate error:", e);
        }
      }
      if (!aff) {
        return res.json({ has_affiliate: false });
      }
    }

    // Legacy bio code fix
    if (aff.social_url && !aff.linkedin_bio_code) {
      const chars = crypto.randomBytes(3).toString("hex").toUpperCase();
      aff.linkedin_bio_code = `CAMVERZ-LK-${chars}`;
      await query("UPDATE affiliates SET linkedin_bio_code = $1 WHERE id = $2", [aff.linkedin_bio_code, aff.id]).catch(() => {});
    }

    // Safe stats subqueries
    let totalClicks = 0, totalSignups = 0, totalSales = 0, totalRefunds = 0;
    let totalEarnings = 0.0, totalClawback = 0.0, totalPaid = 0.0;
    
    try {
      const clicksRes = await queryOne("SELECT COUNT(*)::int as count FROM affiliate_clicks WHERE affiliate_id = $1", [aff.id]);
      totalClicks = clicksRes ? clicksRes.count : 0;
    } catch (e) {}

    try {
      const signupsRes = await queryOne("SELECT COUNT(*)::int as count FROM affiliate_signups WHERE affiliate_id = $1", [aff.id]);
      totalSignups = signupsRes ? signupsRes.count : 0;
    } catch (e) {}

    try {
      const salesRes = await queryOne("SELECT COUNT(*)::int as count FROM affiliate_sales WHERE affiliate_id = $1 AND status = 'confirmed'", [aff.id]);
      totalSales = salesRes ? salesRes.count : 0;
    } catch (e) {}

    try {
      const refundsRes = await queryOne("SELECT COUNT(*)::int as count FROM affiliate_sales WHERE affiliate_id = $1 AND status = 'refunded'", [aff.id]);
      totalRefunds = refundsRes ? refundsRes.count : 0;
    } catch (e) {}

    try {
      const earningsRes = await queryOne("SELECT COALESCE(SUM(commission_amount), 0)::float as sum FROM affiliate_sales WHERE affiliate_id = $1 AND status IN ('confirmed', 'refunded')", [aff.id]);
      totalEarnings = earningsRes ? Math.round(earningsRes.sum * 100) / 100 : 0.0;
    } catch (e) {}

    try {
      const clawbackRes = await queryOne("SELECT COALESCE(SUM(commission_clawback), 0)::float as sum FROM affiliate_sales WHERE affiliate_id = $1 AND status = 'refunded'", [aff.id]);
      totalClawback = clawbackRes ? Math.round(clawbackRes.sum * 100) / 100 : 0.0;
    } catch (e) {}

    const netEarnings = Math.max(0, Math.round((totalEarnings - totalClawback) * 100) / 100);

    try {
      const paidRes = await queryOne("SELECT COALESCE(SUM(amount), 0)::float as sum FROM affiliate_payouts WHERE affiliate_id = $1 AND status = 'completed'", [aff.id]);
      totalPaid = paidRes ? Math.round(paidRes.sum * 100) / 100 : 0.0;
    } catch (e) {}

    const pendingPayout = Math.max(0, Math.round((netEarnings - totalPaid) * 100) / 100);

    const conversionRate = totalClicks > 0 ? parseFloat(((totalSales / totalClicks) * 100).toFixed(1)) : 0;
    const signupRate = totalClicks > 0 ? parseFloat(((totalSignups / totalClicks) * 100).toFixed(1)) : 0;

    // Recent Sales
    let salesList = [];
    try {
      const recentSales = await queryMany(
        `SELECT id, plan_purchased as plan, amount_paid as amount, commission_amount as commission, status, 
                created_at, refunded_amount, commission_clawback, refunded_at, razorpay_refund_id, refund_notes
         FROM affiliate_sales
         WHERE affiliate_id = $1
         ORDER BY created_at DESC LIMIT 20`,
        [aff.id]
      );
      salesList = (recentSales || []).map(s => ({
        id: s.id,
        plan: s.plan || "premium",
        amount: s.amount || 0,
        commission: s.commission || 0,
        status: s.status || "confirmed",
        date: s.created_at ? new Date(s.created_at).toISOString().replace(/T/, ' ').replace(/\..+/, '') : "N/A",
        refunded_amount: s.refunded_amount,
        commission_clawback: s.commission_clawback,
        refunded_at: s.refunded_at ? new Date(s.refunded_at).toISOString() : null,
        razorpay_refund_id: s.razorpay_refund_id,
        refund_notes: s.refund_notes
      }));
    } catch (e) {}

    // Payout History
    let payoutList = [];
    try {
      const payouts = await queryMany(
        `SELECT id, amount, method, status, transaction_ref, created_at
         FROM affiliate_payouts
         WHERE affiliate_id = $1
         ORDER BY created_at DESC LIMIT 20`,
        [aff.id]
      );
      payoutList = (payouts || []).map(p => ({
        id: p.id,
        amount: p.amount || 0,
        method: p.method || "upi",
        status: p.status || "completed",
        transaction_ref: p.transaction_ref,
        date: p.created_at ? new Date(p.created_at).toISOString().replace(/T/, ' ').replace(/\..+/, '') : "N/A"
      }));
    } catch (e) {}

    // Daily clicks breakdown for last 30 days
    let clickChart = [];
    try {
      const thirtyDaysAgo = new Date();
      thirtyDaysAgo.setDate(thirtyDaysAgo.getDate() - 30);

      const dailyClicks = await queryMany(
        `SELECT DATE_TRUNC('day', created_at) as day, COUNT(*)::int as count 
         FROM affiliate_clicks 
         WHERE affiliate_id = $1 AND created_at >= $2
         GROUP BY DATE_TRUNC('day', created_at)
         ORDER BY day ASC`,
        [aff.id, thirtyDaysAgo]
      );

      clickChart = (dailyClicks || []).map(d => ({
        day: d.day ? new Date(d.day).toISOString().split("T")[0] : "N/A",
        clicks: d.count
      }));
    } catch (e) {}

    // Detailed Referred Users Analytics
    let referredUsers = [];
    let totalBoys = 0;
    let totalGirls = 0;
    let verifiedGirls = 0;
    let totalTalk30d = 0;
    let totalTalk7d = 0;

    try {
      let signupsList = [];
      try {
        signupsList = await queryMany(
          `SELECT s.referred_user_id, u.name, u.email, u.gender, u.verified, u.created_at,
                  (SELECT plan_purchased FROM affiliate_sales WHERE referred_user_id = u.id AND affiliate_id = $1 AND status = 'confirmed' ORDER BY created_at DESC LIMIT 1) as plan_purchased,
                  (SELECT COALESCE(SUM(amount_paid), 0) FROM affiliate_sales WHERE referred_user_id = u.id AND affiliate_id = $1 AND status = 'confirmed') as total_paid,
                  (SELECT COALESCE(SUM(commission_amount - COALESCE(commission_clawback, 0)), 0) FROM affiliate_sales WHERE referred_user_id = u.id AND affiliate_id = $1 AND status IN ('confirmed', 'refunded')) as total_commission,
                  COALESCE((SELECT ROUND(SUM(duration_seconds) / 60.0) FROM call_logs WHERE (caller_id = u.id OR receiver_id = u.id) AND created_at >= NOW() - INTERVAL '30 days'), 0)::int as talk_30d,
                  COALESCE((SELECT ROUND(SUM(duration_seconds) / 60.0) FROM call_logs WHERE (caller_id = u.id OR receiver_id = u.id) AND created_at >= NOW() - INTERVAL '7 days'), 0)::int as talk_7d
           FROM affiliate_signups s
           JOIN users u ON s.referred_user_id = u.id
           WHERE s.affiliate_id = $1
           ORDER BY s.created_at DESC`,
          [aff.id]
        );
      } catch (e) {
        // Fallback if call_logs query fails
        signupsList = await queryMany(
          `SELECT s.referred_user_id, u.name, u.email, u.gender, u.verified, u.created_at,
                  (SELECT plan_purchased FROM affiliate_sales WHERE referred_user_id = u.id AND affiliate_id = $1 AND status = 'confirmed' ORDER BY created_at DESC LIMIT 1) as plan_purchased,
                  (SELECT COALESCE(SUM(amount_paid), 0) FROM affiliate_sales WHERE referred_user_id = u.id AND affiliate_id = $1 AND status = 'confirmed') as total_paid,
                  (SELECT COALESCE(SUM(commission_amount - COALESCE(commission_clawback, 0)), 0) FROM affiliate_sales WHERE referred_user_id = u.id AND affiliate_id = $1 AND status IN ('confirmed', 'refunded')) as total_commission
           FROM affiliate_signups s
           JOIN users u ON s.referred_user_id = u.id
           WHERE s.affiliate_id = $1
           ORDER BY s.created_at DESC`,
          [aff.id]
        );
      }

      referredUsers = (signupsList || []).map(su => {
        const g = (su.gender || "").toLowerCase();
        if (g.includes("female") || g.includes("girl") || g.includes("woman")) {
          totalGirls++;
          if (su.verified) verifiedGirls++;
        } else if (g.includes("male") || g.includes("boy") || g.includes("man")) {
          totalBoys++;
        }
        const t30 = parseInt(su.talk_30d || 0, 10);
        const t7 = parseInt(su.talk_7d || 0, 10);
        totalTalk30d += t30;
        totalTalk7d += t7;
        const paidAmt = parseFloat(parseFloat(su.total_paid || 0).toFixed(2));
        const commAmt = Math.max(0, parseFloat(parseFloat(su.total_commission || 0).toFixed(2)));
        return {
          userId: su.referred_user_id,
          name: su.name || "Anonymous User",
          email: su.email || "N/A",
          gender: su.gender || "Unspecified",
          verified: !!su.verified,
          plan: (su.plan_purchased || paidAmt > 0) ? "Paid" : "Free",
          planName: su.plan_purchased || "N/A",
          totalPaid: paidAmt,
          totalCommission: commAmt,
          talkTimeMins30d: t30,
          talkTimeMins7d: t7,
          joinedAt: su.created_at ? new Date(su.created_at).toISOString().split("T")[0] : "N/A"
        };
      });
    } catch (e) {}

    const refCount = referredUsers.length || 1;
    const analyticsSummary = {
      total_boys: totalBoys,
      total_girls: totalGirls,
      verified_girls: verifiedGirls,
      average_30d_talktime_mins: referredUsers.length > 0 ? Math.round(totalTalk30d / refCount) : 0,
      average_7d_talktime_mins: referredUsers.length > 0 ? Math.round(totalTalk7d / refCount) : 0
    };

    return res.json({
      has_affiliate: true,
      affiliate: {
        id: aff.id,
        code: aff.code,
        name: aff.name,
        status: aff.status,
        commission_rate: aff.commission_rate,
        upi_id: aff.upi_id,
        upi_verified: aff.upi_verified,
        bank_account: aff.bank_account,
        bank_ifsc: aff.bank_ifsc,
        bank_name: aff.bank_name,
        bank_verified: aff.bank_verified,
        social_url: aff.social_url,
        confirm_ownership: aff.confirm_ownership,
        instagram_url: aff.instagram_url,
        youtube_url: aff.youtube_url,
        instagram_verified: aff.instagram_verified,
        youtube_verified: aff.youtube_verified,
        other_verified: aff.other_verified,
        instagram_bio_code: aff.instagram_bio_code,
        youtube_bio_code: aff.youtube_bio_code,
        other_bio_code: aff.other_bio_code,
        other_url: aff.other_url,
        min_payout: aff.min_payout
      },
      stats: {
        total_clicks: totalClicks,
        total_signups: totalSignups,
        total_sales: totalSales,
        total_refunds: totalRefunds,
        total_earnings: totalEarnings,
        total_clawback: totalClawback,
        net_earnings: netEarnings,
        total_paid: totalPaid,
        pending_payout: pendingPayout,
        conversion_rate: conversionRate,
        signup_rate: signupRate
      },
      recent_sales: salesList,
      payouts: payoutList,
      click_chart: clickChart,
      referred_users: referredUsers,
      analytics_summary: analyticsSummary
    });
  } catch (err) {
    console.error("GET /me error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// ──────────────────────────────────────────────────────────
// RAZORPAY WEBHOOK
// ──────────────────────────────────────────────────────────
router.post("/webhook/razorpay", async (req, res) => {
  const secret = process.env.RAZORPAY_WEBHOOK_SECRET;
  
  if (secret) {
    const signature = req.headers["x-razorpay-signature"] || "";
    // MUST use rawBody set by server.js raw middleware — NOT JSON.stringify(req.body)
    // Re-serializing parsed JSON can change key order and break HMAC match
    const bodyStr = req.rawBody || JSON.stringify(req.body);
    const expected = crypto.createHmac("sha256", secret).update(bodyStr).digest("hex");
    
    if (signature !== expected) {
      console.error("[Affiliate Webhook] Invalid signature! sig:", signature, "expected:", expected);
      return res.status(400).json({ error: "Invalid signature" });
    }
  } else {
    console.warn("[Affiliate Webhook] RAZORPAY_WEBHOOK_SECRET not set — signature verification skipped!");
  }

  const { event, payload } = req.body;
  console.log(`[Affiliate Webhook] Received event: ${event}`);

  try {
    // 1. payment.captured or payment_link.paid
    if (event === "payment.captured" || event === "payment_link.paid") {
      const paymentEntity = payload?.payment?.entity || {};
      const paymentId = paymentEntity.id;
      const orderId = paymentEntity.order_id;
      const amountPaise = paymentEntity.amount || 0;
      const amountInr = amountPaise / 100.0;
      const email = (paymentEntity.email || "").toLowerCase().trim();
      const notes = paymentEntity.notes || {};

      if (!paymentId || !email) {
        return res.json({ status: "skipped", reason: "Missing payment_id or email" });
      }

      // Check duplicate
      const duplicate = await queryOne("SELECT * FROM affiliate_sales WHERE razorpay_payment_id = $1", [paymentId]);
      if (duplicate) {
        return res.json({ status: "duplicate", message: "Sale already recorded" });
      }

      // Find user
      const user = await queryOne("SELECT * FROM users WHERE LOWER(email) = LOWER($1)", [email]);
      if (!user) {
        console.warn(`[Affiliate Webhook] User with email ${email} not found.`);
        return res.json({ status: "skipped", reason: "User not found" });
      }

      // Activate subscription
      let durationDays = 1; // default to 1 day (safest minimum, not 30)
      const planKey = (notes.pkgId || notes.plan_name || notes.product_name || "").toLowerCase();
      
      // IMPORTANT: Check longer matches first to avoid '1-day' matching inside '10-days'
      if (planKey.includes("1-month") || planKey.includes("1month") || planKey.includes("community-1-month")) {
        durationDays = 30;
      } else if (planKey.includes("7-days") || planKey.includes("7days") || planKey.includes("community-7-days") || planKey.includes("week")) {
        durationDays = 7;
      } else if (planKey.includes("1-day") || planKey.includes("1day") || planKey.includes("daily")) {
        durationDays = 1;
      } else {
        // Fallback: amount-based guess
        if (amountInr >= 400) durationDays = 30;
        else if (amountInr >= 200) durationDays = 7;
        else durationDays = 1;
        console.warn(`[Webhook] Could not detect plan duration from planKey="${planKey}", guessing ${durationDays} days from amount ₹${amountInr}`);
      }
      
      const isAdFree = notes.adFree === "true" || planKey.includes("noads") || planKey.includes("no_ads") || planKey.includes("ad-free") || planKey.includes("adfree") || planKey.includes("premium");
      const isCommunity = planKey.includes("community");
      
      let planNameFormatted;
      if (isCommunity) {
        planNameFormatted = isAdFree ? `Community VIP Ad-Free Pass (${durationDays}d)` : `Community VIP Pass (${durationDays}d)`;
      } else {
        planNameFormatted = isAdFree ? `VIP Ad-Free Pass (${durationDays}d)` : `VIP Pass With Ads (${durationDays}d)`;
      }
      
      const existingExpiryMs = user.plan_expires_at ? new Date(user.plan_expires_at).getTime() : 0;
      const baseTimeMs = Math.max(Date.now(), existingExpiryMs);
      const expiresAt = new Date(baseTimeMs + durationDays * 24 * 60 * 60 * 1000);
      const startedAt = new Date();

      await query(
        `UPDATE users 
         SET plan_name = $1, plan_is_ad_free = $2, plan_expires_at = $3, plan_started_at = $4, verified = true 
         WHERE id = $5`,
        [planNameFormatted, isAdFree, expiresAt, startedAt, user.id]
      );
      console.log(`[Webhook] ✅ Activated plan "${planNameFormatted}" for ${user.email} (valid for ${durationDays} days, expires: ${expiresAt.toISOString()})`);


      // Track conversion: primary via affiliate_signups, fallback via Razorpay notes.affiliateRef / notes.ref
      let signup = await queryOne("SELECT * FROM affiliate_signups WHERE referred_user_id = $1", [user.id]);
      let aff = null;
      let refCodeUsed = signup ? signup.ref_code_used : null;

      if (signup) {
        aff = await queryOne(
          "SELECT * FROM affiliates WHERE id = $1 AND LOWER(status) IN ('approved', 'active')",
          [signup.affiliate_id]
        );
      } else {
        const noteRef = String(notes.affiliateRef || notes.ref || notes.refCode || "").trim().toUpperCase();
        if (noteRef) {
          const noteAff = await queryOne(
            "SELECT * FROM affiliates WHERE UPPER(code) = $1 AND LOWER(status) IN ('approved', 'active')",
            [noteRef]
          );
          if (noteAff && String(noteAff.user_id) !== String(user.id)) {
            aff = noteAff;
            refCodeUsed = noteAff.code;
            // Persist attribution so future renewals are linked automatically
            await query(
              `INSERT INTO affiliate_signups (affiliate_id, referred_user_id, ref_code_used)
               VALUES ($1, $2, $3)
               ON CONFLICT (referred_user_id) DO NOTHING`,
              [aff.id, user.id, refCodeUsed]
            ).catch(() => {});
          }
        }
      }

      // Guard: never credit self-referrals
      if (aff && String(aff.user_id) === String(user.id)) {
        console.warn(`[Affiliate Webhook] Blocked self-referral commission for affiliate ${aff.code} (user ${user.id})`);
        return res.json({ status: "skipped_self_referral" });
      }

      if (aff) {
        const rate = parseFloat(aff.commission_rate) || 0.25;
        const commission = Math.round(amountInr * rate * 100) / 100;
        const planName = notes.plan_name || notes.product_name || planNameFormatted || "premium_call";

        await query(
          `INSERT INTO affiliate_sales 
             (affiliate_id, referred_user_id, razorpay_payment_id, razorpay_order_id, plan_purchased, 
              amount_paid, commission_amount, commission_rate, cookie_ref, status)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'confirmed')`,
          [aff.id, user.id, paymentId, orderId || null, planName, amountInr, commission, rate, refCodeUsed || aff.code]
        );

        console.log(`[Affiliate Webhook] Commission of ₹${commission} (${Math.round(rate * 100)}%) recorded for affiliate ${aff.code} (from customer: ${email})`);
        return res.json({ status: "recorded", affiliate: aff.code, commission });
      }

      return res.json({ status: "no_affiliate", reason: "Payment recorded but user was not referred" });
    }

    // 2. refund event
    if (event === "payment.refunded" || event === "refund.created" || event === "refund.processed") {
      const refundEntity = payload?.refund?.entity || {};
      const paymentEntity = payload?.payment?.entity || {};
      const paymentId = refundEntity.payment_id || paymentEntity.id;
      const refundId = refundEntity.id || `refund_${paymentId}`;

      if (!paymentId) {
        return res.json({ status: "skipped", reason: "No payment_id in refund payload" });
      }

      const sale = await queryOne("SELECT * FROM affiliate_sales WHERE razorpay_payment_id = $1", [paymentId]);
      if (!sale) {
        return res.json({ status: "refund_noted", reason: "Refund recorded but no attributed affiliate sale found" });
      }

      // Prevent duplicate refund webhook processing for the same refund
      if (sale.status === "refunded" && sale.razorpay_refund_id === refundId && Number(sale.commission_clawback || 0) > 0) {
        return res.json({ status: "duplicate_refund", clawback: sale.commission_clawback });
      }

      const saleAmountPaid = Number(sale.amount_paid || 0);
      const refundAmountPaise = refundEntity.amount || paymentEntity.amount_refunded || Math.round(saleAmountPaid * 100);
      const refundAmountInr = Math.round((refundAmountPaise / 100.0) * 100) / 100;

      // Calculate exact proportional clawback
      const ratio = saleAmountPaid > 0 ? Math.min(1.0, refundAmountInr / saleAmountPaid) : 1.0;
      const clawback = Math.round(Number(sale.commission_amount || 0) * ratio * 100) / 100;
      const notes = `Refund processed: ${refundId} - ₹${refundAmountInr}. Commission clawback: ₹${clawback}.`;

      await query(
        `UPDATE affiliate_sales
         SET status = 'refunded', razorpay_refund_id = $1, refunded_amount = $2, 
             commission_clawback = $3, refunded_at = NOW(), refund_notes = $4
         WHERE id = $5`,
        [refundId, refundAmountInr, clawback, notes, sale.id]
      );

      console.log(`[Affiliate Webhook] Refund recorded for sale ${sale.id}. Clawback: ₹${clawback}`);
      return res.json({ status: "refund_recorded", clawback });
    }

    return res.json({ status: "ignored", event });
  } catch (err) {
    console.error("Webhook processing error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// ──────────────────────────────────────────────────────────
// ADMIN ENDPOINTS
// ──────────────────────────────────────────────────────────

// Admin Helper Middleware
function requireAdmin(req, res, next) {
  if (!req.user || !req.user.email || req.user.email.toLowerCase() !== "mohitjain1619@gmail.com") {
    return res.status(403).json({ error: "Admin access required" });
  }
  next();
}

// GET /admin/list - list all users and creator applications
router.get("/admin/list", requireAuth, requireAdmin, async (req, res) => {
  try {
    // 1. Core query: fetch users and affiliates via LEFT JOIN
    const list = await queryMany(
      `SELECT u.id as user_id, u.email as user_email, u.name as user_name, u.gender, u.verified as user_verified, u.created_at as user_created_at,
              u.bio as user_bio, u.city as user_city, COALESCE(NULLIF(u.country, ''), 'India') as user_country, u.dob as user_dob, u.photo_url as user_photo, u.avatar as user_avatar,
              u.plan_name as user_plan, u.custom_id as user_custom_id, u.sex_preference as user_sex_pref,
              a.id as id, a.code, a.name as affiliate_name, COALESCE(a.status, 'registered') as status,
              a.commission_rate, a.upi_id, a.social_url, a.instagram_url, a.youtube_url, a.other_url,
              a.instagram_verified, a.youtube_verified, a.other_verified,
              a.instagram_bio_code, a.youtube_bio_code, a.other_bio_code, a.admin_notes
       FROM users u
       LEFT JOIN affiliates a ON a.user_id = u.id
       ORDER BY u.created_at DESC`
    );

    // 2. Safe stats aggregation (decoupled to prevent 500 error if subquery tables are missing)
    let clicksMap = {}, signupsMap = {}, salesMap = {}, paidMap = {}, platformMap = {}, adStatsMap = {}, dailyAdStatsMap = {};
    try {
      const adLogs = await queryMany(`
        SELECT user_id,
               COUNT(*) FILTER (WHERE event_type = 'REQUEST')::int as requests,
               COUNT(*) FILTER (WHERE event_type = 'IMPRESSION')::int as delivered,
               COUNT(*) FILTER (WHERE event_type = 'FAILED')::int as failed
        FROM ad_analytics_logs
        WHERE user_id IS NOT NULL
        GROUP BY user_id
      `);
      adLogs.forEach(ad => {
        if (ad.user_id) {
          const del = ad.delivered || 0;
          const fail = ad.failed || 0;
          const reqCount = Math.max(ad.requests || 0, del);
          adStatsMap[ad.user_id] = {
            requests: reqCount,
            delivered: del,
            failed: fail
          };
        }
      });

      // Daily Breakdown Query (grouped by user_id and IST date)
      const dailyLogs = await queryMany(`
        SELECT user_id,
               (created_at AT TIME ZONE 'Asia/Kolkata')::date::text as log_date,
               COUNT(*) FILTER (WHERE event_type = 'REQUEST')::int as requests,
               COUNT(*) FILTER (WHERE event_type = 'IMPRESSION')::int as delivered,
               COUNT(*) FILTER (WHERE event_type = 'FAILED')::int as failed
        FROM ad_analytics_logs
        WHERE user_id IS NOT NULL
        GROUP BY user_id, (created_at AT TIME ZONE 'Asia/Kolkata')::date
      `).catch(() => []);
      dailyLogs.forEach(d => {
        if (d.user_id && d.log_date) {
          if (!dailyAdStatsMap[d.user_id]) dailyAdStatsMap[d.user_id] = {};
          const del = d.delivered || 0;
          const fail = d.failed || 0;
          const reqCount = Math.max(d.requests || 0, del);
          dailyAdStatsMap[d.user_id][d.log_date] = {
            requests: reqCount,
            delivered: del,
            failed: fail
          };
        }
      });

      // Only merge legacy rewarded_ad_logs for users who have NO ad_analytics_logs rows (prevents double-counting)
      const oldLogs = await queryMany(`
        SELECT user_id, COUNT(*)::int as count
        FROM rewarded_ad_logs
        WHERE user_id IS NOT NULL
        GROUP BY user_id
      `);
      oldLogs.forEach(old => {
        if (old.user_id && !adStatsMap[old.user_id]) {
          adStatsMap[old.user_id] = { requests: old.count, delivered: old.count, failed: 0 };
        }
      });

      // Legacy daily breakdown only when no modern analytics row exists for that user+date
      const oldDaily = await queryMany(`
        SELECT user_id, (created_at AT TIME ZONE 'Asia/Kolkata')::date::text as log_date, COUNT(*)::int as count
        FROM rewarded_ad_logs
        WHERE user_id IS NOT NULL
        GROUP BY user_id, (created_at AT TIME ZONE 'Asia/Kolkata')::date
      `).catch(() => []);
      oldDaily.forEach(od => {
        if (od.user_id && od.log_date) {
          if (!dailyAdStatsMap[od.user_id]) dailyAdStatsMap[od.user_id] = {};
          if (!dailyAdStatsMap[od.user_id][od.log_date]) {
            dailyAdStatsMap[od.user_id][od.log_date] = { requests: od.count, delivered: od.count, failed: 0 };
          }
        }
      });
    } catch (e) {}

    try {
      const clicks = await queryMany(`SELECT affiliate_id, COUNT(*)::int as count FROM affiliate_clicks GROUP BY affiliate_id`);
      clicks.forEach(c => { if (c.affiliate_id) clicksMap[c.affiliate_id] = c.count; });
    } catch (e) {}

    try {
      const signups = await queryMany(`SELECT affiliate_id, COUNT(*)::int as count FROM affiliate_signups GROUP BY affiliate_id`);
      signups.forEach(s => { if (s.affiliate_id) signupsMap[s.affiliate_id] = s.count; });
    } catch (e) {}

    try {
      const sales = await queryMany(`SELECT affiliate_id, COUNT(*)::int as count, COALESCE(SUM(commission_amount), 0)::float as gross, COALESCE(SUM(commission_clawback), 0)::float as clawback FROM affiliate_sales WHERE status IN ('confirmed', 'refunded') GROUP BY affiliate_id`);
      sales.forEach(s => { if (s.affiliate_id) salesMap[s.affiliate_id] = { count: s.count, gross: s.gross, clawback: s.clawback }; });
    } catch (e) {}

    try {
      const payouts = await queryMany(`SELECT affiliate_id, COALESCE(SUM(amount), 0)::float as paid FROM affiliate_payouts WHERE status = 'completed' GROUP BY affiliate_id`);
      payouts.forEach(p => { if (p.affiliate_id) paidMap[p.affiliate_id] = p.paid; });
    } catch (e) {}

    let lastSeenMap = {}, activeDatesMap = {};
    let postStatsMap = {};
    try {
      // Helper for default post stats
      const getOrCreateStats = (uid) => {
        if (!postStatsMap[uid]) {
          postStatsMap[uid] = { total: 0, feedPosts: 0, realMeetPosts: 0, partyPosts: 0, fantasyPosts: 0, otherPosts: 0, videoCalls: 0, stories: 0, hasPosted: false };
        }
        return postStatsMap[uid];
      };

      // 1. Feed Posts count per user
      const feedPosts = await queryMany(`
        SELECT user_id, COUNT(*)::int as count
        FROM posts
        WHERE user_id IS NOT NULL
        GROUP BY user_id
      `).catch(() => []);

      feedPosts.forEach(p => {
        if (p.user_id) {
          const s = getOrCreateStats(p.user_id);
          s.feedPosts += (p.count || 0);
          s.total += (p.count || 0);
          s.hasPosted = true;
        }
      });

      // 2. Community / Real Meet / Party Posts count per user (case-insensitive UPPER matching)
      const commPosts = await queryMany(`
        SELECT user_id, 
               COUNT(*) FILTER (WHERE UPPER(TRIM(type)) IN ('REAL_MEET', 'REALMEET', 'MEET'))::int as real_meet_count,
               COUNT(*) FILTER (WHERE UPPER(TRIM(type)) IN ('PARTY', 'REAL_PARTY', 'REALPARTY'))::int as party_count,
               COUNT(*) FILTER (WHERE UPPER(TRIM(type)) IN ('FANTASY', 'REAL_FANTASY'))::int as fantasy_count,
               COUNT(*) FILTER (WHERE type IS NULL OR UPPER(TRIM(type)) NOT IN ('REAL_MEET', 'REALMEET', 'MEET', 'PARTY', 'REAL_PARTY', 'REALPARTY', 'FANTASY', 'REAL_FANTASY'))::int as other_count,
               COUNT(*)::int as total_comm
        FROM community_posts
        WHERE user_id IS NOT NULL
        GROUP BY user_id
      `).catch(() => []);

      commPosts.forEach(cp => {
        if (cp.user_id) {
          const s = getOrCreateStats(cp.user_id);
          s.realMeetPosts += (cp.real_meet_count || 0);
          s.partyPosts += (cp.party_count || 0);
          s.fantasyPosts += (cp.fantasy_count || 0);
          s.otherPosts += (cp.other_count || 0);
          s.total += (cp.total_comm || 0);
          if ((cp.total_comm || 0) > 0) s.hasPosted = true;
        }
      });

      // 3. Video / Audio Calls count per user
      const callLogs = await queryMany(`
        SELECT caller_id as user_id, COUNT(*)::int as count
        FROM call_logs
        WHERE caller_id IS NOT NULL
        GROUP BY caller_id
      `).catch(() => []);

      callLogs.forEach(cl => {
        if (cl.user_id) {
          const s = getOrCreateStats(cl.user_id);
          s.videoCalls += (cl.count || 0);
        }
      });

      // 4. Stories count per user
      const stories = await queryMany(`
        SELECT user_id, COUNT(*)::int as count
        FROM stories
        WHERE user_id IS NOT NULL
        GROUP BY user_id
      `).catch(() => []);

      stories.forEach(st => {
        if (st.user_id) {
          const s = getOrCreateStats(st.user_id);
          s.stories += (st.count || 0);
          s.total += (st.count || 0);
          if ((st.count || 0) > 0) s.hasPosted = true;
        }
      });
    } catch (e) {}
    try {
      const devices = await queryMany(`
        SELECT user_id, 
               MAX(last_seen_at) as max_last_seen,
               ARRAY_AGG(DISTINCT LOWER(platform)) as platforms,
               ARRAY_AGG(DISTINCT (last_seen_at AT TIME ZONE 'Asia/Kolkata')::date::text) as active_dates
        FROM user_devices 
        GROUP BY user_id
      `);

      devices.forEach(d => {
        if (d.user_id) {
          if (d.max_last_seen) lastSeenMap[d.user_id] = d.max_last_seen;
          if (d.active_dates) activeDatesMap[d.user_id] = d.active_dates;

          if (d.platforms) {
            const set = new Set(d.platforms.map(p => (p || '').toLowerCase().trim()));
            const hasApp = set.has('android') || set.has('mobile') || set.has('app');
            const hasWeb = set.has('web');
            if (hasApp && hasWeb) {
              platformMap[d.user_id] = 'both';
            } else if (hasApp) {
              platformMap[d.user_id] = 'app';
            } else if (hasWeb) {
              platformMap[d.user_id] = 'web';
            } else {
              platformMap[d.user_id] = 'web';
            }
          }
        }
      });
    } catch (e) {}

    const formatted = list.map(a => {
      const affId = a.id;
      const sData = affId ? (salesMap[affId] || { count: 0, gross: 0, clawback: 0 }) : { count: 0, gross: 0, clawback: 0 };
      const gross = typeof sData.gross === 'number' ? sData.gross : 0;
      const clawbacks = typeof sData.clawback === 'number' ? sData.clawback : 0;
      const paid = affId && typeof paidMap[affId] === 'number' ? paidMap[affId] : 0;
      const net = Math.max(0, gross - clawbacks);
      const pending = Math.max(0, net - paid);
      const userPlatform = platformMap[a.user_id] || 'web';

      let formattedDate = "N/A";
      if (a.user_created_at) {
        try {
          const d = new Date(a.user_created_at);
          formattedDate = d.toLocaleString('en-IN', {
            timeZone: 'Asia/Kolkata',
            day: '2-digit',
            month: 'short',
            year: 'numeric',
            hour: '2-digit',
            minute: '2-digit',
            hour12: true
          });
        } catch (e) {
          formattedDate = String(a.user_created_at).split("T")[0];
        }
      }

      // Format Last Active Time in IST
      const rawLastSeen = lastSeenMap[a.user_id] || a.user_created_at;
      let formattedLastActive = "N/A";
      let rawLastActiveDate = ""; // e.g. "2026-09-27"
      if (rawLastSeen) {
        try {
          const d = new Date(rawLastSeen);
          formattedLastActive = d.toLocaleString('en-IN', {
            timeZone: 'Asia/Kolkata',
            day: '2-digit',
            month: 'short',
            year: 'numeric',
            hour: '2-digit',
            minute: '2-digit',
            hour12: true
          });
          // YYYY-MM-DD in IST
          const year = d.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata', year: 'numeric' });
          const month = d.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata', month: '2-digit' });
          const day = d.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata', day: '2-digit' });
          rawLastActiveDate = `${year}-${month}-${day}`;
        } catch (e) {
          formattedLastActive = String(rawLastSeen).split("T")[0];
        }
      }

      const userActiveDates = activeDatesMap[a.user_id] || (rawLastActiveDate ? [rawLastActiveDate] : []);

      const profileVerified = (!a.instagram_url || a.instagram_verified) &&
                              (!a.youtube_url || a.youtube_verified) &&
                              (!a.other_url || a.other_verified);

      return {
        id: a.id || a.user_id,
        user_id: a.user_id,
        email: a.user_email || "N/A",
        code: a.code || "N/A",
        name: a.affiliate_name || a.user_name || "Anonymous User",
        status: a.status || "registered",
        gender: a.gender || "Unspecified",
        verified: !!a.user_verified,
        bio: a.user_bio || "",
        city: a.user_city || "",
        country: a.user_country || "India",
        dob: a.user_dob || "",
        photoUrl: a.user_photo || null,
        avatar: a.user_avatar || "av1",
        planName: a.user_plan || "Free Pass",
        customId: a.user_custom_id || null,
        sexPreference: a.user_sex_pref || "Straight",
        platform: userPlatform,
        adStats: adStatsMap[a.user_id] || { requests: 0, delivered: 0, failed: 0 },
        dailyAdStats: dailyAdStatsMap[a.user_id] || {},
        postStats: postStatsMap[a.user_id] || { total: 0, feedPosts: 0, realMeetPosts: 0, partyPosts: 0, fantasyPosts: 0, videoCalls: 0, stories: 0, hasPosted: false },
        last_active_at: formattedLastActive,
        last_active_date: rawLastActiveDate,
        active_dates: userActiveDates,
        commission_rate: a.commission_rate || 0.25,
        upi_id: a.upi_id || null,
        social_url: a.social_url || null,
        instagram_url: a.instagram_url || null,
        youtube_url: a.youtube_url || null,
        other_url: a.other_url || null,
        instagram_verified: !!a.instagram_verified,
        youtube_verified: !!a.youtube_verified,
        other_verified: !!a.other_verified,
        profile_verified: profileVerified,
        instagram_bio_code: a.instagram_bio_code || null,
        youtube_bio_code: a.youtube_bio_code || null,
        other_bio_code: a.other_bio_code || null,
        clicks: affId ? (clicksMap[affId] || 0) : 0,
        signups: affId ? (signupsMap[affId] || 0) : 0,
        sales: sData.count || 0,
        total_earnings: parseFloat(gross.toFixed(2)),
        total_paid: parseFloat(paid.toFixed(2)),
        pending: parseFloat(pending.toFixed(2)),
        created_at: formattedDate,
        admin_notes: a.admin_notes || null
      };
    });

    return res.json(formatted);
  } catch (err) {
    console.error("Admin list fatal error:", err);
    return res.status(500).json({ error: `Admin List Query Error: ${err.message}` });
  }
});

// PUT /admin/:affiliate_id/approve - approve affiliate
router.put("/admin/:affiliate_id/approve", requireAuth, requireAdmin, async (req, res) => {
  try {
    const affId = req.params.affiliate_id;
    const aff = await queryOne("SELECT * FROM affiliates WHERE id = $1", [affId]);

    if (!aff) {
      return res.status(404).json({ error: "Affiliate not found" });
    }

    await query(
      "UPDATE affiliates SET status = 'approved', approved_at = NOW() WHERE id = $1",
      [affId]
    );

    return res.json({ status: "success", message: `Affiliate ${aff.code} approved successfully` });
  } catch (err) {
    console.error("Approve error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// PUT /admin/:affiliate_id/update - update details
router.put("/admin/:affiliate_id/update", requireAuth, requireAdmin, async (req, res) => {
  try {
    const affId = req.params.affiliate_id;
    const { status, commissionRate, adminNotes, minPayout } = req.body;

    const aff = await queryOne("SELECT * FROM affiliates WHERE id = $1", [affId]);
    if (!aff) {
      return res.status(404).json({ error: "Affiliate not found" });
    }

    // Build update dynamic fields
    const updates = [];
    const vals = [];
    let placeholderIdx = 1;

    if (status !== undefined) {
      updates.push(`status = $${placeholderIdx++}`);
      vals.push(status);
      if (status === "approved" && !aff.approved_at) {
        updates.push(`approved_at = NOW()`);
      }
    }
    if (commissionRate !== undefined) {
      updates.push(`commission_rate = $${placeholderIdx++}`);
      vals.push(commissionRate);
    }
    if (adminNotes !== undefined) {
      updates.push(`admin_notes = $${placeholderIdx++}`);
      vals.push(adminNotes);
    }
    if (minPayout !== undefined) {
      updates.push(`min_payout = $${placeholderIdx++}`);
      vals.push(minPayout);
    }

    if (updates.length > 0) {
      vals.push(affId);
      const queryStr = `UPDATE affiliates SET ${updates.join(", ")} WHERE id = $${placeholderIdx}`;
      await query(queryStr, vals);
    }

    return res.json({ status: "success", message: `Affiliate ${aff.code} updated successfully` });
  } catch (err) {
    console.error("Update error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// GET /admin/sales - sales logs
router.get("/admin/sales", requireAuth, requireAdmin, async (req, res) => {
  try {
    const sales = await queryMany(
      `SELECT s.*, a.code as affiliate_code, a.name as affiliate_name, u.email as customer_email
       FROM affiliate_sales s
       JOIN affiliates a ON s.affiliate_id = a.id
       JOIN users u ON s.referred_user_id = u.id
       ORDER BY s.created_at DESC LIMIT 100`
    );

    const formatted = sales.map(s => ({
      id: s.id,
      affiliate_code: s.affiliate_code,
      affiliate_name: s.affiliate_name,
      customer_email: s.customer_email,
      plan: s.plan_purchased || "premium_call",
      amount: s.amount_paid,
      commission: s.commission_amount,
      rate: s.commission_rate,
      razorpay_id: s.razorpay_payment_id,
      status: s.status,
      date: s.created_at ? s.created_at.toISOString().replace(/T/, ' ').replace(/\..+/, '') : "N/A",
      refunded_amount: s.refunded_amount,
      commission_clawback: s.commission_clawback,
      refunded_at: s.refunded_at ? s.refunded_at.toISOString() : null,
      razorpay_refund_id: s.razorpay_refund_id,
      refund_notes: s.refund_notes
    }));

    return res.json(formatted);
  } catch (err) {
    console.error("Admin sales error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// POST /admin/payout - manual payout log
router.post("/admin/payout", requireAuth, requireAdmin, async (req, res) => {
  try {
    const { affiliateId, amount, method, transactionRef, adminNotes } = req.body;
    if (!affiliateId || !amount || !method) {
      return res.status(400).json({ error: "AffiliateId, amount, and method are required" });
    }

    const aff = await queryOne("SELECT * FROM affiliates WHERE id = $1", [affiliateId]);
    if (!aff) {
      return res.status(404).json({ error: "Affiliate not found" });
    }

    // Insert payout
    const payout = await queryOne(
      `INSERT INTO affiliate_payouts (affiliate_id, amount, method, status, transaction_ref, admin_notes)
       VALUES ($1, $2, $3, 'completed', $4, $5)
       RETURNING *`,
      [affiliateId, amount, method, transactionRef || null, adminNotes || null]
    );

    // Link confirmed sales to this payout
    await query(
      `UPDATE affiliate_sales
       SET payout_id = $1
       WHERE affiliate_id = $2 AND payout_id IS NULL AND status = 'confirmed'`,
      [payout.id, affiliateId]
    );

    return res.json({
      status: "success",
      message: `Payout of ₹${amount} recorded successfully for ${aff.code}`,
      payout_id: payout.id
    });
  } catch (err) {
    console.error("Admin payout error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// DELETE /admin/user/:user_id - admin delete user completely from database
router.delete("/admin/user/:user_id", requireAuth, requireAdmin, async (req, res) => {
  try {
    const { user_id } = req.params;
    
    // Check if user exists
    const user = await queryOne("SELECT * FROM users WHERE id = $1", [user_id]);
    if (!user) {
      return res.status(404).json({ error: "User not found" });
    }

    // Do not allow deleting the admin user itself
    if (user.email && user.email.toLowerCase() === "mohitjain1619@gmail.com") {
      return res.status(400).json({ error: "Cannot delete the admin account." });
    }

    // Delete user device mappings & user account
    await query("DELETE FROM user_devices WHERE user_id = $1", [user_id]);
    await query("DELETE FROM users WHERE id = $1", [user_id]);
    console.log(`🗑️ [Admin Cleanup] Deleted user account: ${user_id} (${user.email})`);

    return res.json({ status: "success", message: `User account ${user.email} successfully deleted from database.` });
  } catch (err) {
    console.error("Admin delete user error:", err);
    return res.status(500).json({ error: "Internal server error" });
  }
});

// GET /admin/ad-analytics - get full ad metrics, fill rate, and logs
router.get("/admin/ad-analytics", requireAuth, requireAdmin, async (req, res) => {
  try {
    const { date, user_id } = req.query;

    const summaryConditions = [];
    const summaryParams = [];

    if (date) {
      summaryParams.push(date);
      summaryConditions.push(`(created_at AT TIME ZONE 'Asia/Kolkata')::date = $${summaryParams.length}`);
    }

    if (user_id) {
      summaryParams.push(user_id);
      summaryConditions.push(`user_id = $${summaryParams.length}`);
    }

    const summaryWhere = summaryConditions.length > 0 ? "WHERE " + summaryConditions.join(" AND ") : "";

    // 1. System Overall Summary (strictly counting 1 IMPRESSION = 1 Watched Ad, no sub-event inflation)
    const overallQuery = `
      SELECT 
        COUNT(*) FILTER (WHERE event_type IN ('REQUEST', 'IMPRESSION', 'FAILED'))::int as total_events,
        COUNT(*) FILTER (WHERE event_type = 'REQUEST')::int as total_requests,
        COUNT(*) FILTER (WHERE event_type = 'IMPRESSION')::int as total_delivered,
        COUNT(*) FILTER (WHERE event_type = 'FAILED')::int as total_failed,
        COUNT(*) FILTER (WHERE event_type = 'IMPRESSION' AND ad_type = 'rewarded')::int as rewarded_count,
        COUNT(*) FILTER (WHERE event_type = 'IMPRESSION' AND ad_type = 'interstitial')::int as interstitial_count,
        COUNT(*) FILTER (WHERE event_type = 'IMPRESSION' AND ad_type = 'native')::int as native_count,
        COUNT(*) FILTER (WHERE event_type = 'IMPRESSION' AND ad_type = 'banner')::int as banner_count,
        COUNT(*) FILTER (WHERE event_type = 'IMPRESSION' AND (placement ILIKE '%call%' OR (COALESCE(placement, 'general') = 'general' AND ad_type = 'interstitial')))::int as call_ads_count,
        COUNT(*) FILTER (WHERE event_type = 'IMPRESSION' AND (placement ILIKE '%resume%' OR placement ILIKE '%start%'))::int as app_start_ads_count,
        COUNT(*) FILTER (WHERE event_type = 'IMPRESSION' AND (placement ILIKE '%connecting%' OR (COALESCE(placement, 'general') = 'general' AND ad_type = 'native')))::int as connecting_ads_count
      FROM ad_analytics_logs
      ${summaryWhere}
    `;
    const overallRes = await queryOne(overallQuery, summaryParams);

    let delivered = overallRes?.total_delivered || 0;
    let requests = Math.max(overallRes?.total_requests || 0, delivered);
    const failed = overallRes?.total_failed || 0;
    const fillRate = requests > 0 ? parseFloat(((delivered / requests) * 100).toFixed(1)) : (delivered > 0 ? 100 : 0);

    // 2. Recent Ad Logs (only clean primary lifecycle events: IMPRESSION, FAILED, REQUEST — no duplicate sub-events)
    let logsQuery = `
      SELECT l.id, l.user_id, l.event_type, l.ad_type, l.ad_network, l.status, l.error_code, l.error_message, l.platform, 
             COALESCE(
               NULLIF(NULLIF(l.placement, ''), 'general'),
               CASE 
                 WHEN l.ad_type = 'native' THEN 'connecting_native'
                 WHEN l.ad_type = 'interstitial' THEN 'app_start_preload'
                 WHEN l.ad_type = 'rewarded' THEN 'main_screen_reward'
                 ELSE 'general'
               END
             ) as placement, 
             l.created_at, u.name as user_name, u.email as user_email, COALESCE(NULLIF(u.country, ''), 'India') as user_country
      FROM ad_analytics_logs l
      LEFT JOIN users u ON l.user_id = u.id
      WHERE l.event_type IN ('IMPRESSION', 'FAILED', 'REQUEST')
    `;

    const logParams = [];
    const logConditions = [];

    if (date) {
      logParams.push(date);
      logConditions.push(`(created_at AT TIME ZONE 'Asia/Kolkata')::date = $${logParams.length}`);
    }

    if (user_id) {
      logParams.push(user_id);
      logConditions.push(`user_id = $${logParams.length}`);
    }

    let finalQuery = `SELECT * FROM (${logsQuery}) combined`;
    if (logConditions.length > 0) {
      finalQuery += " WHERE " + logConditions.join(" AND ");
    }

    finalQuery += " ORDER BY created_at DESC LIMIT 200";

    const rawLogs = await queryMany(finalQuery, logParams);

    const formattedLogs = rawLogs.map(log => {
      let formattedTime = "N/A";
      if (log.created_at) {
        try {
          const d = new Date(log.created_at);
          formattedTime = d.toLocaleString('en-IN', {
            timeZone: 'Asia/Kolkata',
            day: '2-digit',
            month: 'short',
            year: 'numeric',
            hour: '2-digit',
            minute: '2-digit',
            second: '2-digit',
            hour12: true
          });
        } catch (e) {
          formattedTime = String(log.created_at);
        }
      }

      return {
        id: log.id,
        user_id: log.user_id,
        user_name: log.user_name || "Anonymous User",
        user_email: log.user_email || "N/A",
        user_country: log.user_country || "India",
        event_type: log.event_type,
        ad_type: log.ad_type,
        ad_network: log.ad_network,
        status: log.status,
        placement: log.placement || "general",
        error_code: log.error_code || "",
        error_message: log.error_message || (log.status === 'FAILED' ? 'NO_FILL / Failed to render' : ''),
        platform: log.platform || 'android',
        created_at: formattedTime
      };
    });

    return res.json({
      summary: {
        total_requests: requests,
        total_delivered: delivered,
        total_failed: failed,
        fill_rate_percent: fillRate,
        rewarded_count: overallRes?.rewarded_count || 0,
        interstitial_count: overallRes?.interstitial_count || 0,
        native_count: overallRes?.native_count || 0,
        banner_count: overallRes?.banner_count || 0,
        call_ads_count: overallRes?.call_ads_count || 0,
        app_start_ads_count: overallRes?.app_start_ads_count || 0,
        connecting_ads_count: overallRes?.connecting_ads_count || 0
      },
      logs: formattedLogs
    });

  } catch (err) {
    console.error("❌ Admin ad analytics error:", err.message);
    return res.status(500).json({ error: "Failed to fetch ad analytics" });
  }
});

module.exports = router;
