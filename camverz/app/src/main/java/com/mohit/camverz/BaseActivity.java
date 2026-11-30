package com.mohit.camverz;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import androidx.activity.OnBackPressedCallback;

public class BaseActivity extends AppCompatActivity {

    private static final boolean ENABLE_SCREENSHOT_PROTECTION = false;
    private static final String TAG = "BaseActivity";

    private final BroadcastReceiver unreadCountReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && UnreadManager.ACTION_UNREAD_COUNT_CHANGED.equals(intent.getAction())) {
                int count = intent.getIntExtra("unread_count", 0);
                updateGlobalUnreadBadge(count);
            }
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        Context contextWithLocale = newBase != null ? LocaleHelper.applyLocale(newBase) : null;
        super.attachBaseContext(contextWithLocale != null ? contextWithLocale : newBase);
    }

    public static void initializeIronSource(android.app.Activity activity) {
        AdManager.getInstance().init(activity);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isAdShowing || AdManager.getInstance().isAdWatchPending(BaseActivity.this)) {
                    Log.d(TAG, "🚫 Back press blocked because an ad is currently playing.");
                    return;
                }
                finish();
            }
        });

        try {
            // Enable edge-to-edge window insets
            androidx.activity.EdgeToEdge.enable(this);
            
            // Ensure status bar icons are white on dark ambient backgrounds using AndroidX WindowInsetsControllerCompat
            androidx.core.view.WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            if (insetsController != null) {
                insetsController.setAppearanceLightStatusBars(false);
                insetsController.setAppearanceLightNavigationBars(false);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to enable edge-to-edge / status bar styling", e);
        }

        boolean isDebug = com.mohit.camverz.BuildConfig.DEBUG;
        if (ENABLE_SCREENSHOT_PROTECTION && !isDebug) {
            try {
                getWindow().setFlags(
                    WindowManager.LayoutParams.FLAG_SECURE,
                    WindowManager.LayoutParams.FLAG_SECURE
                );

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    getWindow().setFlags(
                        WindowManager.LayoutParams.FLAG_SECURE,
                        WindowManager.LayoutParams.FLAG_SECURE
                    );
                }
                Log.d(TAG, "✅ Screenshot/Recording Protection: ON");
            } catch (Exception e) {
                Log.e(TAG, "Failed to set SECURE flag", e);
            }
        } else {
            Log.d(TAG, "⚠️ Screenshot/Recording Protection: OFF (DEBUG MODE OR BYPASS)");
        }
        // Initialize AdManager globally across all activities (isolated from AdTestingActivity and LanguageSelectionActivity)
        if (!getClass().getSimpleName().contains("AdTestingActivity")
                && !getClass().getSimpleName().contains("LanguageSelectionActivity")) {
            // Post slightly on main looper so that transient redirect activities (like LoginActivity redirecting to LanguageSelection)
            // don't initialize heavy ad SDKs on an activity that is finishing
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    try {
                        initializeIronSource(this);
                    } catch (Throwable t) {
                        Log.e(TAG, "Error initializing IronSource in BaseActivity", t);
                    }
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            IntentFilter filter = new IntentFilter(UnreadManager.ACTION_UNREAD_COUNT_CHANGED);
            LocalBroadcastManager.getInstance(this).registerReceiver(unreadCountReceiver, filter);
            UnreadManager.getInstance().fetchUnreadCount(this);
            updateGlobalUnreadBadge(UnreadManager.getInstance().getUnreadCount());
        } catch (Exception e) {
            Log.e(TAG, "Error registering unread receiver in onResume", e);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(unreadCountReceiver);
        } catch (Exception e) {
            Log.e(TAG, "Error unregistering unread receiver in onPause", e);
        }
    }

    protected void updateGlobalUnreadBadge(int count) {
        runOnUiThread(() -> {
            try {
                TextView messageBadge = findViewById(R.id.message_badge);
                if (messageBadge != null) {
                    if (count > 0) {
                        messageBadge.setText(String.valueOf(count));
                        messageBadge.setVisibility(View.VISIBLE);
                    } else {
                        messageBadge.setVisibility(View.GONE);
                    }
                }

                TextView headerInboxText = findViewById(R.id.tvHeaderInboxText);
                if (headerInboxText != null) {
                    if (count > 0) {
                        headerInboxText.setText("💬 Inbox (" + count + ")");
                    } else {
                        headerInboxText.setText("💬 Inbox");
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error updating global unread badge UI", e);
            }
        });
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (isAdShowing && event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
            Log.d(TAG, "🚫 Back key dispatch consumed and blocked during Ad playback.");
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (isAdShowing && keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            Log.d(TAG, "🚫 Back key down blocked during Ad playback.");
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        setupAutomaticWindowInsets();
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        setupAutomaticWindowInsets();
    }

    @Override
    public void setContentView(View view, ViewGroup.LayoutParams params) {
        super.setContentView(view, params);
        setupAutomaticWindowInsets();
    }

    protected void setupAutomaticWindowInsets() {
        try {
            View contentRoot = findViewById(android.R.id.content);
            if (contentRoot instanceof ViewGroup) {
                ViewGroup rootGroup = (ViewGroup) contentRoot;
                if (rootGroup.getChildCount() > 0) {
                    View firstChild = rootGroup.getChildAt(0);
                    if (firstChild instanceof ViewGroup) {
                        ViewGroup container = (ViewGroup) firstChild;
                        int childCount = container.getChildCount();
                        if (childCount > 0) {
                            View topChild = container.getChildAt(0);
                            View bottomChild = container.getChildAt(childCount - 1);
                            applyWindowInsets(topChild, bottomChild);
                        } else {
                            applyWindowInsets(firstChild, firstChild);
                        }
                    } else {
                        applyWindowInsets(firstChild, firstChild);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error setting automatic window insets", e);
        }
    }

    public void applyWindowInsets(final View topView, final View bottomView) {
        View contentRoot = findViewById(android.R.id.content);
        if (contentRoot == null) {
            contentRoot = getWindow().getDecorView();
        }

        if (topView != null) {
            ViewGroup.LayoutParams lp = topView.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                if (topView.getTag(R.id.tag_initial_margin_top) == null) {
                    topView.setTag(R.id.tag_initial_margin_top, ((ViewGroup.MarginLayoutParams) lp).topMargin);
                }
            } else {
                if (topView.getTag(R.id.tag_initial_padding_top) == null) {
                    topView.setTag(R.id.tag_initial_padding_top, topView.getPaddingTop());
                }
            }
        }
        if (bottomView != null) {
            ViewGroup.LayoutParams lp = bottomView.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                if (bottomView.getTag(R.id.tag_initial_margin_bottom) == null) {
                    bottomView.setTag(R.id.tag_initial_margin_bottom, ((ViewGroup.MarginLayoutParams) lp).bottomMargin);
                }
            } else {
                if (bottomView.getTag(R.id.tag_initial_padding_bottom) == null) {
                    bottomView.setTag(R.id.tag_initial_padding_bottom, bottomView.getPaddingBottom());
                }
            }
        }

        final View rootForInsets = contentRoot;

        ViewCompat.setOnApplyWindowInsetsListener(rootForInsets, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets displayCutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());

            int statusBarInset = Math.max(systemBars.top, displayCutout.top);
            if (statusBarInset <= 0) {
                statusBarInset = getStatusBarHeightFallback();
            }

            int navBarInset = Math.max(systemBars.bottom, ime.bottom);

            if (topView != null) {
                ViewGroup.LayoutParams lp = topView.getLayoutParams();
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                    Object initialTag = topView.getTag(R.id.tag_initial_margin_top);
                    int initialMarginTop = initialTag instanceof Integer ? (Integer) initialTag : 0;
                    mlp.topMargin = statusBarInset + initialMarginTop;
                    topView.setLayoutParams(mlp);
                } else {
                    Object initialTag = topView.getTag(R.id.tag_initial_padding_top);
                    int initialTopPadding = initialTag instanceof Integer ? (Integer) initialTag : 0;
                    topView.setPadding(
                        topView.getPaddingLeft(),
                        statusBarInset + initialTopPadding,
                        topView.getPaddingRight(),
                        topView.getPaddingBottom()
                    );
                }
            }

            if (bottomView != null) {
                ViewGroup.LayoutParams lp = bottomView.getLayoutParams();
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                    Object initialTag = bottomView.getTag(R.id.tag_initial_margin_bottom);
                    int initialMarginBottom = initialTag instanceof Integer ? (Integer) initialTag : 0;
                    mlp.bottomMargin = navBarInset + initialMarginBottom;
                    bottomView.setLayoutParams(mlp);
                } else {
                    Object initialTag = bottomView.getTag(R.id.tag_initial_padding_bottom);
                    int initialPaddingBottom = initialTag instanceof Integer ? (Integer) initialTag : 0;
                    bottomView.setPadding(
                        bottomView.getPaddingLeft(),
                        bottomView.getPaddingTop(),
                        bottomView.getPaddingRight(),
                        navBarInset + initialPaddingBottom
                    );
                }
            }
            return insets;
        });

        ViewCompat.requestApplyInsets(rootForInsets);
    }

    private int getStatusBarHeightFallback() {
        int result = 0;
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = getResources().getDimensionPixelSize(resourceId);
        }
        if (result <= 0) {
            result = dpToPx(38); // Safe fallback
        }
        return result;
    }

    public static boolean isAdShowing = false;

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
}
