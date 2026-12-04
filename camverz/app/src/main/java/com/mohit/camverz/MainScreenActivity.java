package com.mohit.camverz;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.RecyclerView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import com.google.firebase.messaging.FirebaseMessaging;
import java.util.List;

import com.google.gson.JsonObject;
import com.mohit.camverz.api.ApiClient;
import com.mohit.camverz.api.ApiService;
import com.mohit.camverz.api.TokenManager;
import com.mohit.camverz.OnboardingTourManager;
import com.mohit.camverz.SpotlightOverlayView;

import org.json.JSONException;
import org.json.JSONObject;

import io.socket.client.Socket;
import io.socket.emitter.Emitter;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

// import com.applovin.sdk.AppLovinSdk;
// import com.applovin.mediation.ads.MaxAdView;
// import com.applovin.sdk.AppLovinSdkUtils;

public class MainScreenActivity extends BaseActivity {

    private static final String TAG = "MainScreen";
    private Socket socket;
    private Emitter.Listener connectListener;
    private Emitter.Listener onlineUsersListener;
    private Emitter.Listener onlineCountListener;
    private Emitter.Listener matchFoundListener;
    private Emitter.Listener incomingPrivateCallListener;
    private Emitter.Listener newMessageListener;
    private TokenManager tokenManager;
    private ApiService api;

    private LinearLayout cardGay, cardLesbian, cardStraight;
    private LinearLayout chipCommunityHub, chipWebsiteHub;
    private TextView tvUserName, tvLiveCount;
    private ImageView menuIcon;
    private AppUpdateHelper appUpdateHelper;

    private FrameLayout videoNav, profileNav, imageNav, messageNav;
    private ImageView iconVideo, iconProfile, iconImage, iconMessage;
    private TextView messageBadge;
    private FrameLayout notificationLayout;
    private TextView notificationBadge;

    private String pendingCategory = "straight";
    private RecyclerView storiesRecyclerView;
    private StoriesAdapter storiesAdapter;
    private List<UserStories> userStoriesList = new java.util.ArrayList<>();
    private ProfileUpdateManager.OnProfileUpdatedListener profileUpdateListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_screen);

        // Apply edge-to-edge window insets to prevent status bar / navigation bar overlap
        applyWindowInsets(findViewById(R.id.top_nav_bar), findViewById(R.id.bottom_nav_bar));

        tokenManager = TokenManager.getInstance(this);
        if (!tokenManager.isLoggedIn() || !tokenManager.isOnboardingComplete()) {
            Log.w(TAG, "Session inactive or onboarding incomplete. Redirecting to appropriate screen.");
            Intent intent = new Intent(this, !tokenManager.isLoggedIn() ? LoginActivity.class : OnboardingActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }

        appUpdateHelper = new AppUpdateHelper(this);
        appUpdateHelper.checkForUpdates();

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isAdShowing || AdManager.getInstance().isAdWatchPending(MainScreenActivity.this)) {
                    Log.d(TAG, "🚫 Back press blocked because an ad is currently playing.");
                    return;
                }
                if (OnboardingTourManager.getInstance(MainScreenActivity.this).isTourPending(MainScreenActivity.this)) {
                    Toast.makeText(MainScreenActivity.this, "Please follow the tour to get started 👉", Toast.LENGTH_SHORT).show();
                    return;
                }
                finish();
            }
        });

        api = ApiClient.getInstance(this).getApi();
        socket = SocketManager.getInstance();

        // Register current user on socket for private calls
        try {
            JSONObject obj = new JSONObject();
            obj.put("uid", tokenManager.getUserId());
            socket.emit("register-user", obj);
        } catch (JSONException e) { e.printStackTrace(); }
        
        // Initialize global incoming call handler (works from any screen)
        IncomingCallHandler.getInstance().init(getApplication(), socket);

        // Initialize production-grade push notifications & FCM channels
        setupPushNotifications();

        profileUpdateListener = (userId, newName, newAvatar) -> {
            runOnUiThread(() -> {
                if (userId != null && userId.equals(tokenManager.getUserId())) {
                    if (tvUserName != null && newName != null && !newName.isEmpty()) {
                        String name = newName;
                        if (tokenManager.hasActivePlan()) {
                            name = "👑 " + name;
                        }
                        tvUserName.setText(name);
                    }
                }
                fetchActiveStories();
            });
        };
        ProfileUpdateManager.getInstance(this).registerListener(profileUpdateListener);

        // Sync user ad-free plan details
        api.getMe().enqueue(new retrofit2.Callback<JsonObject>() {
            @Override
            public void onResponse(retrofit2.Call<JsonObject> call, retrofit2.Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean() && data.has("user")) {
                        JsonObject userObj = data.getAsJsonObject("user");

                        // Check planName
                        String planName = userObj.has("planName") && !userObj.get("planName").isJsonNull()
                                ? userObj.get("planName").getAsString() : "";

                        // Check planExpiresAt — plan must not be expired
                        boolean planNotExpired = false;
                        if (userObj.has("planExpiresAt") && !userObj.get("planExpiresAt").isJsonNull()) {
                            try {
                                String expiresAtStr = userObj.get("planExpiresAt").getAsString();
                                java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
                                sdf.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                                java.util.Date expiresAt = sdf.parse(expiresAtStr);
                                if (expiresAt != null && expiresAt.after(new java.util.Date())) {
                                    planNotExpired = true;
                                }
                            } catch (Exception e) {
                                Log.w(TAG, "Could not parse planExpiresAt: " + e.getMessage());
                            }
                        }

                        boolean hasActivePlan = !planName.isEmpty() && !planName.equalsIgnoreCase("free") && planNotExpired;
                        boolean planIsAdFree = hasActivePlan && userObj.has("planIsAdFree") && userObj.get("planIsAdFree").getAsBoolean();

                        tokenManager.savePlanIsAdFree(planIsAdFree);
                        tokenManager.saveHasActivePlan(hasActivePlan);
                        tokenManager.savePlanName(planName);

                        String sexPref = "";
                        if (userObj.has("sexPreference") && !userObj.get("sexPreference").isJsonNull()) {
                            sexPref = userObj.get("sexPreference").getAsString();
                        } else if (userObj.has("sex_preference") && !userObj.get("sex_preference").isJsonNull()) {
                            sexPref = userObj.get("sex_preference").getAsString();
                        }
                        if (sexPref != null && !sexPref.trim().isEmpty()) {
                            String currentGender = tokenManager.getUserGender();
                            boolean isVerified = tokenManager.isVerified();
                            // Do not let backend default overwrite preference if female is unverified and hasn't confirmed preference yet
                            if (!("female".equalsIgnoreCase(currentGender) && !isVerified && !tokenManager.isFemalePostPrefConfirmed())) {
                                tokenManager.setSexPreference(sexPref.trim());
                            }
                        }

                        Log.d(TAG, "Plan sync: name=" + planName + ", adFree=" + planIsAdFree + ", active=" + hasActivePlan);

                        runOnUiThread(() -> {
                            if (tvUserName != null && tokenManager.getUserName() != null && !tokenManager.getUserName().isEmpty()) {
                                String name = tokenManager.getUserName();
                                if (hasActivePlan) {
                                    name = "👑 " + name;
                                }
                                tvUserName.setText(name);
                            }
                            checkPreferenceSelection();
                        });
                    }
                } else if (response.code() == 401) {
                    Log.w(TAG, "Sync failed: 401 Unauthorized. Redirecting to LoginActivity...");
                    logout();
                }
            }

            @Override
            public void onFailure(retrofit2.Call<JsonObject> call, Throwable t) {}
        });

        cardGay = findViewById(R.id.cardGay);
        cardLesbian = findViewById(R.id.cardLesbian);
        cardStraight = findViewById(R.id.cardStraight);
        tvUserName = findViewById(R.id.tvUserName);
        tvLiveCount = findViewById(R.id.tvLiveCount);
        menuIcon = findViewById(R.id.menu_icon);
        notificationLayout = findViewById(R.id.notification_layout);
        notificationBadge = findViewById(R.id.notification_badge);

        if (notificationLayout != null) {
            notificationLayout.setOnClickListener(v -> {
                Intent intent = new Intent(MainScreenActivity.this, NotificationActivity.class);
                startActivity(intent);
            });
        }

        // Admin shortcut for Mohit's accounts to test onboarding from the beginning anytime
        View topLogoContainer = findViewById(R.id.top_logo_container);
        if (topLogoContainer != null) {
            String myEmail = tokenManager.getUserEmail();
            boolean isMohitAdmin = myEmail != null && (
                    myEmail.trim().equalsIgnoreCase("mohitjain1619@gmail.com") ||
                    myEmail.trim().equalsIgnoreCase("mohitjain8120@gmail.com") ||
                    myEmail.trim().equalsIgnoreCase("mohitj8120@gmail.com") ||
                    myEmail.trim().equalsIgnoreCase("jainmohit8120@gmail.com")
            );
            if (isMohitAdmin) {
                topLogoContainer.setOnLongClickListener(v -> {
                    showAdminOnboardingResetDialog();
                    return true;
                });
            }
        }

        chipCommunityHub = findViewById(R.id.chip_community_hub);
        chipWebsiteHub = findViewById(R.id.chip_website_hub);

        if (tvUserName != null && tokenManager.getUserName() != null && !tokenManager.getUserName().isEmpty()) {
            String name = tokenManager.getUserName();
            if (tokenManager.hasActivePlan()) {
                name = "👑 " + name;
            }
            tvUserName.setText(name);
        }

        storiesRecyclerView = findViewById(R.id.storiesRecyclerView);
        if (storiesRecyclerView != null) {
            storiesRecyclerView.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this, androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false));
            storiesAdapter = new StoriesAdapter(this, userStoriesList, tokenManager.getUserEmail(), new StoriesAdapter.OnStoryActionListener() {
                @Override
                public void onStorySelected(UserStories us) {
                    Intent intent = new Intent(MainScreenActivity.this, StoryViewerActivity.class);
                    intent.putExtra("userStories", us);
                    startActivity(intent);
                }

                @Override
                public void onAddStorySelected() {
                    Intent intent = new Intent(MainScreenActivity.this, StoryCreatorActivity.class);
                    startActivity(intent);
                }
            });
            storiesRecyclerView.setAdapter(storiesAdapter);
        }

        if (chipCommunityHub != null) {
            chipCommunityHub.setOnClickListener(v -> {
                Intent intent = new Intent(MainScreenActivity.this, RealMeetActivity.class);
                startActivity(intent);
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            });
        }

        if (chipWebsiteHub != null) {
            chipWebsiteHub.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(MainScreenActivity.this, PricingActivity.class));
                } catch (Exception e) {
                    Toast.makeText(MainScreenActivity.this, "Could not open website", Toast.LENGTH_SHORT).show();
                }
            });
        }

        videoNav = findViewById(R.id.nav_video);
        profileNav = findViewById(R.id.nav_profile);
        imageNav = findViewById(R.id.nav_image);
        messageNav = findViewById(R.id.nav_message);
        iconVideo = findViewById(R.id.icon_video);
        iconProfile = findViewById(R.id.icon_profile);
        iconImage = findViewById(R.id.icon_image);
        iconMessage = findViewById(R.id.icon_message);
        messageBadge = findViewById(R.id.message_badge);

        setupSocketListeners();
        fetchUnreadMessages();

        Animation pop = AnimationUtils.loadAnimation(this, R.anim.icon_pop);

        videoNav.setOnClickListener(v -> {
            iconVideo.startAnimation(pop);
        });

        imageNav.setOnClickListener(v -> {
            iconImage.startAnimation(pop);
            Intent intent = new Intent(this, FeedActivity.class);
            startActivity(intent);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });

        messageNav.setOnClickListener(v -> {
            iconMessage.startAnimation(pop);
            Intent intent = new Intent(this, InboxActivity.class);
            startActivity(intent);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });

        profileNav.setOnClickListener(v -> {
            iconProfile.startAnimation(pop);

            iconProfile.setColorFilter(Color.parseColor("#4F46E5"));
            iconVideo.setColorFilter(Color.parseColor("#9CA3AF"));
            iconImage.setColorFilter(Color.parseColor("#9CA3AF"));
            iconMessage.setColorFilter(Color.parseColor("#9CA3AF"));

            Intent i = new Intent(this, ProfileActivity.class);
            i.putExtra("userId", tokenManager.getUserId());
            startActivity(i);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });

        menuIcon.setOnClickListener(this::showPopupMenu);

        addTouchScaleFeedback(cardStraight, cardGay, cardLesbian, chipCommunityHub, chipWebsiteHub, videoNav, profileNav, imageNav, messageNav);

        cardGay.setOnClickListener(v -> {
            if (!"male".equalsIgnoreCase(tokenManager.getUserGender())) {
                Toast.makeText(MainScreenActivity.this, R.string.toast_only_males_gay, Toast.LENGTH_SHORT).show();
                return;
            }
            goToConnecting("gay");
        });
        cardLesbian.setOnClickListener(v -> {
            if (!"female".equalsIgnoreCase(tokenManager.getUserGender())) {
                Toast.makeText(MainScreenActivity.this, R.string.toast_only_females_lesbian, Toast.LENGTH_SHORT).show();
                return;
            }
            goToConnecting("lesbian");
        });
        cardStraight.setOnClickListener(v -> goToConnecting("straight"));

        // Initialize Enterprise Push Notifications (Channels, Android 13+ runtime permissions, Token sync, Topics)
        initPushNotifications();
    }

    private void initPushNotifications() {
        // 1. Create notification channels
        NotificationHelper.createNotificationChannels(this);

        // 2. Request Android 13+ (API 33+) Runtime Notification Permission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1002);
            }
        }

        // 3. Register & Sync FCM Token
        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
            if (task.isSuccessful() && task.getResult() != null) {
                String token = task.getResult();
                Log.d(TAG, "FCM Device Token retrieved: " + token);
                tokenManager.saveFcmToken(token);
                tokenManager.syncFcmTokenToServer(this, token);
            } else {
                Log.w(TAG, "Fetching FCM registration token failed", task.getException());
            }
        });

        // 4. Subscribe to 'all_users' topic for massive 10 Lakhs broadcast campaigns with 0 server memory load
        FirebaseMessaging.getInstance().subscribeToTopic("all_users")
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        Log.d(TAG, "Subscribed to FCM topic: all_users");
                    }
                });
    }



    private void addTouchScaleFeedback(View... views) {
        for (View v : views) {
            if (v == null) continue;
            v.setOnTouchListener((view, event) -> {
                switch (event.getAction()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(120).start();
                        break;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        view.animate().scaleX(1.0f).scaleY(1.0f).setDuration(120).start();
                        break;
                }
                return false;
            });
        }
    }

    private void showPopupMenu(View view) {
        Context wrapper = new ContextThemeWrapper(this, R.style.CustomPopupStyle);
        PopupMenu popup = new PopupMenu(wrapper, view);
        popup.getMenuInflater().inflate(R.menu.top_menu, popup.getMenu());

        String userEmail = tokenManager != null ? tokenManager.getUserEmail() : null;
        boolean isDevOrTester = OnboardingTourManager.getInstance(this).isMohitTester(this);
        if (isDevOrTester) {
            boolean alwaysOn = OnboardingTourManager.getInstance(this).isTestModeAlwaysOn(this);
            popup.getMenu().add(0, 9996, 0, alwaysOn ? "🔁 Demo Test Mode: [ON]" : "🔁 Demo Test Mode: [OFF]");
            popup.getMenu().add(0, 9997, 0, "🎯 Restart Onboarding Tour");
            popup.getMenu().add(0, 9998, 0, "📊 Ad Testing Dashboard");
            popup.getMenu().add(0, 9999, 0, "🛠️ LevelPlay Test Suite (Meta)");
        }

        popup.setOnMenuItemClickListener(item -> {
            int itemId = item.getItemId();
            if (itemId == 9996) {
                boolean newState = !OnboardingTourManager.getInstance(this).isTestModeAlwaysOn(this);
                OnboardingTourManager.getInstance(this).setTestModeAlwaysOn(this, newState);
                if (newState) {
                    OnboardingTourManager.getInstance(this).resetTour(this);
                    checkAndShowOnboardingTour();
                    Toast.makeText(this, "🔁 Demo Test Mode ON! Tour will run every time.", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "Demo Test Mode OFF.", Toast.LENGTH_SHORT).show();
                }
                return true;
            } else if (itemId == 9997) {
                OnboardingTourManager.getInstance(this).resetTour(this);
                checkAndShowOnboardingTour();
                Toast.makeText(this, "🎯 Demo Tour Started! Tap highlighted steps.", Toast.LENGTH_SHORT).show();
                return true;
            } else if (itemId == 9998) {
                startActivity(new Intent(this, AdTestingActivity.class));
                return true;
            } else if (itemId == 9999) {
                AdManager.getInstance().launchTestSuite(this);
                return true;
            } else if (itemId == R.id.action_logout) {
                logout();
                return true;
            } else if (itemId == R.id.action_change_language) {
                Intent intent = new Intent(this, LanguageSelectionActivity.class);
                intent.putExtra("is_from_settings", true);
                startActivity(intent);
                return true;
            } else if (itemId == R.id.action_share_app) {
                shareApp();
                return true;
            } else if (itemId == R.id.action_rate_app) {
                openPlayStoreForRating();
                return true;
            }
            return false;
        });
        popup.show();
    }

    private void openPlayStoreForRating() {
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
        Toast.makeText(this, "Thank you for rating Camverz 5 Stars! ⭐", Toast.LENGTH_LONG).show();
    }

    private void shareApp() {
        try {
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Camverz: Video Call & Real Meet");
            String shareMessage = "\nHey! Download Camverz: Video Call & Real Meet App to make random video calls and connect with friends instantly!\n\n" +
                    "https://play.google.com/store/apps/details?id=com.mohit.camverz\n";
            shareIntent.putExtra(Intent.EXTRA_TEXT, shareMessage);
            startActivity(Intent.createChooser(shareIntent, "Share App via"));
        } catch (Exception e) {
            Toast.makeText(this, "Unable to share app", Toast.LENGTH_SHORT).show();
        }
    }

    private static final int REQUEST_CODE_POST_NOTIFICATIONS = 1010;

    private void setupPushNotifications() {
        try {
            // 1. Create all 4 notification channels
            NotificationHelper.createNotificationChannels(this);

            // 2. Request Android 13+ (API 33+) Runtime Permission
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(
                            this,
                            new String[]{Manifest.permission.POST_NOTIFICATIONS},
                            REQUEST_CODE_POST_NOTIFICATIONS
                    );
                }
            }

            // 3. Subscribe to 10 Lakh Broadcast Topic ("all_users")
            FirebaseMessaging.getInstance().subscribeToTopic("all_users")
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            Log.d(TAG, "📢 Subscribed to FCM 'all_users' broadcast topic");
                        }
                    });

            // 4. Retrieve current device token and sync to backend
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
                if (task.isSuccessful() && task.getResult() != null) {
                    String token = task.getResult();
                    Log.d(TAG, "🔑 FCM Device Token on start: " + token);
                    tokenManager.syncFcmTokenToServer(MainScreenActivity.this, token);
                } else {
                    Log.w(TAG, "Failed to retrieve FCM token on start", task.getException());
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error initializing push notifications", e);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!tokenManager.isLoggedIn() || !tokenManager.isOnboardingComplete()) {
            Intent intent = new Intent(this, !tokenManager.isLoggedIn() ? LoginActivity.class : OnboardingActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        if (appUpdateHelper != null) {
            appUpdateHelper.checkUpdateInProgress();
        }
        iconVideo.setColorFilter(Color.parseColor("#4F46E5"));
        iconProfile.setColorFilter(Color.parseColor("#9CA3AF"));
        iconImage.setColorFilter(Color.parseColor("#9CA3AF"));
        iconMessage.setColorFilter(Color.parseColor("#9CA3AF"));

        if (tokenManager.isLoggedIn()) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("uid", tokenManager.getUserId());
                socket.emit("register-user", obj);
                socket.emit("get-online-count");
            } catch (JSONException e) { e.printStackTrace(); }
            fetchUnreadMessages();
            fetchUnreadNotificationsCount();
        }
        checkPreferenceSelection();
        fetchActiveStories();
        AdManager.getInstance().preloadNativeAd(this);

        if (CallLimitManager.isDisconnectedDueToLimit(this)) {
            CallLimitManager.setDisconnectedDueToLimit(this, false);
            showCallLimitDisconnectedDialog();
        }

        checkAndShowOnboardingTour();
    }

    @Override
    protected void onPause() {
        super.onPause();
        SpotlightOverlayView.detach(this);
    }

    private void fetchUnreadNotificationsCount() {
        if (!tokenManager.isLoggedIn()) return;
        api.getNotificationUnreadCount().enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean() && data.has("unreadCount")) {
                        int count = data.get("unreadCount").getAsInt();
                        runOnUiThread(() -> {
                            if (count > 0 && notificationBadge != null) {
                                notificationBadge.setVisibility(View.VISIBLE);
                                if (count > 9) {
                                    notificationBadge.setText("9+");
                                } else {
                                    notificationBadge.setText(String.valueOf(count));
                                }
                            } else if (notificationBadge != null) {
                                notificationBadge.setVisibility(View.GONE);
                            }
                        });
                    }
                }
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Log.e(TAG, "Failed to fetch notification unread count", t);
            }
        });
    }

    private void fetchUnreadMessages() {
        if (!tokenManager.isLoggedIn()) return;

        api.getUnreadCount().enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        int unreadCount = 0;
                        if (data.has("count")) {
                            unreadCount = data.get("count").getAsInt();
                        } else if (data.has("unreadCount")) {
                            unreadCount = data.get("unreadCount").getAsInt();
                        }
                        updateUnreadMessagesCount(unreadCount);
                    }
                }
            }
            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Log.e(TAG, "Error fetching unread count", t);
            }
        });
    }

    private void updateUnreadMessagesCount(int count) {
        if (messageBadge != null) {
            if (count > 0) {
                messageBadge.setText(String.valueOf(count));
                messageBadge.setVisibility(View.VISIBLE);
            } else {
                messageBadge.setVisibility(View.GONE);
            }
        }
    }

    private void setupSocketListeners() {
        connectListener = args -> runOnUiThread(() -> {
            if (tvLiveCount != null) {
                tvLiveCount.setText(R.string.live_online);
            }
        });
        socket.on(Socket.EVENT_CONNECT, connectListener);

        onlineUsersListener = args -> {
            if (args != null && args.length > 0 && tvLiveCount != null) {
                try {
                    int count = Integer.parseInt(args[0].toString());
                    runOnUiThread(() -> tvLiveCount.setText(getString(R.string.online_count, count)));
                } catch (Exception e) {
                    Log.e(TAG, "Error parsing online count", e);
                }
            }
        };
        socket.on("online-users", onlineUsersListener);

        onlineCountListener = args -> {
            if (args != null && args.length > 0 && tvLiveCount != null) {
                try {
                    int count = Integer.parseInt(args[0].toString());
                    runOnUiThread(() -> tvLiveCount.setText(getString(R.string.online_count, count)));
                } catch (Exception e) {
                    Log.e(TAG, "Error parsing online count", e);
                }
            }
        };
        socket.on("online_count", onlineCountListener);

        matchFoundListener = args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String peerId = data.getString("peerId");
                Log.d(TAG, "Matched with: " + peerId);
                runOnUiThread(() -> Toast.makeText(MainScreenActivity.this, "Matched with: " + peerId, Toast.LENGTH_SHORT).show());
            } catch (JSONException e) {
                Log.e(TAG, "Error parsing match-found", e);
            }
        };
        socket.on("match-found", matchFoundListener);

        // incoming-private-call is handled globally by IncomingCallHandler

        newMessageListener = args -> runOnUiThread(this::fetchUnreadMessages);
        socket.on("new_message", newMessageListener);

        socket.on("profile_updated", args -> {
            if (args != null && args.length > 0) {
                try {
                    JSONObject data = (JSONObject) args[0];
                    String uid = data.optString("userId");
                    String name = data.optString("name");
                    String avatar = data.optString("avatar");
                    if (!uid.isEmpty()) {
                        ProfileUpdateManager.broadcastLocalProfileUpdate(MainScreenActivity.this, uid, name, avatar);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error handling socket profile_updated", e);
                }
            }
        });
    }

    private void logout() {
        // Destroy the global incoming call handler
        IncomingCallHandler.getInstance().destroy(getApplication());
        CallManager.reset();
        
        tokenManager.clearToken();
        socket.disconnect();
        Intent intent = new Intent(MainScreenActivity.this, LoginActivity.class);
        startActivity(intent);
        finish();
    }

    private boolean isVpnActive() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    android.net.Network activeNetwork = cm.getActiveNetwork();
                    android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(activeNetwork);
                    return caps != null && caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
                } else {
                    java.util.List<java.net.NetworkInterface> interfaces = java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces());
                    for (java.net.NetworkInterface networkInterface : interfaces) {
                        if (networkInterface.isUp()) {
                            String name = networkInterface.getName().toLowerCase();
                            if (name.contains("tun") || name.contains("ppp") || name.contains("p2p") || name.contains("tap")) {
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error checking VPN connection state", e);
        }
        return false;
    }

    private void goToConnecting(String category) {
        if (isVpnActive()) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("VPN Detected")
                .setMessage("Please turn off your VPN for video calling to work properly. VPN connections cause calls to fail.\n\nBehtar video call quality ke liye kripya apna VPN/Proxy band kijiye.")
                .setPositiveButton("OK", null)
                .show();
            return;
        }

        if ("female".equalsIgnoreCase(tokenManager.getUserGender()) && !tokenManager.isVerified()) {
            Toast.makeText(this, "Verification is required to start calling", Toast.LENGTH_LONG).show();
            Intent intent = new Intent(MainScreenActivity.this, VerificationInfoActivity.class);
            startActivity(intent);
            return;
        }
        pendingCategory = category;

        checkCallLimitsAndProceed(() -> {
            // Increment call attempt counter
            android.content.SharedPreferences prefs = getSharedPreferences("app_stats", MODE_PRIVATE);
            int attempts = prefs.getInt("call_attempts", 0);
            attempts++;
            prefs.edit().putInt("call_attempts", attempts).apply();

            Log.d(TAG, "Call attempt #" + attempts);
            proceedToConnectingDirectly();
        });
    }

    private void checkCallLimitsAndProceed(Runnable onPassed) {
        if (tokenManager.hasVideoCallPlan()) {
            onPassed.run();
            return;
        }

        if (CallLimitManager.isBlocked(this)) {
            showExceededBlockDialog();
            return;
        }

        long secondsLeft = CallLimitManager.getFreeSecondsLeft(this);
        if (secondsLeft <= 0) {
            int tier = CallLimitManager.getRewardedTier(this);
            if (tier == 1 || tier == 2) {
                showWatchAdsDialog(onPassed);
            } else {
                if (CallLimitManager.getLimitBlockedTime(this) == 0) {
                    CallLimitManager.setLimitBlockedTime(this, System.currentTimeMillis());
                }
                showExceededBlockDialog();
            }
            return;
        }

        onPassed.run();
    }

    private void showCallLimitDisconnectedDialog() {
        if (isFinishing() || isDestroyed()) return;

        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.call_limit_disconnected_title)
            .setMessage(R.string.call_limit_disconnected_msg)
            .setCancelable(false)
            .setPositiveButton(R.string.upgrade_to_vip_btn, (dialog, which) -> {
                startActivity(new Intent(MainScreenActivity.this, PricingActivity.class));
            })
            .setNegativeButton(R.string.watch_ads_btn, (dialog, which) -> {
                showWatchAdsDialog(() -> {});
            })
            .show();
    }

    private void showExceededBlockDialog() {
        if (isFinishing() || isDestroyed()) return;

        String remainingTime = CallLimitManager.getFormattedRemainingBlockTime(this);
        String title = getString(R.string.call_limit_over_title);
        String message = getString(R.string.call_limit_wait_msg, remainingTime);

        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton(R.string.upgrade_to_vip_btn, (dialog, which) -> {
                startActivity(new Intent(MainScreenActivity.this, PricingActivity.class));
            })
            .setNegativeButton(android.R.string.ok, null)
            .show();
    }

    private void showWatchAdsDialog(Runnable onPassed) {
        if (isFinishing() || isDestroyed()) return;

        // Preload parallel Dual-Auction (Interstitial & Rewarded) in background immediately
        AdManager.getInstance().preloadDualBiddingAds(this);

        int watched = CallLimitManager.getRewardedAdsWatched(this);
        int currentTier = CallLimitManager.getRewardedTier(this);
        String title = getString(R.string.call_limit_over_title);
        String message = getString(R.string.call_limit_watch_ads_msg, watched);

        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton(R.string.watch_ads_btn, (dialog, which) -> {
                final boolean[] rewardGranted = new boolean[]{false};

                if (AdManager.getInstance().isDualBiddingReady()) {
                    playCallLimitDualAd(rewardGranted, currentTier, onPassed);
                } else {
                    android.app.ProgressDialog progress = new android.app.ProgressDialog(MainScreenActivity.this);
                    progress.setMessage("Loading highest-paying ad... Please wait");
                    progress.setCancelable(false);
                    try { progress.show(); } catch (Exception ignored) {}

                    AdManager.getInstance().preloadDualBiddingAds(MainScreenActivity.this);

                    final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
                    final Runnable[] checkRunnable = new Runnable[1];
                    final int[] attempts = new int[]{0};

                    checkRunnable[0] = new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) {
                                try { progress.dismiss(); } catch (Exception ignored) {}
                                return;
                            }
                            if (AdManager.getInstance().isDualBiddingReady()) {
                                try { progress.dismiss(); } catch (Exception ignored) {}
                                playCallLimitDualAd(rewardGranted, currentTier, onPassed);
                            } else if (++attempts[0] < 12) { // 3 seconds timeout (12 * 250ms)
                                handler.postDelayed(this, 250);
                            } else {
                                try { progress.dismiss(); } catch (Exception ignored) {}
                                Toast.makeText(MainScreenActivity.this, "Ad is loading, please try again in a few seconds.", Toast.LENGTH_SHORT).show();
                                showWatchAdsDialog(onPassed);
                            }
                        }
                    };
                    handler.postDelayed(checkRunnable[0], 250);
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void playCallLimitDualAd(boolean[] rewardGranted, int currentTier, Runnable onPassed) {
        AdManager.getInstance().showRewardedAd(MainScreenActivity.this, "call_limit_rewarded", new AdManager.RewardedAdCallback() {
            @Override
            public void onRewardEarned() {
                rewardGranted[0] = true;
            }

            @Override
            public void onAdDismissed(boolean rewarded) {
                runOnUiThread(() -> {
                    // Preload immediately for the NEXT ad (2/3 or 3/3)
                    AdManager.getInstance().preloadDualBiddingAds(MainScreenActivity.this);

                    if (rewardGranted[0] || rewarded) {
                        CallLimitManager.incrementRewardedAdsWatched(MainScreenActivity.this);
                        int newWatched = CallLimitManager.getRewardedAdsWatched(MainScreenActivity.this);
                        if (newWatched >= 3) {
                            int nextTier = currentTier + 1; // Tier 1 -> Tier 2, Tier 2 -> Tier 3
                            CallLimitManager.setRewardedTier(MainScreenActivity.this, nextTier);
                            CallLimitManager.addFreeSeconds(MainScreenActivity.this, 300); // 5 minutes
                            CallLimitManager.resetRewardedAdsWatched(MainScreenActivity.this);
                            CallLimitManager.setDisconnectedDueToLimit(MainScreenActivity.this, false);
                            Log.d(TAG, "🎉 3/3 ads watched! Free seconds now: " + CallLimitManager.getFreeSecondsLeft(MainScreenActivity.this) + ", tier: " + nextTier);

                            new androidx.appcompat.app.AlertDialog.Builder(MainScreenActivity.this)
                                .setTitle("Timing Extended! 🎉")
                                .setMessage("Badhai ho! Aapka call timing badha diya gaya hai. Aap calling jari rakh sakte hain.")
                                .setPositiveButton("Start Calling", (d, w) -> onPassed.run())
                                .show();
                        } else {
                            Toast.makeText(MainScreenActivity.this, "Ad watched! (" + newWatched + "/3)", Toast.LENGTH_SHORT).show();
                            showWatchAdsDialog(onPassed);
                        }
                    } else {
                        new androidx.appcompat.app.AlertDialog.Builder(MainScreenActivity.this)
                            .setTitle("Ad Incomplete ⚠️")
                            .setMessage("Aapne video ad poora nahi dekha ya beech me band kar diya! Call time paane ke liye poora ad dekhna anivarya hai. Ye ad count nahi hua.")
                            .setPositiveButton("Try Again", (d, w) -> showWatchAdsDialog(onPassed))
                            .setNegativeButton("Cancel", null)
                            .show();
                    }
                });
            }

            @Override
            public void onAdFailed(String reason) {
                runOnUiThread(() -> {
                    AdManager.getInstance().preloadDualBiddingAds(MainScreenActivity.this);
                    Toast.makeText(MainScreenActivity.this, "Video ad is loading, please try again in a few seconds.", Toast.LENGTH_SHORT).show();
                    showWatchAdsDialog(onPassed);
                });
            }
        });
    }

    private void fetchActiveStories() {
        if (!tokenManager.isLoggedIn()) return;
        api.getActiveStories().enqueue(new retrofit2.Callback<JsonObject>() {
            @Override
            public void onResponse(retrofit2.Call<JsonObject> call, retrofit2.Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        JsonObject data = response.body();
                        if (data.has("ok") && data.get("ok").getAsBoolean() && data.has("usersWithStories")) {
                            com.google.gson.JsonArray arr = data.getAsJsonArray("usersWithStories");
                            List<UserStories> activeStories = new java.util.ArrayList<>();
                            com.google.gson.Gson gson = new com.google.gson.Gson();
                            for (com.google.gson.JsonElement el : arr) {
                                try {
                                    UserStories us = gson.fromJson(el, UserStories.class);
                                    if (us != null) {
                                        activeStories.add(us);
                                    }
                                } catch (Throwable parseEx) {
                                    Log.e("MainScreenActivity", "Skipping malformed story item", parseEx);
                                }
                            }
                            runOnUiThread(() -> {
                                userStoriesList.clear();
                                userStoriesList.addAll(activeStories);
                                if (storiesAdapter != null) {
                                    storiesAdapter.notifyDataSetChanged();
                                }
                            });
                        }
                    } catch (Throwable t) {
                        Log.e("MainScreenActivity", "Error processing active stories payload", t);
                    }
                }
            }

            @Override
            public void onFailure(retrofit2.Call<JsonObject> call, Throwable t) {
                Log.e("MainScreenActivity", "Fetch active stories failed", t);
            }
        });
    }

    private void loadBannerAd() {
        // Ads disabled in main app
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppUpdateHelper.RC_APP_UPDATE) {
            if (resultCode != RESULT_OK) {
                Log.e(TAG, "Immediate update flow failed or cancelled. Restarting update flow...");
                if (appUpdateHelper != null) {
                    appUpdateHelper.checkForUpdates();
                }
            }
        }
    }

    private void proceedToConnectingDirectly() {
        Intent intent = new Intent(MainScreenActivity.this, ConnectingActivity.class);
        intent.putExtra("category", pendingCategory);
        startActivity(intent);
    }


    @Override
    protected void onDestroy() {
        super.onDestroy();
        SpotlightOverlayView.detach(this);
        if (profileUpdateListener != null) {
            ProfileUpdateManager.getInstance(this).unregisterListener(profileUpdateListener);
        }
        if (socket != null) {
            if (connectListener != null) socket.off(Socket.EVENT_CONNECT, connectListener);
            if (onlineUsersListener != null) socket.off("online-users", onlineUsersListener);
            if (onlineCountListener != null) socket.off("online_count", onlineCountListener);
            if (matchFoundListener != null) socket.off("match-found", matchFoundListener);
            // incoming-private-call is managed by IncomingCallHandler (global, not removed here)
            if (newMessageListener != null) socket.off("new_message", newMessageListener);
        }
    }

    private void checkAndShowOnboardingTour() {
        OnboardingTourManager tourManager = OnboardingTourManager.getInstance(this);
        if (!tourManager.isTourPending(this)) {
            SpotlightOverlayView.detach(this);
            return;
        }

        int stage = tourManager.getTourStage(this);

        if (stage == OnboardingTourManager.STAGE_FEED_POST) {
            // Stage 1: Highlight Feed navigation icon (imageNav) with animated tapping finger
            if (imageNav != null) {
                imageNav.post(() -> {
                    SpotlightOverlayView.attach(this, imageNav,
                            "Tap to open Feed",
                            true, Color.parseColor("#00FFFF"), () -> {
                                SpotlightOverlayView.detach(this);
                                Intent feedIntent = new Intent(MainScreenActivity.this, FeedActivity.class);
                                feedIntent.putExtra("is_onboarding_tour", true);
                                startActivity(feedIntent);
                                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                            });
                });
            }
        } else if (stage == OnboardingTourManager.STAGE_RETURN_HOME || stage == OnboardingTourManager.STAGE_RANDOM_CALL) {
            // Stage 2/3: If returning home, ensure stage is set to RANDOM_CALL
            if (stage == OnboardingTourManager.STAGE_RETURN_HOME) {
                tourManager.setTourStage(this, OnboardingTourManager.STAGE_RANDOM_CALL);
            }

            // Highlight valid preferences based on user gender
            String userGender = tokenManager.getUserGender();
            boolean isMale = "male".equalsIgnoreCase(userGender);
            boolean isFemale = "female".equalsIgnoreCase(userGender);

            // Smooth scroll down so preference cards are 100% visible
            android.widget.ScrollView scrollView = findViewById(R.id.main_scroll_view);
            if (scrollView != null && cardStraight != null) {
                scrollView.post(() -> {
                    int scrollY = Math.max(0, cardStraight.getTop() - 30);
                    scrollView.smoothScrollTo(0, scrollY);

                    // Allow smooth scroll to settle before measuring & attaching spotlight
                    scrollView.postDelayed(() -> {
                        if (isFinishing() || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && isDestroyed())) return;

                        List<SpotlightOverlayView.TargetItem> targets = new java.util.ArrayList<>();
                        if (cardStraight != null) {
                            targets.add(new SpotlightOverlayView.TargetItem(cardStraight, false, Color.parseColor("#FF9F43"), () -> handleTourCallClick("straight")));
                        }
                        if (cardGay != null && (isMale || (!isMale && !isFemale))) {
                            targets.add(new SpotlightOverlayView.TargetItem(cardGay, false, Color.parseColor("#FF6B6B"), () -> handleTourCallClick("gay")));
                        }
                        if (cardLesbian != null && (isFemale || (!isMale && !isFemale))) {
                            targets.add(new SpotlightOverlayView.TargetItem(cardLesbian, false, Color.parseColor("#9B51E0"), () -> handleTourCallClick("lesbian")));
                        }

                        if (!targets.isEmpty()) {
                            SpotlightOverlayView.attachMulti(this, targets, "Choose your preference to start video call");
                        }
                    }, 350);
                });
            } else {
                List<SpotlightOverlayView.TargetItem> targets = new java.util.ArrayList<>();
                if (cardStraight != null) {
                    targets.add(new SpotlightOverlayView.TargetItem(cardStraight, false, Color.parseColor("#FF9F43"), () -> handleTourCallClick("straight")));
                }
                if (cardGay != null && (isMale || (!isMale && !isFemale))) {
                    targets.add(new SpotlightOverlayView.TargetItem(cardGay, false, Color.parseColor("#FF6B6B"), () -> handleTourCallClick("gay")));
                }
                if (cardLesbian != null && (isFemale || (!isMale && !isFemale))) {
                    targets.add(new SpotlightOverlayView.TargetItem(cardLesbian, false, Color.parseColor("#9B51E0"), () -> handleTourCallClick("lesbian")));
                }

                if (!targets.isEmpty() && cardStraight != null) {
                    cardStraight.post(() -> {
                        SpotlightOverlayView.attachMulti(this, targets, "Choose your preference to start video call");
                    });
                }
            }
        }
    }

    private void handleTourCallClick(String category) {
        String gender = tokenManager.getUserGender();
        if ("gay".equalsIgnoreCase(category) && !"male".equalsIgnoreCase(gender)) {
            Toast.makeText(this, R.string.toast_only_males_gay, Toast.LENGTH_SHORT).show();
            return;
        }
        if ("lesbian".equalsIgnoreCase(category) && !"female".equalsIgnoreCase(gender)) {
            Toast.makeText(this, R.string.toast_only_females_lesbian, Toast.LENGTH_SHORT).show();
            return;
        }

        // Immediately save preference to TokenManager and backend
        String prefFormatted = "Straight";
        if ("gay".equalsIgnoreCase(category)) prefFormatted = "Gay";
        else if ("lesbian".equalsIgnoreCase(category)) prefFormatted = "Lesbian";

        tokenManager.setSexPreference(prefFormatted);
        java.util.Map<String, Object> updates = new java.util.HashMap<>();
        updates.put("sex_preference", prefFormatted);
        api.updateMe(updates).enqueue(new Callback<JsonObject>() {
            @Override public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {}
            @Override public void onFailure(Call<JsonObject> call, Throwable t) {}
        });

        // Female verification check
        if ("female".equalsIgnoreCase(gender) && !tokenManager.isVerified()) {
            showFemaleVerificationTourDialog();
            return;
        }

        // Male or already verified:
        OnboardingTourManager.getInstance(this).markTourCompleted(this);
        SpotlightOverlayView.detach(this);
        goToConnecting(category);
    }

    private void showFemaleVerificationTourDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Quick Verification Required")
                .setMessage("To keep our community safe and real, female users must complete a quick face verification before video calling.")
                .setCancelable(false)
                .setPositiveButton("Verify Now", (dialog, which) -> {
                    Intent intent = new Intent(MainScreenActivity.this, VerificationInfoActivity.class);
                    startActivity(intent);
                })
                .show();
    }

    private void checkPreferenceSelection() {
        if (tokenManager.isLoggedIn() && tokenManager.getSexPreference().isEmpty()) {
            // Female users must be verified before they are prompted for preference selection
            String gender = tokenManager.getUserGender();
            boolean isVerified = tokenManager.isVerified();
            if ("female".equalsIgnoreCase(gender) && !isVerified) {
                return;
            }

            PreferenceSelectionDialog dialog = new PreferenceSelectionDialog(this, preference -> {
                Toast.makeText(this, "Sex preference updated: " + preference, Toast.LENGTH_SHORT).show();
            });
            dialog.show();
        }
    }

    private void showAdminOnboardingResetDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("🛠️ Admin: Restart Onboarding")
                .setMessage("Reset onboarding state and test all onboarding flows from the beginning?")
                .setPositiveButton("Start Fresh", (dialog, which) -> {
                    tokenManager.setOnboardingComplete(false);
                    try {
                        java.util.Map<String, Object> resetMap = new java.util.HashMap<>();
                        resetMap.put("city", "");
                        resetMap.put("country", "");
                        resetMap.put("dob", "");
                        api.updateMe(resetMap).enqueue(new retrofit2.Callback<JsonObject>() {
                            @Override
                            public void onResponse(retrofit2.Call<JsonObject> call, retrofit2.Response<JsonObject> response) {}
                            @Override
                            public void onFailure(retrofit2.Call<JsonObject> call, Throwable t) {}
                        });
                    } catch (Exception ignored) {}

                    Intent intent = new Intent(MainScreenActivity.this, OnboardingActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                })
                .setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss())
                .show();
    }
}
