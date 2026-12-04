package com.mohit.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.mohit.camverz.api.TokenManager;
import org.json.JSONObject;
import io.socket.client.Socket;
import io.socket.emitter.Emitter;

import android.view.LayoutInflater;
import android.widget.ImageView;
import androidx.activity.OnBackPressedCallback;


import android.graphics.Color;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;

import com.ironsource.mediationsdk.adunit.adapter.utility.AdInfo;
import com.ironsource.mediationsdk.ads.nativead.LevelPlayMediaView;
import com.ironsource.mediationsdk.ads.nativead.LevelPlayNativeAd;
import com.ironsource.mediationsdk.ads.nativead.LevelPlayNativeAdListener;
import com.ironsource.mediationsdk.ads.nativead.NativeAdLayout;
import com.ironsource.mediationsdk.logger.IronSourceError;

public class ConnectingActivity extends BaseActivity {

    private static final String TAG = "ConnectingActivity";
    private Socket socket;
    private Emitter.Listener matchFoundListener;
    private Emitter.Listener matchCancelledListener;
    private Emitter.Listener limitExceededListener;
    private Emitter.Listener connectListener;
    private TokenManager tokenManager;
    private Handler queueHeartbeatHandler;
    private Runnable queueHeartbeatRunnable;

    private String category = "";
    private String userGender = "";
    private String myUid = "";
    private String matchedPeerId = null;

    private boolean isWaiting = false;
    private boolean matchAccepted = false;

    private Handler countdownHandler;
    private Runnable countdownRunnable;

    private Handler clientBotFallbackHandler;
    private Runnable clientBotFallbackRunnable;

    private TextView waitingText;
    private long searchStartTime = 0;

    // LevelPlay Bidding Native Ad
    private LevelPlayNativeAd levelPlayNativeAd;
    private FrameLayout nativeAdContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_connecting);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                leaveQueue();
                finish();
            }
        });

        tokenManager = TokenManager.getInstance(this);
        socket = SocketManager.getInstance();

        myUid = tokenManager.getUserId();
        category = getIntent().getStringExtra("category");
        if (category == null) category = "straight";

        waitingText = findViewById(R.id.waitingText);
        TextView categoryText = findViewById(R.id.categoryText);
        categoryText.setText("Category: " + category.substring(0, 1).toUpperCase() + category.substring(1));

        nativeAdContainer = findViewById(R.id.nativeAdContainer);

        // Start search timer
        searchStartTime = System.currentTimeMillis();

        setupSocketListeners();
        loadUserDataAndJoinQueue();
        loadBiddingNativeAd();

        findViewById(R.id.cancelButton).setOnClickListener(v -> {
            leaveQueue();
            finish();
        });

    }

    private void loadUserDataAndJoinQueue() {
        userGender = tokenManager.getUserGender();
        if (userGender == null || userGender.isEmpty()) {
            userGender = "unknown";
        }
        joinQueue();
    }

    private void joinQueue() {
        if (!isWaiting) isWaiting = true;
        matchedPeerId = null;

        runOnUiThread(() -> {
            if (waitingText != null && !isFinishing() && !isDestroyed()) {
                waitingText.setText("Finding a match...");
            }
        });

        try {
            if (myUid != null && !myUid.isEmpty()) {
                JSONObject regObj = new JSONObject();
                regObj.put("uid", myUid);
                socket.emit("register-user", regObj);
            }
            JSONObject obj = new JSONObject();
            obj.put("uid", myUid);
            obj.put("gender", userGender);
            obj.put("category", category);

            Log.d(TAG, "📤 join-queue (category: " + category + ", uid: " + myUid + ", gender: " + userGender + ")");
            socket.emit("join-queue", obj);
        } catch (Exception e) {
            Log.e(TAG, "join-queue failed: " + e.getMessage());
        }

        startQueueHeartbeat();
        startClientBotFallback();
    }

    private void startClientBotFallback() {
        cancelClientBotFallback();
        clientBotFallbackHandler = new Handler(Looper.getMainLooper());
        clientBotFallbackRunnable = () -> {
            if (isWaiting && !isFinishing() && !isDestroyed()) {
                triggerClientBotFallback();
            }
        };
        // 18.0s safety timer (2s after backend 16s timer) so users who mute/answer from a killed app have enough time to connect
        clientBotFallbackHandler.postDelayed(clientBotFallbackRunnable, 18000);
    }

    private void cancelClientBotFallback() {
        if (clientBotFallbackHandler != null && clientBotFallbackRunnable != null) {
            clientBotFallbackHandler.removeCallbacks(clientBotFallbackRunnable);
            clientBotFallbackHandler = null;
            clientBotFallbackRunnable = null;
        }
    }

    private void triggerClientBotFallback() {
        if (!isWaiting || isFinishing() || isDestroyed()) return;

        // Sexual orientation matching:
        // 'gay_straightgirls/Video_!.mp4' contains a MALE video.
        // It must ONLY be played to users who are seeking a MALE:
        // 1. Gay male (category == "gay")
        // 2. Straight girl (userGender == "female" && category == "straight")
        boolean isGayMale = "gay".equalsIgnoreCase(category);
        boolean isStraightGirl = "female".equalsIgnoreCase(userGender) && "straight".equalsIgnoreCase(category);
        boolean seekingMale = isGayMale || isStraightGirl;

        if (seekingMale) {
            String videoName = getNextUnseenBotVideoName("gay_straightgirls", 19);
            String[] persona = getBotPersona(videoName, true);
            String botId = persona[0];
            String botName = persona[1];
            String botAvatar = persona[2];
            String botAssetPath = "bot_videos/gay_straightgirls/" + videoName;
            String botVideoUrl = "https://android-9t8m.onrender.com/uploads/bot_videos/gay_straightgirls/" + videoName;

            Log.d(TAG, "🤖 [Client Fallback] User is seeking male -> matching with " + botName + " (" + videoName + ")");
            isWaiting = false;
            stopQueueHeartbeat();
            cancelClientBotFallback();

            startMatchTransitionCountdown(botId, botName, botAvatar, true, botVideoUrl, botAssetPath);
        } else {
            // User is seeking a FEMALE (e.g. Straight Boy or Lesbian Girl)
            String femaleAsset = findAvailableFemaleBotVideoAsset();
            String videoName = (femaleAsset != null) ? femaleAsset : getNextUnseenBotVideoName("gay_straightgirls", 19);
            String[] persona = getBotPersona(videoName, false);
            String botId = persona[0];
            String botName = persona[1];
            String botAvatar = persona[2];
            String botAssetPath = (femaleAsset != null) ? femaleAsset : "bot_videos/gay_straightgirls/" + videoName;
            String botVideoUrl = "https://android-9t8m.onrender.com/uploads/" + (femaleAsset != null ? femaleAsset : "bot_videos/gay_straightgirls/" + videoName);

            Log.d(TAG, "🤖 [Client Fallback] Female match -> matching with " + botName + " (" + videoName + ")");
            isWaiting = false;
            stopQueueHeartbeat();
            cancelClientBotFallback();

            startMatchTransitionCountdown(botId, botName, botAvatar, true, botVideoUrl, botAssetPath);
        }
    }

    /**
     * Persistent Unseen Bot Video Rotator:
     * Stores seen video history in SharedPreferences.
     * Even if user closes app and comes back 7 hours or 3 days later,
     * they will NEVER see a previously watched video until ALL videos are exhausted.
     */
    private String getNextUnseenBotVideoName(String category, int totalVideos) {
        android.content.SharedPreferences sp = getSharedPreferences("bot_video_history", MODE_PRIVATE);
        String seenKey = "seen_videos_" + category;
        String lastKey = "last_video_" + category;
        java.util.Set<String> seenSet = new java.util.HashSet<>(sp.getStringSet(seenKey, new java.util.HashSet<>()));
        String lastVideo = sp.getString(lastKey, "");

        java.util.List<String> unseen = new java.util.ArrayList<>();
        for (int i = 1; i <= totalVideos; i++) {
            String v = "video_" + i + ".mp4";
            if (!seenSet.contains(v)) {
                unseen.add(v);
            }
        }

        String chosen;
        if (!unseen.isEmpty()) {
            int rand = (int) (Math.random() * unseen.size());
            chosen = unseen.get(rand);
            seenSet.add(chosen);
        } else {
            // All videos seen in this cycle! Reset cycle, but do not play the last video immediately again
            seenSet.clear();
            java.util.List<String> resetPool = new java.util.ArrayList<>();
            for (int i = 1; i <= totalVideos; i++) {
                String v = "video_" + i + ".mp4";
                if (!v.equals(lastVideo)) {
                    resetPool.add(v);
                }
            }
            if (resetPool.isEmpty()) {
                resetPool.add("video_1.mp4");
            }
            chosen = resetPool.get((int) (Math.random() * resetPool.size()));
            seenSet.add(chosen);
        }

        sp.edit().putStringSet(seenKey, seenSet).putString(lastKey, chosen).apply();
        Log.d(TAG, "🎬 [Anti-Repeat] Category: " + category + " | Playing: " + chosen + " | Progress: " + seenSet.size() + "/" + totalVideos);
        return chosen;
    }

    private String[] getBotPersona(String videoName, boolean isMale) {
        int num = 1;
        try {
            String clean = videoName.replaceAll("[^0-9]", "");
            if (!clean.isEmpty()) num = Integer.parseInt(clean);
        } catch (Exception ignored) {}

        if (isMale) {
            String[] maleNames = {
                "Kabir Sharma", "Rohan Verma", "Sameer Khan", "Aryan Malhotra", "Vicky Rathore",
                "Devansh Joshi", "Aarav Patel", "Vikram Singhania", "Aditya Joshi", "Dev Chauhan",
                "Yash Mehra", "Karan Kapoor", "Nikhil Saxena", "Arjun Roy", "Manish Tiwari",
                "Rishi Oberoi", "Harsh Vardhan", "Siddharth Rao", "Varun Dhawan"
            };
            int idx = (num - 1) % maleNames.length;
            String name = maleNames[idx];
            String avatar = "av" + ((num % 15) + 1);
            String id = "bot_" + name.toLowerCase().replace(" ", "_") + "_" + num;
            return new String[]{id, name, avatar};
        } else {
            String[] femaleNames = {
                "Simran Kaur", "Priya Sharma", "Ananya Roy", "Riya Sen", "Tanya Singh",
                "Meera Kapoor", "Pooja Hegde", "Sneha Patel", "Kavya Nair", "Diya Mirza",
                "Ishita Dutta", "Tanvi Shah", "Roshni Chopra", "Payal Rajput", "Neha Kakkar"
            };
            int idx = (num - 1) % femaleNames.length;
            String name = femaleNames[idx];
            String avatar = "av" + (((num + 3) % 15) + 1);
            String id = "bot_" + name.toLowerCase().replace(" ", "_") + "_" + num;
            return new String[]{id, name, avatar};
        }
    }

    private String findAvailableFemaleBotVideoAsset() {
        String[] candidatePaths = {
            "bot_videos/straight_boys/Video_!.mp4",
            "bot_videos/straight_boys/video_1.mp4",
            "bot_videos/straightboys_lesbian/Video_!.mp4",
            "bot_videos/straightboys_lesbian/video_1.mp4"
        };
        for (String path : candidatePaths) {
            try {
                android.content.res.AssetFileDescriptor afd = getAssets().openFd(path);
                if (afd != null && afd.getLength() > 50000) {
                    afd.close();
                    return path;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    private void startQueueHeartbeat() {
        stopQueueHeartbeat();
        queueHeartbeatHandler = new Handler(Looper.getMainLooper());
        queueHeartbeatRunnable = new Runnable() {
            @Override
            public void run() {
                if (isWaiting && !isFinishing() && !isDestroyed()) {
                    Log.d(TAG, "💓 Queue heartbeat: Refreshing join-queue on backend...");
                    try {
                        JSONObject obj = new JSONObject();
                        obj.put("uid", myUid);
                        obj.put("gender", userGender);
                        obj.put("category", category);
                        socket.emit("join-queue", obj);
                    } catch (Exception e) {}
                    if (queueHeartbeatHandler != null) {
                        queueHeartbeatHandler.postDelayed(this, 25000); // 25s heartbeat to prevent resetting backend timer
                    }
                }
            }
        };
        queueHeartbeatHandler.postDelayed(queueHeartbeatRunnable, 25000);
    }

    private void stopQueueHeartbeat() {
        cancelClientBotFallback();
        if (queueHeartbeatHandler != null && queueHeartbeatRunnable != null) {
            queueHeartbeatHandler.removeCallbacks(queueHeartbeatRunnable);
            queueHeartbeatHandler = null;
            queueHeartbeatRunnable = null;
        }
    }

    private void leaveQueue() {
        destroyNativeAd();
        isWaiting = false;
        stopQueueHeartbeat();
        cancelCountdown();

        // If user cancels during matched countdown, notify peer immediately
        if (matchedPeerId != null) {
            try {
                JSONObject cancelObj = new JSONObject();
                cancelObj.put("uid", myUid);
                cancelObj.put("peerId", matchedPeerId);
                socket.emit("cancel-match", cancelObj);
                Log.d(TAG, "📤 cancel-match emitted for peer: " + matchedPeerId);
            } catch (Exception e) {
                Log.e(TAG, "cancel-match failed", e);
            }
            matchedPeerId = null;
        }

        try {
            JSONObject obj = new JSONObject();
            obj.put("uid", myUid);

            Log.d(TAG, "📤 leave-queue");
            socket.emit("leave-queue", obj);
        } catch (Exception e) {
            Log.e(TAG, "leave-queue failed: " + e.getMessage());
        }
    }

    private void cancelCountdown() {
        cancelClientBotFallback();
        if (countdownHandler != null && countdownRunnable != null) {
            countdownHandler.removeCallbacks(countdownRunnable);
            countdownHandler = null;
            countdownRunnable = null;
        }
    }

    private void setupSocketListeners() {
        removeSocketListeners();

        connectListener = args -> runOnUiThread(() -> {
            Log.d(TAG, "Socket reconnected in ConnectingActivity.");
            try {
                if (myUid != null && !myUid.isEmpty()) {
                    JSONObject regObj = new JSONObject();
                    regObj.put("uid", myUid);
                    socket.emit("register-user", regObj);
                }
            } catch (Exception e) {}
            if (isWaiting && !isFinishing() && !isDestroyed()) {
                Log.d(TAG, "Re-emitting join-queue after socket reconnect");
                joinQueue();
            }
        });
        socket.on(Socket.EVENT_CONNECT, connectListener);

        limitExceededListener = args -> {
            Log.w(TAG, "⚠️ Received limit-exceeded socket event.");
            runOnUiThread(this::showLimitExceededDialog);
        };
        socket.on("limit-exceeded", limitExceededListener);

        matchCancelledListener = args -> runOnUiThread(() -> {
            Log.w(TAG, "⚠️ Peer cancelled match during countdown. Returning to queue.");
            cancelCountdown();
            matchedPeerId = null;
            isWaiting = false;
            setupSocketListeners();
            joinQueue();
        });
        socket.on("match-cancelled", matchCancelledListener);

        matchFoundListener = args -> {
            Log.d(TAG, "📥 match-found socket event received. isWaiting=" + isWaiting);
            if (!isWaiting) return;

            try {
                JSONObject data = (JSONObject) args[0];
                String peerId = data.getString("peerId");
                String peerName = data.has("peerName") ? data.getString("peerName") : "";
                String peerAvatar = data.has("peerAvatar") ? data.getString("peerAvatar") : "";
                boolean isBotCall = data.has("isBotCall") && data.optBoolean("isBotCall");
                String botVideoUrl = data.has("botVideoUrl") ? data.optString("botVideoUrl") : "";
                String botAssetPath = data.has("botAssetPath") ? data.optString("botAssetPath") : "";
                String serverRoom = data.has("room") ? data.optString("room", "") : "";
                Log.d(TAG, "📥 match-found details -> peerId: " + peerId + ", isBotCall: " + isBotCall + ", room: " + serverRoom + ", myUid: " + myUid);

                if (peerId.equals(myUid)) return;

                runOnUiThread(() -> {
                    isWaiting = false;
                    matchAccepted = true;
                    stopQueueHeartbeat();
                    matchedPeerId = peerId;
                    startMatchTransitionCountdown(peerId, peerName, peerAvatar, isBotCall, botVideoUrl, botAssetPath, serverRoom);
                });

            } catch (Exception e) {
                Log.e(TAG, "match-found error: " + e.getMessage());
            }
        };
        socket.on("match-found", matchFoundListener);
    }

    private void startMatchTransitionCountdown(String peerId, String peerName, String peerAvatar, boolean isBotCall, String botVideoUrl, String botAssetPath) {
        startMatchTransitionCountdown(peerId, peerName, peerAvatar, isBotCall, botVideoUrl, botAssetPath, null);
    }

    private void startMatchTransitionCountdown(String peerId, String peerName, String peerAvatar, boolean isBotCall, String botVideoUrl, String botAssetPath, String serverRoom) {
        cancelCountdown();
        runOnUiThread(() -> {
            if (waitingText != null && !isFinishing() && !isDestroyed()) {
                String displayName = (peerName != null && !peerName.trim().isEmpty()) ? peerName : "Match";
                waitingText.setText("Matched with " + displayName + "! Connecting...");
            }
        });
        countdownHandler = new Handler(Looper.getMainLooper());
        countdownRunnable = () -> {
            if (isFinishing() || isDestroyed()) return;
            transitionToCall(peerId, peerName, peerAvatar, isBotCall, botVideoUrl, botAssetPath, serverRoom);
        };
        // Fast 300ms transition for real matches so caller joins WebRTC room immediately with broadcast acceptor
        countdownHandler.postDelayed(countdownRunnable, isBotCall ? 1500 : 300);
    }

    private void transitionToCall(String peerId, String peerName, String peerAvatar, boolean isBotCall, String botVideoUrl, String botAssetPath, String serverRoom) {
        destroyNativeAd();
        Log.d(TAG, "🚀 transitionToCall starting CallActivity with peerId: " + peerId + ", isBotCall: " + isBotCall);
        matchAccepted = true;
        Intent i = new Intent(ConnectingActivity.this, CallActivity.class);
        i.putExtra("peer", peerId);
        if (peerName != null && !peerName.isEmpty()) i.putExtra("peerName", peerName);
        if (peerAvatar != null && !peerAvatar.isEmpty()) i.putExtra("peerAvatar", peerAvatar);
        i.putExtra("category", category);
        String deterministicRoom = (serverRoom != null && !serverRoom.isEmpty())
                ? serverRoom
                : (myUid.compareTo(peerId) < 0 ? myUid + "_" + peerId : peerId + "_" + myUid);
        i.putExtra("roomName", deterministicRoom);
        i.putExtra("isBotCall", isBotCall);
        i.putExtra("botVideoUrl", botVideoUrl);
        i.putExtra("botAssetPath", botAssetPath);
        startActivity(i);
        finish();
    }

    // =========================================================================
    // LEVELPLAY HEADER BIDDING NATIVE AD INTEGRATION
    // =========================================================================

    private void loadBiddingNativeAd() {
        if (isFinishing() || isDestroyed()) return;

        if (tokenManager != null && tokenManager.isVideoCallAdFree()) {
            Log.d(TAG, "User has video call ad-free pass. Skipping native ad.");
            if (nativeAdContainer != null) {
                nativeAdContainer.setVisibility(View.GONE);
            }
            return;
        }

        // 1. Check if AdManager already has a preloaded Native Ad cached in memory
        LevelPlayNativeAd cached = AdManager.getInstance().consumePreloadedNativeAd();
        if (cached != null) {
            Log.d(TAG, "⚡ [LEVELPLAY INSTANT] Using Preloaded Native Ad from memory cache (0ms latency)!");
            destroyNativeAd();
            levelPlayNativeAd = cached;
            renderNativeAdView(cached);
            // Preload next one in background
            AdManager.getInstance().preloadNativeAd(this);
            return;
        }

        try {
            destroyNativeAd();

            Log.d(TAG, "📡 [LEVELPLAY] Requesting Bidding Native Ad (Placement: " + AdManager.LEVELPLAY_NATIVE_ID + ")...");
            LevelPlayNativeAd.Builder builder = new LevelPlayNativeAd.Builder();
            builder.withPlacementName(AdManager.LEVELPLAY_NATIVE_ID);
            builder.withActivity(this);
            builder.withListener(new LevelPlayNativeAdListener() {
                @Override
                public void onAdLoaded(LevelPlayNativeAd nativeAd, AdInfo adInfo) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            if (nativeAd != null) {
                                nativeAd.destroyAd();
                            }
                            return;
                        }
                        levelPlayNativeAd = nativeAd;
                        String network = adInfo != null && adInfo.getAdNetwork() != null ? adInfo.getAdNetwork() : "Bidding Winner";
                        Log.d(TAG, "🟢 [LEVELPLAY NATIVE LOADED] Winner: " + network);
                        renderNativeAdView(nativeAd);
                    });
                }

                @Override
                public void onAdLoadFailed(LevelPlayNativeAd nativeAd, IronSourceError error) {
                    runOnUiThread(() -> {
                        String msg = error != null ? error.getErrorMessage() : "Unknown error";
                        int code = error != null ? error.getErrorCode() : -1;
                        Log.w(TAG, "🔴 [LEVELPLAY NATIVE FAILED] " + msg + " [Code: " + code + "]");
                        if (nativeAdContainer != null) {
                            nativeAdContainer.setVisibility(View.GONE);
                        }
                    });
                }

                @Override
                public void onAdImpression(LevelPlayNativeAd nativeAd, AdInfo adInfo) {
                    Log.d(TAG, "👁️ LevelPlay Native Ad Impression recorded");
                }

                @Override
                public void onAdClicked(LevelPlayNativeAd nativeAd, AdInfo adInfo) {
                    Log.d(TAG, "🖱️ LevelPlay Native Ad clicked by user");
                }
            });

            levelPlayNativeAd = builder.build();
            levelPlayNativeAd.loadAd();
        } catch (Exception e) {
            Log.e(TAG, "Exception initializing LevelPlay Native Ad", e);
            if (nativeAdContainer != null) {
                nativeAdContainer.setVisibility(View.GONE);
            }
        }
    }

    private void renderNativeAdView(LevelPlayNativeAd nativeAd) {
        if (nativeAd == null || nativeAdContainer == null || isFinishing() || isDestroyed()) return;

        try {
            nativeAdContainer.removeAllViews();

            NativeAdLayout nativeAdLayout = (NativeAdLayout) LayoutInflater.from(this)
                    .inflate(R.layout.layout_levelplay_native_ad, nativeAdContainer, false);

            TextView tvTitle = nativeAdLayout.findViewById(R.id.lp_native_title);
            TextView tvAdvertiser = nativeAdLayout.findViewById(R.id.lp_native_advertiser);
            TextView tvBody = nativeAdLayout.findViewById(R.id.lp_native_body);
            ImageView ivIcon = nativeAdLayout.findViewById(R.id.lp_native_icon);
            Button btnCta = nativeAdLayout.findViewById(R.id.lp_native_cta);
            LevelPlayMediaView mediaView = nativeAdLayout.findViewById(R.id.lp_native_media_view);

            if (tvTitle != null && nativeAd.getTitle() != null) {
                tvTitle.setText(nativeAd.getTitle());
                nativeAdLayout.setTitleView(tvTitle);
            }
            if (tvAdvertiser != null && nativeAd.getAdvertiser() != null) {
                tvAdvertiser.setText(nativeAd.getAdvertiser());
                nativeAdLayout.setAdvertiserView(tvAdvertiser);
            }
            if (tvBody != null && nativeAd.getBody() != null) {
                tvBody.setText(nativeAd.getBody());
                nativeAdLayout.setBodyView(tvBody);
            }
            if (btnCta != null && nativeAd.getCallToAction() != null) {
                btnCta.setText(nativeAd.getCallToAction());
                nativeAdLayout.setCallToActionView(btnCta);
            }
            if (ivIcon != null && nativeAd.getIcon() != null && nativeAd.getIcon().getDrawable() != null) {
                ivIcon.setImageDrawable(nativeAd.getIcon().getDrawable());
                nativeAdLayout.setIconView(ivIcon);
            }
            if (mediaView != null) {
                nativeAdLayout.setMediaView(mediaView);
            }

            // Register native layout with SDK for click and impression tracking
            nativeAdLayout.registerNativeAdViews(nativeAd);

            nativeAdContainer.addView(nativeAdLayout);
            nativeAdContainer.setVisibility(View.VISIBLE);
            Log.d(TAG, "🖼️ LevelPlay Native Ad rendered successfully.");

        } catch (Exception e) {
            Log.e(TAG, "Error rendering LevelPlay native ad", e);
        }
    }

    private void destroyNativeAd() {
        try {
            if (levelPlayNativeAd != null) {
                levelPlayNativeAd.destroyAd();
                levelPlayNativeAd = null;
            }
            if (nativeAdContainer != null) {
                nativeAdContainer.removeAllViews();
                nativeAdContainer.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error destroying native ad: " + e.getMessage());
        }
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private void showRewardedAd() {
        Log.d(TAG, "🎉 User earned reward directly (ads disabled)!");
        runOnUiThread(() -> {
            android.widget.Toast.makeText(ConnectingActivity.this, "Extra call credited! Resuming matchmaking...", android.widget.Toast.LENGTH_SHORT).show();
            // Reset start time and rejoin queue
            searchStartTime = System.currentTimeMillis();
            setupSocketListeners();
            joinQueue();
        });
    }

    private void showLimitExceededDialog() {
        if (isFinishing() || isDestroyed()) return;

        // Stop waiting state
        isWaiting = false;
        removeSocketListeners();

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Daily Limit Reached")
                .setMessage("You have reached your daily free video call limit.\n\nSupport Camverz! Rate us 5 Stars on Play Store to get another free call instantly, or upgrade to premium for unlimited calls!")
                .setCancelable(false)
                .setPositiveButton("Get VIP Pass ⚡", (dialog, which) -> {
                    leaveQueue();
                    startActivity(new Intent(ConnectingActivity.this, PricingActivity.class));
                    finish();
                })
                .setNeutralButton("Rate 5 Stars ⭐", (dialog, which) -> {
                    redirectToPlayStoreAndReward();
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                    leaveQueue();
                    finish();
                })
                .show();
    }

    private void redirectToPlayStoreAndReward() {
        try {
            Intent playStoreIntent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + getPackageName()));
            playStoreIntent.setPackage("com.android.vending");
            playStoreIntent.addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY | Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            startActivity(playStoreIntent);
        } catch (Exception e) {
            try {
                Intent webIntent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + getPackageName()));
                webIntent.addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY | Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
                startActivity(webIntent);
            } catch (Exception ignored) {}
        }
        showRewardedAd();
    }

    @Override
    protected void onDestroy() {
        destroyNativeAd();
        cancelCountdown();
        if (!matchAccepted) {
            leaveQueue();
        }
        removeSocketListeners();
        super.onDestroy();
    }



    private void removeMatchFoundListener() {
        if (socket != null && matchFoundListener != null) {
            socket.off("match-found", matchFoundListener);
            matchFoundListener = null;
        }
    }

    private void checkAndRequestLocationPermission() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            androidx.core.app.ActivityCompat.requestPermissions(this,
                    new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION},
                    1001);
        }
    }

    private void removeSocketListeners() {
        if (socket == null) return;
        if (connectListener != null) {
            socket.off(Socket.EVENT_CONNECT, connectListener);
            connectListener = null;
        }
        if (matchFoundListener != null) {
            socket.off("match-found", matchFoundListener);
            matchFoundListener = null;
        }
        if (matchCancelledListener != null) {
            socket.off("match-cancelled", matchCancelledListener);
            matchCancelledListener = null;
        }
        if (limitExceededListener != null) {
            socket.off("limit-exceeded", limitExceededListener);
            limitExceededListener = null;
        }
        stopQueueHeartbeat();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!matchAccepted && isWaiting) {
            leaveQueue();
        }
    }
}
