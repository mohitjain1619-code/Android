package com.mohit.camverz;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.bumptech.glide.Glide;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mohit.camverz.api.ApiClient;
import com.mohit.camverz.api.ApiService;
import com.mohit.camverz.api.TokenManager;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;



import de.hdodenhof.circleimageview.CircleImageView;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ProfileActivity extends BaseActivity {

    private CircleImageView profileImageView;
    private EditText profileName, bio;
    private TextView profileDetails, userId, followersCount, followingCount, changeGenderText;
    private ImageView editNameIcon, editBioIcon, genderIcon, menuIcon;
    private RecyclerView postsRecyclerView;
    private SwipeRefreshLayout swipeRefreshLayout;
    private Button followButton, messageButton;
    private String friendshipStatus = "none";
    private String friendshipRequestId = null;
    private LinearLayout otherUserActionsLayout;
    private View mainContentLayout;
    private LinearLayout sexPreferenceLayout;
    private TextView tvSexPreference;

    private String visitedUserId;
    private String currentUserId;
    private User visitedUser;

    private final String[] avatars = {"av1", "av2", "av3", "av4", "av5", "av6", "av7", "av8", "av9", "av10", "av11", "av12", "av13", "av14", "av15"};
    private List<Post> postList;
    private PostAdapter postAdapter;
    private boolean isUpdating = false;
    private boolean isBlocked = false;
    private boolean isBlockedByOther = false;
    private boolean hasLoadedData = false;
    private boolean isFromRealMeet = false;
    
    private ApiService api;
    private TokenManager tokenManager;
    private String activePlanDetails = "";
    private LinearLayout subscriptionCardLayout;
    private TextView tvCardPlanName, tvCardPlanExpiry;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

        // Apply edge-to-edge window insets to prevent status bar / navigation bar overlap
        applyWindowInsets(findViewById(R.id.profile_header_layout), findViewById(R.id.floating_menu_container));
        
        api = ApiClient.getInstance(this).getApi();
        tokenManager = TokenManager.getInstance(this);

        isFromRealMeet = getIntent().getBooleanExtra("isFromRealMeet", false);
        if (isFromRealMeet) {
            View floatingMenu = findViewById(R.id.floating_menu_container);
            if (floatingMenu != null) {
                floatingMenu.setVisibility(View.GONE);
            }
            View statsContainer = findViewById(R.id.stats_section_container);
            if (statsContainer != null) {
                statsContainer.setVisibility(View.GONE);
            }
        }

        // Back button
        findViewById(R.id.back_button_container).setOnClickListener(v -> {
            if (getIntent().getBooleanExtra("from_onboarding", false) || isTaskRoot()) {
                Intent intent = new Intent(this, MainScreenActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            } else {
                finish();
            }
        });

        // Floating Menu Buttons
        findViewById(R.id.menu_home_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, MainScreenActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_explore_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, FeedActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_messages_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, InboxActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_profile_btn).setOnClickListener(v -> {});

        if (savedInstanceState != null) {
            isUpdating = savedInstanceState.getBoolean("isUpdating", false);
        }

        profileImageView = findViewById(R.id.profile_image);
        profileName = findViewById(R.id.profile_name);
        profileDetails = findViewById(R.id.profile_details);
        bio = findViewById(R.id.bio);
        userId = findViewById(R.id.user_id);
        editNameIcon = findViewById(R.id.edit_name_icon);
        editBioIcon = findViewById(R.id.edit_bio_icon);
        genderIcon = findViewById(R.id.gender_icon);
        changeGenderText = findViewById(R.id.change_gender_text);
        menuIcon = findViewById(R.id.menu_icon);
        postsRecyclerView = findViewById(R.id.posts_recycler_view);
        swipeRefreshLayout = findViewById(R.id.swipe_refresh_layout);
        followersCount = findViewById(R.id.followers_count);
        followingCount = findViewById(R.id.following_count);
        followButton = findViewById(R.id.follow_button);
        messageButton = findViewById(R.id.message_button);
        otherUserActionsLayout = findViewById(R.id.other_user_actions_layout);
        sexPreferenceLayout = findViewById(R.id.sex_preference_layout);
        tvSexPreference = findViewById(R.id.tv_sex_preference);
        subscriptionCardLayout = findViewById(R.id.subscription_card_layout);
        tvCardPlanName = findViewById(R.id.tv_card_plan_name);
        tvCardPlanExpiry = findViewById(R.id.tv_card_plan_expiry);
        if (subscriptionCardLayout != null) {
            subscriptionCardLayout.setOnClickListener(v -> {
                startActivity(new Intent(ProfileActivity.this, PricingActivity.class));
            });
        }

        ScrollView profileScrollView = findViewById(R.id.profileScrollView);
        if (bio != null && profileScrollView != null) {
            bio.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    profileScrollView.postDelayed(() -> {
                        int yScroll = Math.max(0, bio.getTop() - 100);
                        profileScrollView.smoothScrollTo(0, yScroll);
                    }, 200);
                }
            });
        }

        if (sexPreferenceLayout != null) {
            sexPreferenceLayout.setOnClickListener(v -> {
                if (isUpdating) return;

                // Once set, no change!
                if (!tokenManager.getSexPreference().isEmpty()) {
                    Toast.makeText(this, getString(R.string.sex_pref_cannot_be_changed), Toast.LENGTH_SHORT).show();
                    return;
                }

                // Female users must be verified
                String gender = tokenManager.getUserGender();
                boolean isVerified = tokenManager.isVerified();
                if ("female".equalsIgnoreCase(gender) && !isVerified) {
                    Toast.makeText(this, getString(R.string.verify_identity_before_pref), Toast.LENGTH_SHORT).show();
                    return;
                }

                PreferenceSelectionDialog dialog = new PreferenceSelectionDialog(this, preference -> {
                    if (tvSexPreference != null) tvSexPreference.setText(preference);
                    tokenManager.setSexPreference(preference);
                });
                dialog.show();
            });
        }
        
        Button verifyIdentityButton = findViewById(R.id.verify_identity_button);
        ImageView verificationBadge = findViewById(R.id.verification_badge);
        
        verifyIdentityButton.setOnClickListener(v -> {
            Intent intent = new Intent(this, VerificationInfoActivity.class);
            startActivityForResult(intent, 102);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });

        Button btnRetestOnboarding = findViewById(R.id.btn_retest_onboarding);
        if (btnRetestOnboarding != null) {
            btnRetestOnboarding.setOnClickListener(v -> showRetestOnboardingDialog());
        }

        profileName.setText("");
        bio.setText("");
        userId.setText("");
        profileDetails.setText("");
        followersCount.setText("-");
        followingCount.setText("-");

        if (swipeRefreshLayout.getChildCount() > 0) {
            mainContentLayout = swipeRefreshLayout.getChildAt(0);
            mainContentLayout.setVisibility(View.INVISIBLE);
        }

        if (tokenManager.isLoggedIn()) {
            currentUserId = tokenManager.getUserId();
            visitedUserId = getIntent().getStringExtra("userId");
            if (visitedUserId == null || visitedUserId.isEmpty()) {
                visitedUserId = currentUserId;
            }
        } else {
            Toast.makeText(this, getString(R.string.user_not_logged_in), Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Dynamically adjust bottom navigation selection depending on whether viewing own or another user's profile
        View profileCapsule = findViewById(R.id.profile_nav_capsule);
        ImageView profileIcon = findViewById(R.id.profile_nav_icon);
        View menuProfileBtn = findViewById(R.id.menu_profile_btn);

        if (!currentUserId.equals(visitedUserId)) {
            // Viewing another user's profile -> un-highlight the Profile tab
            if (profileCapsule != null) {
                profileCapsule.setVisibility(View.GONE);
            }
            if (profileIcon != null) {
                profileIcon.setImageTintList(android.content.res.ColorStateList.valueOf(getResources().getColor(R.color.nav_inactive_icon)));
            }
            if (menuProfileBtn != null) {
                menuProfileBtn.setOnClickListener(v -> {
                    Intent intent = new Intent(this, ProfileActivity.class);
                    intent.putExtra("userId", currentUserId);
                    startActivity(intent);
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                    finish();
                });
            }
        } else {
            // Viewing own profile -> highlight Profile tab
            if (profileCapsule != null) {
                profileCapsule.setVisibility(View.VISIBLE);
            }
            if (profileIcon != null) {
                profileIcon.setImageTintList(android.content.res.ColorStateList.valueOf(getResources().getColor(R.color.nav_active_icon)));
            }
            if (menuProfileBtn != null) {
                menuProfileBtn.setOnClickListener(v -> {});
            }
        }

        checkBlockStatusAndLoad();
        setupUI();
    }

    private void checkBlockStatusAndLoad() {
        if (currentUserId.equals(visitedUserId)) {
            if (!hasLoadedData) {
                hasLoadedData = true;
                loadData();
            }
            return;
        }

        api.getFriendStatus(visitedUserId).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        isBlocked = data.has("isBlocked") && data.get("isBlocked").getAsBoolean();
                        isBlockedByOther = data.has("isBlockedByOther") && data.get("isBlockedByOther").getAsBoolean();
                        
                        if (isBlocked) {
                            if (mainContentLayout != null) mainContentLayout.setVisibility(View.VISIBLE);
                            updateUIForBlockedUser();
                        } else if (isBlockedByOther) {
                            showBlockedByOtherDialog();
                        } else {
                            if (!hasLoadedData) {
                                hasLoadedData = true;
                                loadData();
                            }
                        }
                    }
                }
            }
            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showBlockedByOtherDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LayoutInflater inflater = getLayoutInflater();
        View dialogView = inflater.inflate(R.layout.dialog_user_blocked, null);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        dialog.setCancelable(false);

        Button btnOk = dialogView.findViewById(R.id.btn_ok);
        btnOk.setOnClickListener(v -> {
            dialog.dismiss();
            finish();
        });

        dialog.show();
    }

    private void updateUIForBlockedUser() {
        profileName.setText(getString(R.string.blocked_user_title));
        bio.setText("");
        profileDetails.setText("");
        userId.setText("");
        followersCount.setText("-");
        followingCount.setText("-");

        followButton.setVisibility(View.GONE);
        messageButton.setVisibility(View.GONE);
        otherUserActionsLayout.setVisibility(View.GONE);

        if (postList != null) {
            postList.clear();
            if (postAdapter != null) postAdapter.notifyDataSetChanged();
        }
        hasLoadedData = true;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("isUpdating", isUpdating);
    }

    private void setupUI() {
        menuIcon.setOnClickListener(v -> showPopupMenu(v));

        boolean isOwnProfile = currentUserId != null && visitedUserId != null && currentUserId.trim().equalsIgnoreCase(visitedUserId.trim());

        if (!isOwnProfile) {
            if (editNameIcon != null) editNameIcon.setVisibility(View.GONE);
            if (editBioIcon != null) editBioIcon.setVisibility(View.GONE);
            if (profileImageView != null) profileImageView.setClickable(false);
            if (otherUserActionsLayout != null) otherUserActionsLayout.setVisibility(View.VISIBLE);

            // Disable editing & hide editing hints on another person's profile
            if (profileName != null) {
                profileName.setEnabled(false);
                profileName.setFocusable(false);
                profileName.setClickable(false);
            }
            if (bio != null) {
                bio.setEnabled(false);
                bio.setFocusable(false);
                bio.setClickable(false);
                bio.setCursorVisible(false);
                bio.setHint("");
            }

            followButton.setOnClickListener(v -> followUser());
            messageButton.setOnClickListener(v -> {
                Intent intent = new Intent(ProfileActivity.this, ChatActivity.class);
                intent.putExtra("userId", visitedUserId);
                if (visitedUser != null) {
                    intent.putExtra("userName", visitedUser.getName());
                    intent.putExtra("userAvatar", visitedUser.getAvatar());
                    intent.putExtra("userPhotoUrl", visitedUser.getPhotoUrl());
                }
                startActivity(intent);
            });

        } else {
            if (editNameIcon != null) editNameIcon.setVisibility(View.VISIBLE);
            if (editBioIcon != null) editBioIcon.setVisibility(View.VISIBLE);
            if (otherUserActionsLayout != null) otherUserActionsLayout.setVisibility(View.GONE);
            if (profileName != null) profileName.setEnabled(false);
            if (bio != null) {
                bio.setEnabled(false);
                bio.setHint(R.string.write_your_bio_hint);
            }
        }

        swipeRefreshLayout.setOnRefreshListener(() -> {
            if (isBlocked || isBlockedByOther) {
                swipeRefreshLayout.setRefreshing(false);
            } else {
                loadData();
            }
        });

        editNameIcon.setOnClickListener(v -> {
            if (isUpdating) return;
            if (profileName.isEnabled()) {
                updateProfile("name", profileName.getText().toString());
            } else {
                profileName.setEnabled(true);
                profileName.requestFocus();
                editNameIcon.setImageResource(R.drawable.ic_save);
            }
        });

        editBioIcon.setOnClickListener(v -> {
            if (isUpdating) return;
            if (bio.isEnabled()) {
                updateProfile("bio", bio.getText().toString());
            } else {
                bio.setEnabled(true);
                bio.requestFocus();
                editBioIcon.setImageResource(R.drawable.ic_save);
            }
        });

        profileImageView.setOnClickListener(v -> {
            if (currentUserId.equals(visitedUserId)) {
                showAvatarDialog();
            }
        });

        genderIcon.setOnClickListener(v -> {
            if (currentUserId.equals(visitedUserId)) {
                showGenderChangeWarningDialog();
            }
        });

        changeGenderText.setOnClickListener(v -> {
            if (currentUserId.equals(visitedUserId)) {
                showGenderChangeWarningDialog();
            }
        });
    }

    private void showPopupMenu(View view) {
        PopupMenu popup = new PopupMenu(this, view);

        String blockedUsersStr = getString(R.string.blocked_users);
        String legalPrivacyStr = getString(R.string.legal_privacy);
        String deleteAccountStr = getString(R.string.delete_account);
        String unblockUserStr = getString(R.string.unblock_user);
        String blockUserStr = getString(R.string.block_user);
        String safetyFeedbackStr = "🛡️ Safety Feedback & Reporting";
        String reportUserSafetyStr = "🚨 Report User / Child Safety Concern";

        if (currentUserId.equals(visitedUserId)) {
            popup.getMenu().add(safetyFeedbackStr);
            popup.getMenu().add(blockedUsersStr);
            popup.getMenu().add(legalPrivacyStr);
            popup.getMenu().add(deleteAccountStr);
        } else {
            popup.getMenu().add(reportUserSafetyStr);
            if (isBlocked) {
                popup.getMenu().add(unblockUserStr);
            } else {
                popup.getMenu().add(blockUserStr);
            }
        }

        popup.setOnMenuItemClickListener(item -> {
            String title = item.getTitle().toString();
            if (title.equals(safetyFeedbackStr)) {
                SafetyFeedbackDialog.show(this, null, null);
            } else if (title.equals(reportUserSafetyStr)) {
                String targetName = profileName != null ? profileName.getText().toString() : "";
                SafetyFeedbackDialog.show(this, visitedUserId, targetName);
            } else if (title.equals(blockedUsersStr)) {
                startActivity(new Intent(this, BlockedUsersActivity.class));
            } else if (title.equals(legalPrivacyStr)) {
                startActivity(new Intent(this, LegalActivity.class));
            } else if (title.equals(blockUserStr)) {
                showBlockConfirmationDialog();
            } else if (title.equals(unblockUserStr)) {
                showUnblockConfirmationDialog();
            } else if (title.equals(deleteAccountStr)) {
                showDeleteAccountDialog();
            }
            return true;
        });

        popup.show();
    }

    private void showDeleteAccountDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_delete_account, null);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        EditText etConfirmDelete = dialogView.findViewById(R.id.et_confirm_delete);
        Button btnConfirmDelete = dialogView.findViewById(R.id.btn_confirm_delete);
        Button btnCancel = dialogView.findViewById(R.id.btn_cancel);

        etConfirmDelete.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s.toString().trim().equalsIgnoreCase("delete")) {
                    btnConfirmDelete.setEnabled(true);
                    btnConfirmDelete.setAlpha(1.0f);
                } else {
                    btnConfirmDelete.setEnabled(false);
                    btnConfirmDelete.setAlpha(0.5f);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirmDelete.setOnClickListener(v -> {
            dialog.dismiss();
            deleteAccount();
        });

        dialog.show();
    }

    private void deleteAccount() {
        setUpdatingState(true);
        api.deleteAccount().enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        Toast.makeText(ProfileActivity.this, getString(R.string.account_deleted_toast), Toast.LENGTH_SHORT).show();
                        
                        // Sign out of Google to ensure account picker shows next time
                        GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                                .requestIdToken(getString(R.string.default_web_client_id))
                                .requestEmail()
                                .build();
                        GoogleSignInClient googleSignInClient = GoogleSignIn.getClient(ProfileActivity.this, gso);
                        googleSignInClient.signOut();
                        
                        tokenManager.clearToken();
                        
                        Intent intent = new Intent(ProfileActivity.this, LoginActivity.class);
                        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(intent);
                        finish();
                        return;
                    }
                }
                setUpdatingState(false);
                Toast.makeText(ProfileActivity.this, getString(R.string.failed_delete_account), Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                setUpdatingState(false);
                Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showBlockConfirmationDialog() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.block_user_title))
                .setMessage(getString(R.string.block_user_confirm))
                .setPositiveButton(getString(R.string.block_user), (dialog, which) -> blockUser())
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void showUnblockConfirmationDialog() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.unblock_user_title))
                .setMessage(getString(R.string.unblock_user_confirm))
                .setPositiveButton(getString(R.string.unblock), (dialog, which) -> unblockUser())
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void blockUser() {
        setUpdatingState(true);
        api.blockUser(visitedUserId).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                setUpdatingState(false);
                if (response.isSuccessful()) {
                    Toast.makeText(ProfileActivity.this, getString(R.string.user_blocked_toast), Toast.LENGTH_SHORT).show();
                    isBlocked = true;
                    updateUIForBlockedUser();
                } else {
                    Toast.makeText(ProfileActivity.this, getString(R.string.failed_block_user), Toast.LENGTH_SHORT).show();
                }
            }
            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                setUpdatingState(false);
                Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void unblockUser() {
        setUpdatingState(true);
        api.unblockUser(visitedUserId).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                setUpdatingState(false);
                if (response.isSuccessful()) {
                    Toast.makeText(ProfileActivity.this, getString(R.string.user_unblocked_toast), Toast.LENGTH_SHORT).show();
                    isBlocked = false;
                    loadData(); 
                    followButton.setVisibility(View.VISIBLE);
                    messageButton.setVisibility(View.VISIBLE);
                    otherUserActionsLayout.setVisibility(View.VISIBLE);
                } else {
                    Toast.makeText(ProfileActivity.this, getString(R.string.failed_unblock_user), Toast.LENGTH_SHORT).show();
                }
            }
            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                setUpdatingState(false);
                Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void followUser() {
        if (visitedUserId == null) return;
        setUpdatingState(true);

        if ("none".equals(friendshipStatus)) {
            // Send request
            Map<String, String> body = new HashMap<>();
            body.put("targetUserId", visitedUserId);
            api.sendFriendRequest(body).enqueue(new Callback<JsonObject>() {
                @Override
                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                    setUpdatingState(false);
                    if (response.isSuccessful()) {
                        Toast.makeText(ProfileActivity.this, getString(R.string.request_sent_toast), Toast.LENGTH_SHORT).show();
                        loadData();
                    } else {
                        Toast.makeText(ProfileActivity.this, getString(R.string.failed_send_request), Toast.LENGTH_SHORT).show();
                    }
                }
                @Override
                public void onFailure(Call<JsonObject> call, Throwable t) {
                    setUpdatingState(false);
                    Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
                }
            });
        } else if ("received".equals(friendshipStatus)) {
            // Accept request
            if (friendshipRequestId == null) {
                setUpdatingState(false);
                return;
            }
            api.acceptFriendRequest(friendshipRequestId).enqueue(new Callback<JsonObject>() {
                @Override
                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                    setUpdatingState(false);
                    if (response.isSuccessful()) {
                        Toast.makeText(ProfileActivity.this, getString(R.string.request_accepted_toast), Toast.LENGTH_SHORT).show();
                        loadData();
                    } else {
                        Toast.makeText(ProfileActivity.this, getString(R.string.failed_accept_request), Toast.LENGTH_SHORT).show();
                    }
                }
                @Override
                public void onFailure(Call<JsonObject> call, Throwable t) {
                    setUpdatingState(false);
                    Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
                }
            });
        } else if ("sent".equals(friendshipStatus) || "friends".equals(friendshipStatus)) {
            // Cancel request or Unfriend
            new AlertDialog.Builder(this)
                .setTitle("friends".equals(friendshipStatus) ? getString(R.string.unfriend_user_title) : getString(R.string.cancel_request_title))
                .setMessage("friends".equals(friendshipStatus) ? getString(R.string.unfriend_user_confirm) : getString(R.string.cancel_request_confirm))
                .setPositiveButton(getString(R.string.yes), (dialog, which) -> {
                    api.deleteFriendRequest(visitedUserId).enqueue(new Callback<JsonObject>() {
                        @Override
                        public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                            setUpdatingState(false);
                            if (response.isSuccessful()) {
                                Toast.makeText(ProfileActivity.this, getString(R.string.action_completed_toast), Toast.LENGTH_SHORT).show();
                                loadData();
                            } else {
                                Toast.makeText(ProfileActivity.this, getString(R.string.failed_action_toast), Toast.LENGTH_SHORT).show();
                            }
                        }
                        @Override
                        public void onFailure(Call<JsonObject> call, Throwable t) {
                            setUpdatingState(false);
                            Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton(getString(R.string.no), (dialog, which) -> setUpdatingState(false))
                .show();
        }
    }

    private void toggleFollowUser() {
        if (visitedUserId == null || visitedUser == null) return;
        setUpdatingState(true);

        if (visitedUser.isFollowedByMe()) {
            api.unfollowUser(visitedUserId).enqueue(new Callback<JsonObject>() {
                @Override
                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                    setUpdatingState(false);
                    if (response.isSuccessful()) {
                        Toast.makeText(ProfileActivity.this, getString(R.string.unfollowed_toast), Toast.LENGTH_SHORT).show();
                        loadData();
                    } else {
                        Toast.makeText(ProfileActivity.this, getString(R.string.failed_unfollow), Toast.LENGTH_SHORT).show();
                    }
                }
                @Override
                public void onFailure(Call<JsonObject> call, Throwable t) {
                    setUpdatingState(false);
                    Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            api.followUser(visitedUserId).enqueue(new Callback<JsonObject>() {
                @Override
                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                    setUpdatingState(false);
                    if (response.isSuccessful()) {
                        Toast.makeText(ProfileActivity.this, getString(R.string.following_toast), Toast.LENGTH_SHORT).show();
                        loadData();
                    } else {
                        Toast.makeText(ProfileActivity.this, getString(R.string.failed_follow), Toast.LENGTH_SHORT).show();
                    }
                }
                @Override
                public void onFailure(Call<JsonObject> call, Throwable t) {
                    setUpdatingState(false);
                    Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    private void updateProfileUI() {
        if (isBlocked || isBlockedByOther) return;

        boolean isOwnProfile = currentUserId != null && visitedUserId != null && currentUserId.trim().equalsIgnoreCase(visitedUserId.trim());

        String name = visitedUser.getName();
        if (isOwnProfile && tokenManager.hasActivePlan()) {
            name = "👑 " + name;
        }
        profileName.setText(name);

        String userBio = visitedUser.getBio();
        if (isOwnProfile) {
            bio.setText(userBio);
            if (editNameIcon != null) editNameIcon.setVisibility(View.VISIBLE);
            if (editBioIcon != null) editBioIcon.setVisibility(View.VISIBLE);
        } else {
            if (editNameIcon != null) editNameIcon.setVisibility(View.GONE);
            if (editBioIcon != null) editBioIcon.setVisibility(View.GONE);
            if (profileName != null) {
                profileName.setEnabled(false);
                profileName.setFocusable(false);
                profileName.setClickable(false);
            }
            if (bio != null) {
                bio.setEnabled(false);
                bio.setFocusable(false);
                bio.setClickable(false);
                bio.setCursorVisible(false);
                bio.setHint("");
                bio.setText(userBio != null ? userBio : "");
            }
        }
        int userAge = getAge(visitedUser.getDob());
        String userCity = (visitedUser.getCity() != null && !visitedUser.getCity().trim().isEmpty() && !"null".equalsIgnoreCase(visitedUser.getCity())) ? visitedUser.getCity().trim() : "";
        if (userAge > 0 && !userCity.isEmpty()) {
            profileDetails.setText(String.format("%d, %s", userAge, userCity));
            profileDetails.setVisibility(View.VISIBLE);
        } else if (userAge > 0) {
            profileDetails.setText(String.valueOf(userAge));
            profileDetails.setVisibility(View.VISIBLE);
        } else if (!userCity.isEmpty()) {
            profileDetails.setText(userCity);
            profileDetails.setVisibility(View.VISIBLE);
        } else {
            profileDetails.setText("");
            profileDetails.setVisibility(View.GONE);
        }
        
        followersCount.setText(String.valueOf(visitedUser.getFollowersCount()));
        followingCount.setText(String.valueOf(visitedUser.getFollowingCount()));

        String customId = visitedUser.getCustomId();
        String idText = "ID: " + ((customId == null || customId.isEmpty()) ? (currentUserId.equals(visitedUserId) ? currentUserId.substring(0, 8) : "N/A") : customId);
        if (currentUserId.equals(visitedUserId) && visitedUser.getEmail() != null && !visitedUser.getEmail().isEmpty()) {
            userId.setText(idText + "\n" + visitedUser.getEmail() + activePlanDetails);
        } else {
            userId.setText(idText);
        }

        if (!currentUserId.equals(visitedUserId)) {
            if ("friends".equalsIgnoreCase(friendshipStatus)) {
                followButton.setText(getString(R.string.friends));
                followButton.setBackgroundResource(R.drawable.bg_following_button);
            } else if ("sent".equalsIgnoreCase(friendshipStatus)) {
                followButton.setText(getString(R.string.requested));
                followButton.setBackgroundResource(R.drawable.bg_following_button);
            } else if ("received".equalsIgnoreCase(friendshipStatus)) {
                followButton.setText(getString(R.string.accept_request));
                followButton.setBackgroundResource(R.drawable.bg_btn_primary_gradient);
            } else {
                followButton.setText(getString(R.string.add_friend));
                followButton.setBackgroundResource(R.drawable.bg_btn_primary_gradient);
            }
        }

        if ("male".equalsIgnoreCase(visitedUser.getGender())) {
            genderIcon.setImageResource(R.drawable.ic_male_blue);
            genderIcon.setVisibility(View.VISIBLE);
        } else if ("female".equalsIgnoreCase(visitedUser.getGender())) {
            genderIcon.setImageResource(R.drawable.ic_female_symbol_pink);
            genderIcon.setVisibility(View.VISIBLE);
        } else {
            genderIcon.setVisibility(View.GONE);
        }

        if (currentUserId.equals(visitedUserId)) {
            changeGenderText.setVisibility(View.VISIBLE);
        } else {
            changeGenderText.setVisibility(View.GONE);
        }

        ImageView verificationBadge = findViewById(R.id.verification_badge);
        Button verifyIdentityButton = findViewById(R.id.verify_identity_button);
        
        if (visitedUser.isVerified() || "male".equalsIgnoreCase(visitedUser.getGender())) {
            verificationBadge.setVisibility(View.VISIBLE);
            verifyIdentityButton.setVisibility(View.GONE);
        } else {
            verificationBadge.setVisibility(View.GONE);
            if (currentUserId.equals(visitedUserId)) {
                verifyIdentityButton.setVisibility(View.VISIBLE);
            } else {
                verifyIdentityButton.setVisibility(View.GONE);
            }
        }

        // Exclusive Admin Onboarding Retest option for Mohit's accounts
        Button btnRetestOnboarding = findViewById(R.id.btn_retest_onboarding);
        if (btnRetestOnboarding != null) {
            String myEmail = tokenManager.getUserEmail();
            boolean isMohitAdmin = myEmail != null && (
                    myEmail.trim().equalsIgnoreCase("mohitjain1619@gmail.com") ||
                    myEmail.trim().equalsIgnoreCase("mohitjain8120@gmail.com") ||
                    myEmail.trim().equalsIgnoreCase("mohitj8120@gmail.com") ||
                    myEmail.trim().equalsIgnoreCase("jainmohit8120@gmail.com")
            );
            if (currentUserId.equals(visitedUserId) && isMohitAdmin) {
                btnRetestOnboarding.setVisibility(View.VISIBLE);
            } else {
                btnRetestOnboarding.setVisibility(View.GONE);
            }
        }

        if (visitedUser != null) {
            AvatarHelper.loadAvatar(this, visitedUser.getPhotoUrl(), visitedUser.getAvatar(), visitedUser.getName(), profileImageView);
        } else {
            AvatarHelper.loadAvatar(this, null, visitedUser != null ? visitedUser.getAvatar() : null, null, profileImageView);
        }

        if (currentUserId.equals(visitedUserId) && tokenManager.hasActivePlan()) {
            profileImageView.setBorderColor(Color.parseColor("#FFD700")); // Gold border for Premium users
        } else {
            profileImageView.setBorderColor(Color.parseColor("#00FFFF")); // Cyan border for standard users
        }

        if (sexPreferenceLayout != null && tvSexPreference != null) {
            if (currentUserId.equals(visitedUserId)) {
                // Female users must be verified to see/interact with sex preference
                String gender = tokenManager.getUserGender();
                boolean isVerified = tokenManager.isVerified();
                if ("female".equalsIgnoreCase(gender) && !isVerified) {
                    sexPreferenceLayout.setVisibility(View.GONE);
                } else {
                    sexPreferenceLayout.setVisibility(View.VISIBLE);
                    tvSexPreference.setText(visitedUser.getSexPreference());
                }
            } else {
                sexPreferenceLayout.setVisibility(View.GONE);
            }
        }
    }

    private void loadUserPosts() {
        if (isBlocked || isBlockedByOther) return;

        if (postAdapter == null) {
            postList = new ArrayList<>();
            postsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
            postAdapter = new PostAdapter(this, postList);
            postsRecyclerView.setAdapter(postAdapter);
        }

        setLoadingState(true);
        api.getPosts(null, visitedUserId, 50, 0).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                setLoadingState(false);
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        postList.clear();
                        if (data.has("posts")) {
                            JsonArray postsArray = data.getAsJsonArray("posts");
                            for (JsonElement element : postsArray) {
                                JsonObject postObj = element.getAsJsonObject();
                                Post post = new Post();
                                post.setId(postObj.has("id") ? postObj.get("id").getAsString() : "");
                                post.setText(postObj.has("text") ? postObj.get("text").getAsString() : "");
                                post.setCategory(postObj.has("category") ? postObj.get("category").getAsString() : "");
                                post.setUserId(postObj.has("userId") ? postObj.get("userId").getAsString() : "");
                                post.setUsername(postObj.has("username") ? postObj.get("username").getAsString() : "");
                                post.setUserAvatar(postObj.has("userAvatar") ? postObj.get("userAvatar").getAsString() : "");
                                post.setLikeCount(postObj.has("likeCount") ? postObj.get("likeCount").getAsInt() : 0);
                                post.setCommentCount(postObj.has("commentCount") ? postObj.get("commentCount").getAsInt() : 0);
                                post.setLikedByMe(postObj.has("likedByMe") && postObj.get("likedByMe").getAsBoolean());
                                post.setCreatedAt(postObj.has("createdAt") ? postObj.get("createdAt").getAsString() : "");
                                post.setVerified(postObj.has("verified") && postObj.get("verified").getAsBoolean());
                                post.setGender(postObj.has("gender") && !postObj.get("gender").isJsonNull() ? postObj.get("gender").getAsString() : "male");
                                post.setSexPreference(postObj.has("sexPreference") && !postObj.get("sexPreference").isJsonNull() ? postObj.get("sexPreference").getAsString() : "Straight");
                                
                                postList.add(post);
                            }
                        }
                        postAdapter.notifyDataSetChanged();
                    }
                }
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                setLoadingState(false);
            }
        });
    }

    private int getAge(String dob) {
        if (dob == null || dob.isEmpty()) return 0;
        String[] parts = dob.split("/");
        if (parts.length != 3) return 0;
        int day = Integer.parseInt(parts[0]);
        int month = Integer.parseInt(parts[1]);
        int year = Integer.parseInt(parts[2]);
        Calendar dobCal = Calendar.getInstance();
        dobCal.set(year, month, day);
        Calendar today = Calendar.getInstance();
        int age = today.get(Calendar.YEAR) - dobCal.get(Calendar.YEAR);
        if (today.get(Calendar.DAY_OF_YEAR) < dobCal.get(Calendar.DAY_OF_YEAR)) {
            age--;
        }
        return age;
    }

    private void updateProfile(String field, String value) {
        setUpdatingState(true);
        Map<String, Object> updates = new HashMap<>();
        updates.put(field, value);

        api.updateMe(updates).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        Toast.makeText(ProfileActivity.this, getString(R.string.profile_updated_toast), Toast.LENGTH_SHORT).show();
                        if ("avatar".equals(field)) {
                            if (visitedUser != null) {
                                visitedUser.setAvatar(value);
                            }
                            AvatarHelper.loadAvatar(ProfileActivity.this, null, value, visitedUser != null ? visitedUser.getName() : tokenManager.getUserName(), profileImageView);
                            
                            // Save updated avatar in TokenManager
                            String currentGender = visitedUser != null ? visitedUser.getGender() : tokenManager.getUserGender();
                            tokenManager.saveUser(
                                tokenManager.getUserId(),
                                tokenManager.getUserName(),
                                tokenManager.getUserEmail(),
                                currentGender,
                                value,
                                "male".equalsIgnoreCase(currentGender)
                            );
                            if (postList != null && postAdapter != null) {
                                for (Post p : postList) {
                                    if (tokenManager.getUserId().equals(p.getUserId())) {
                                        p.setUserAvatar(value);
                                        p.setUserPhotoUrl(value);
                                    }
                                }
                                postAdapter.notifyDataSetChanged();
                            }
                            ProfileUpdateManager.broadcastProfileUpdate(ProfileActivity.this, tokenManager.getUserId(), tokenManager.getUserName(), value);
                        } else if ("name".equals(field)) {
                            // Save updated name in TokenManager
                            String currentGender = visitedUser != null ? visitedUser.getGender() : tokenManager.getUserGender();
                            String currentAvatar = visitedUser != null ? visitedUser.getAvatar() : tokenManager.getUserAvatar();
                            tokenManager.saveUser(
                                tokenManager.getUserId(),
                                value,
                                tokenManager.getUserEmail(),
                                currentGender,
                                currentAvatar,
                                "male".equalsIgnoreCase(currentGender)
                            );
                            ProfileUpdateManager.broadcastProfileUpdate(ProfileActivity.this, tokenManager.getUserId(), value, currentAvatar);
                        }
                        setUpdatingState(false);
                        return;
                    }
                }
                Toast.makeText(ProfileActivity.this, getString(R.string.failed_update_profile), Toast.LENGTH_SHORT).show();
                setUpdatingState(false);
                loadData();
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
                setUpdatingState(false);
                loadData(); 
            }
        });
    }

    private void setLoadingState(boolean isLoading) {
        if (swipeRefreshLayout != null) {
            swipeRefreshLayout.setRefreshing(isLoading);
        }
    }

    private void setUpdatingState(boolean updating) {
        isUpdating = updating;
        setLoadingState(updating);
        if (swipeRefreshLayout != null) {
            swipeRefreshLayout.setEnabled(!updating);
        }

        if (editNameIcon != null) editNameIcon.setEnabled(!updating);
        if (editBioIcon != null) editBioIcon.setEnabled(!updating);
        if (profileImageView != null) profileImageView.setClickable(!updating);

        if (profileName != null) profileName.setEnabled(false);
        if (bio != null) bio.setEnabled(false);

        if (!updating) {
            if (editNameIcon != null) editNameIcon.setImageResource(R.drawable.ic_edit);
            if (editBioIcon != null) editBioIcon.setImageResource(R.drawable.ic_edit);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isBlocked && !isBlockedByOther) {
            loadUserPosts();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 102 && resultCode == RESULT_OK) {
            if (visitedUser != null) {
                loadData(); 
            }
        }
    }

    private void loadData() {
        if (isBlocked || isBlockedByOther) return;

        setLoadingState(true);
        
        Call<JsonObject> userCall = currentUserId.equals(visitedUserId) ? api.getMe() : api.getUser(visitedUserId);
        
        userCall.enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                setLoadingState(false);
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean() && data.has("user")) {
                        JsonObject userObj = data.getAsJsonObject("user");
                        
                        visitedUser = new User();
                        visitedUser.setUid(userObj.has("id") ? userObj.get("id").getAsString() : "");
                        visitedUser.setName(userObj.has("name") ? userObj.get("name").getAsString() : "");
                        visitedUser.setBio(userObj.has("bio") && !userObj.get("bio").isJsonNull() ? userObj.get("bio").getAsString() : "");
                        visitedUser.setAvatar(userObj.has("avatar") ? userObj.get("avatar").getAsString() : "");
                        visitedUser.setGender(userObj.has("gender") ? userObj.get("gender").getAsString() : "");
                        
                        // If coming from gender detection override
                        String genderOverride = getIntent().getStringExtra("gender_override");
                        if ("male".equalsIgnoreCase(genderOverride)) {
                            visitedUser.setGender("male");
                            visitedUser.setVerified(true);
                        }

                        visitedUser.setCity(userObj.has("city") && !userObj.get("city").isJsonNull() ? userObj.get("city").getAsString() : "");
                        visitedUser.setDob(userObj.has("dob") && !userObj.get("dob").isJsonNull() ? userObj.get("dob").getAsString() : "");
                        visitedUser.setCustomId(userObj.has("customId") && !userObj.get("customId").isJsonNull() ? userObj.get("customId").getAsString() : "");
                        visitedUser.setVerified(userObj.has("verified") && userObj.get("verified").getAsBoolean());
                        if ("male".equalsIgnoreCase(visitedUser.getGender())) {
                            visitedUser.setVerified(true);
                        }
                        visitedUser.setSexPreference(userObj.has("sexPreference") && !userObj.get("sexPreference").isJsonNull() ? userObj.get("sexPreference").getAsString() : "Straight");

                        if (currentUserId.equals(visitedUserId)) {
                            tokenManager.setSexPreference(visitedUser.getSexPreference());
                            tokenManager.saveUser(
                                    currentUserId,
                                    visitedUser.getName(),
                                    tokenManager.getUserEmail(),
                                    visitedUser.getGender(),
                                    visitedUser.getAvatar(),
                                    visitedUser.isVerified() || "male".equalsIgnoreCase(visitedUser.getGender())
                            );

                            // Parse active plan details
                            String planName = userObj.has("planName") && !userObj.get("planName").isJsonNull()
                                    ? userObj.get("planName").getAsString() : "";

                            // Check expiry
                            boolean planNotExpired = false;
                            String planExpiryText = "";
                            if (userObj.has("planExpiresAt") && !userObj.get("planExpiresAt").isJsonNull()) {
                                try {
                                    String expiresAtStr = userObj.get("planExpiresAt").getAsString();
                                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
                                    sdf.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                                    java.util.Date expiresAt = sdf.parse(expiresAtStr);
                                    if (expiresAt != null) {
                                        if (expiresAt.after(new java.util.Date())) {
                                            planNotExpired = true;
                                            java.text.SimpleDateFormat localFormat = new java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault());
                                            planExpiryText = getString(R.string.expires_prefix, localFormat.format(expiresAt));
                                        }
                                    }
                                } catch (Exception e) {
                                    android.util.Log.w("ProfileActivity", "Error formatting expiry: " + e.getMessage());
                                }
                            }

                            boolean hasActivePlan = !planName.isEmpty() && !planName.equalsIgnoreCase("free") && planNotExpired;
                            if (hasActivePlan) {
                                activePlanDetails = getString(R.string.active_plan_prefix, planName) + planExpiryText;
                                tokenManager.savePlanName(planName);
                                tokenManager.saveHasActivePlan(true);
                                boolean planIsAdFree = userObj.has("planIsAdFree") && userObj.get("planIsAdFree").getAsBoolean();
                                tokenManager.savePlanIsAdFree(planIsAdFree);

                                // Update subscription card view
                                if (subscriptionCardLayout != null && tvCardPlanName != null && tvCardPlanExpiry != null) {
                                    subscriptionCardLayout.setVisibility(View.VISIBLE);
                                    tvCardPlanName.setText(planName);

                                    // Parse exact expiry time in ms
                                    try {
                                        String expiresAtStr = userObj.get("planExpiresAt").getAsString();
                                        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
                                        sdf.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                                        java.util.Date expiresAt = sdf.parse(expiresAtStr);
                                        if (expiresAt != null) {
                                            tvCardPlanExpiry.setText(getRemainingTimeText(expiresAt.getTime()));
                                        }
                                    } catch (Exception e) {}
                                }
                            } else {
                                activePlanDetails = getString(R.string.active_plan_prefix, getString(R.string.free_member));
                                tokenManager.savePlanName("");
                                tokenManager.saveHasActivePlan(false);
                                tokenManager.savePlanIsAdFree(false);

                                if (subscriptionCardLayout != null && tvCardPlanName != null && tvCardPlanExpiry != null) {
                                    subscriptionCardLayout.setVisibility(View.VISIBLE);
                                    tvCardPlanName.setText("👑 Camverz VIP Club");
                                    tvCardPlanExpiry.setText("100% Ad-Free Video Calls & Community Pass • Tap to Join");
                                }
                            }
                        } else {
                            activePlanDetails = "";
                            if (subscriptionCardLayout != null) {
                                subscriptionCardLayout.setVisibility(View.GONE);
                            }
                        }

                        // Set follower/following stats logic provided by backend
                        int followers = parseStatsCount(data, userObj, "followersCount", "followers_count", "followers", "friendsCount", "friends", "friends_count");
                        int following = parseStatsCount(data, userObj, "followingCount", "following_count", "following", "friendsCount", "friends", "friends_count");
                        visitedUser.setFollowersCount(followers);
                        visitedUser.setFollowingCount(following);
                        visitedUser.setFollowedByMe(userObj.has("isFollowedByMe") && userObj.get("isFollowedByMe").getAsBoolean());
                        
                        friendshipStatus = userObj.has("friendshipStatus") ? userObj.get("friendshipStatus").getAsString() : "none";
                        friendshipRequestId = userObj.has("friendshipRequestId") && !userObj.get("friendshipRequestId").isJsonNull() ? userObj.get("friendshipRequestId").getAsString() : null;
                        
                        if (mainContentLayout != null) mainContentLayout.setVisibility(View.VISIBLE);
                        updateProfileUI();
                        return;
                    }
                }
                showUserDeletedDialog();
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                setLoadingState(false);
                Toast.makeText(ProfileActivity.this, getString(R.string.failed_load_profile), Toast.LENGTH_SHORT).show();
            }
        });
        
        loadUserPosts();
    }

    private int parseStatsCount(JsonObject data, JsonObject userObj, String... keys) {
        for (JsonObject obj : new JsonObject[]{userObj, data}) {
            if (obj == null) continue;
            for (String key : keys) {
                if (obj.has(key) && !obj.get(key).isJsonNull()) {
                    com.google.gson.JsonElement el = obj.get(key);
                    if (el.isJsonPrimitive()) {
                        try {
                            return el.getAsInt();
                        } catch (Exception ignored) {}
                    } else if (el.isJsonArray()) {
                        return el.getAsJsonArray().size();
                    }
                }
            }
        }
        return 0;
    }

    private void showAvatarDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_avatar_selection, null);
        builder.setView(view);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        RecyclerView recyclerView = view.findViewById(R.id.avatar_recycler_view);
        recyclerView.setLayoutManager(new GridLayoutManager(this, 3));

        // Filter avatars strictly by user gender
        String userGender = visitedUser != null && visitedUser.getGender() != null ? visitedUser.getGender() : tokenManager.getUserGender();
        String[] displayAvatars;
        if ("female".equalsIgnoreCase(userGender)) {
            displayAvatars = new String[]{"av3", "av4", "av5", "av10", "av11", "av12", "av13"};
        } else if ("male".equalsIgnoreCase(userGender)) {
            displayAvatars = new String[]{"av2", "av6", "av7", "av9", "av14", "av15"};
        } else {
            displayAvatars = avatars;
        }

        AvatarSelectionAdapter adapter = new AvatarSelectionAdapter(this, displayAvatars, avatarName -> {
            updateProfile("avatar", avatarName);
            dialog.dismiss();
        });
        recyclerView.setAdapter(adapter);

        Button btnCancel = view.findViewById(R.id.btn_cancel);
        btnCancel.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void showGenderChangeWarningDialog() {
        if (visitedUser == null) return;
        
        final String currentGender = visitedUser.getGender();
        final String newGenderLabel = "male".equalsIgnoreCase(currentGender) ? getString(R.string.gender_female) : getString(R.string.gender_male);
        final String newGenderCode = "male".equalsIgnoreCase(currentGender) ? "female" : "male";
        
        String warningMsg = "male".equalsIgnoreCase(currentGender)
            ? getString(R.string.gender_warning_female)
            : getString(R.string.gender_warning_male);
            
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(getString(R.string.change_gender_title, newGenderLabel))
                .setMessage(getString(R.string.change_gender_confirm, warningMsg))
                .setPositiveButton(getString(R.string.yes_change), (dialog, which) -> {
                    dialog.dismiss();
                    performGenderChange(newGenderCode);
                })
                .setNegativeButton(getString(R.string.cancel), (dialog, which) -> dialog.dismiss())
                .show();
    }

    private void performGenderChange(String newGender) {
        setUpdatingState(true);
        Map<String, Object> updates = new HashMap<>();
        updates.put("gender", newGender);
        updates.put("verified", "male".equalsIgnoreCase(newGender)); // Auto-verify male, unverify female
        updates.put("verificationStatus", "male".equalsIgnoreCase(newGender) ? "approved" : "none");

        api.updateMe(updates).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null && response.body().get("ok").getAsBoolean()) {
                    String genderLabel = "female".equalsIgnoreCase(newGender) ? getString(R.string.gender_female) : getString(R.string.gender_male);
                    Toast.makeText(ProfileActivity.this, getString(R.string.gender_updated_toast, genderLabel), Toast.LENGTH_SHORT).show();
                    
                    // Update TokenManager local cache
                    String userId = tokenManager.getUserId();
                    String name = tokenManager.getUserName();
                    String email = tokenManager.getUserEmail();
                    String avatar = tokenManager.getUserAvatar();
                    tokenManager.saveUser(userId, name, email, newGender, avatar, "male".equalsIgnoreCase(newGender));
                    
                    setUpdatingState(false);
                    loadData(); // Reload profile details
                } else {
                    Toast.makeText(ProfileActivity.this, getString(R.string.failed_change_gender), Toast.LENGTH_SHORT).show();
                    setUpdatingState(false);
                }
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Toast.makeText(ProfileActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
                setUpdatingState(false);
            }
        });
    }

    private void showUserDeletedDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(getString(R.string.user_not_found_title))
                .setMessage(getString(R.string.user_not_found_msg))
                .setCancelable(false)
                .setPositiveButton(getString(R.string.ok), (dialog, which) -> {
                    dialog.dismiss();
                    finish();
                });
        builder.show();
    }


    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }



    private String getRemainingTimeText(long expiryMs) {
        long diffMs = expiryMs - System.currentTimeMillis();
        if (diffMs <= 0) return getString(R.string.remaining_expired);

        long diffSec = diffMs / 1000;
        long diffMin = diffSec / 60;
        long diffHour = diffMin / 60;
        long diffDay = diffHour / 24;

        if (diffDay > 0) {
            long remainingHours = diffHour % 24;
            return getString(R.string.remaining_days_hours, diffDay, remainingHours);
        } else if (diffHour > 0) {
            long remainingMin = diffMin % 60;
            return getString(R.string.remaining_hours_mins, diffHour, remainingMin);
        } else {
            return getString(R.string.remaining_mins, diffMin);
        }
    }

    private void showRetestOnboardingDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("🛠️ Retest Onboarding Flow")
                .setMessage("Reset onboarding status and start Onboarding screen from the beginning?")
                .setPositiveButton("Start Fresh", (dialog, which) -> {
                    tokenManager.setOnboardingComplete(false);
                    // Also clear backend city/country/dob so it's 100% fresh
                    try {
                        java.util.Map<String, Object> resetMap = new java.util.HashMap<>();
                        resetMap.put("city", "");
                        resetMap.put("country", "");
                        resetMap.put("dob", "");
                        api.updateMe(resetMap).enqueue(new retrofit2.Callback<com.google.gson.JsonObject>() {
                            @Override
                            public void onResponse(retrofit2.Call<com.google.gson.JsonObject> call, retrofit2.Response<com.google.gson.JsonObject> response) {}
                            @Override
                            public void onFailure(retrofit2.Call<com.google.gson.JsonObject> call, Throwable t) {}
                        });
                    } catch (Exception ignored) {}

                    Intent intent = new Intent(ProfileActivity.this, OnboardingActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                })
                .setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss())
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }
}
