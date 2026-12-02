package com.mohit.camverz;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

/**
 * Production-Grade Notification Channels Manager for Camverz.
 * Ensures full compliance with Android 8.0+ (API 26+) and Android 13+ (API 33+) notification policies.
 */
public class NotificationHelper {
    private static final String TAG = "NotificationHelper";

    public static final String CHANNEL_CALLS = "camverz_calls_v2";
    public static final String CHANNEL_CHATS = "camverz_chats";
    public static final String CHANNEL_SOCIAL = "camverz_social";
    public static final String CHANNEL_MARKETING = "camverz_marketing";

    public static final int INCOMING_CALL_NOTIFICATION_ID = 8888;

    public static void createNotificationChannels(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;

        try {
            // Delete legacy channel so Android re-registers the new loud ringtone channel without caching old low volume
            try {
                manager.deleteNotificationChannel("camverz_calls");
            } catch (Exception ignored) {}

            // 1. URGENT CALL CHANNEL (Max Importance, Ringtone Sound, Heads-up)
            NotificationChannel callChannel = new NotificationChannel(
                    CHANNEL_CALLS,
                    "Incoming Calls",
                    NotificationManager.IMPORTANCE_HIGH
            );
            callChannel.setDescription("High-priority loud ringtone alerts for incoming 1-on-1 audio and video calls");
            callChannel.enableLights(true);
            callChannel.setLightColor(0xFF6366F1); // Brand Indigo
            callChannel.enableVibration(true);
            callChannel.setVibrationPattern(new long[]{0, 1000, 500, 1000, 500, 1000});
            callChannel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            callChannel.setBypassDnd(true);

            Uri callSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (callSoundUri == null) {
                callSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            }
            AudioAttributes callAudioAttributes = new AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setFlags(AudioAttributes.FLAG_AUDIBILITY_ENFORCED)
                    .build();
            callChannel.setSound(callSoundUri, callAudioAttributes);
            manager.createNotificationChannel(callChannel);

            // 2. CHAT MESSAGES CHANNEL (High Importance, Popup Banner)
            NotificationChannel chatChannel = new NotificationChannel(
                    CHANNEL_CHATS,
                    "Chat Messages",
                    NotificationManager.IMPORTANCE_HIGH
            );
            chatChannel.setDescription("Direct messages from other users");
            chatChannel.enableLights(true);
            chatChannel.setLightColor(0xFF6366F1);
            chatChannel.enableVibration(true);
            chatChannel.setVibrationPattern(new long[]{0, 250, 150, 250});
            chatChannel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
            manager.createNotificationChannel(chatChannel);

            // 3. SOCIAL & COMMUNITY CHANNEL (Likes, Comments, RealMeet, Friend Requests)
            NotificationChannel socialChannel = new NotificationChannel(
                    CHANNEL_SOCIAL,
                    "Social & Community Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            socialChannel.setDescription("Notifications for likes, comments, RealMeet requests, and friends");
            socialChannel.enableLights(true);
            socialChannel.setLightColor(0xFF6366F1);
            socialChannel.enableVibration(true);
            socialChannel.setVibrationPattern(new long[]{0, 250, 150, 250});
            socialChannel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            manager.createNotificationChannel(socialChannel);

            // 4. MARKETING & ANNOUNCEMENTS CHANNEL (Broadcast Campaigns, Offers)
            NotificationChannel marketingChannel = new NotificationChannel(
                    CHANNEL_MARKETING,
                    "Offers & Announcements",
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            marketingChannel.setDescription("Important app updates, rewards, and promotions");
            marketingChannel.enableLights(false);
            marketingChannel.enableVibration(false);
            manager.createNotificationChannel(marketingChannel);

            Log.d(TAG, "✅ All 4 Camverz Notification Channels initialized successfully");
        } catch (Exception e) {
            Log.e(TAG, "Error creating notification channels", e);
        }
    }

    public static void showIncomingCallNotification(Context context, String callerId, String callerName, String callerAvatar, boolean isVideo, String roomName) {
        if (context == null) return;
        try {
            createNotificationChannels(context);

            Intent callIntent = new Intent(context, CallActivity.class);
            callIntent.putExtra("targetUserId", callerId);
            callIntent.putExtra("callerId", callerId);
            callIntent.putExtra("peer", callerId);
            callIntent.putExtra("targetUserName", callerName);
            callIntent.putExtra("callerName", callerName);
            callIntent.putExtra("peerName", callerName);
            callIntent.putExtra("targetUserAvatar", callerAvatar);
            callIntent.putExtra("callerAvatar", callerAvatar);
            callIntent.putExtra("peerAvatar", callerAvatar);
            callIntent.putExtra("isVideoCall", isVideo);
            callIntent.putExtra("isCaller", false);
            callIntent.putExtra("isPrivateCall", true);
            callIntent.putExtra("roomName", roomName);
            callIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent fullScreenPendingIntent = PendingIntent.getActivity(context, INCOMING_CALL_NOTIFICATION_ID, callIntent, flags);

            String callType = isVideo ? "Video Call" : "Voice Call";
            String title = "Incoming " + callType;
            String body = (callerName != null && !callerName.isEmpty() ? callerName : "Someone") + " is calling you...";

            androidx.core.app.NotificationCompat.Builder builder = new androidx.core.app.NotificationCompat.Builder(context, CHANNEL_CALLS)
                    .setSmallIcon(R.drawable.ic_notification_camverz)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MAX)
                    .setCategory(androidx.core.app.NotificationCompat.CATEGORY_CALL)
                    .setAutoCancel(true)
                    .setOngoing(true)
                    .setContentIntent(fullScreenPendingIntent)
                    .setFullScreenIntent(fullScreenPendingIntent, true)
                    .setColor(androidx.core.content.ContextCompat.getColor(context, R.color.accent_primary));

            android.graphics.Bitmap appLogo = android.graphics.BitmapFactory.decodeResource(context.getResources(), R.drawable.ic_app_logo);
            if (appLogo != null) {
                builder.setLargeIcon(appLogo);
            }

            androidx.core.app.NotificationManagerCompat manager = androidx.core.app.NotificationManagerCompat.from(context);
            manager.notify(INCOMING_CALL_NOTIFICATION_ID, builder.build());

            // Start ringing & vibration
            CallRingtoneManager.getInstance().startIncomingRinging(context);
            Log.d(TAG, "📲 Dispatched heads-up incoming call notification for caller: " + callerId);
        } catch (Exception e) {
            Log.e(TAG, "Error displaying incoming call notification", e);
        }
    }

    private static volatile String lastBroadcastId = null;
    private static volatile long lastBroadcastShownAt = 0L;

    public static void showIncomingBroadcastNotification(Context context, String broadcastId, String callerId, String callerName, String callerAvatar, String callerGender, String category, boolean targetVerified) {
        if (context == null) return;
        try {
            // Deduplicate dual-channel (Socket.IO + FCM) delivery for the same broadcastId
            long now = System.currentTimeMillis();
            if (broadcastId != null && !broadcastId.isEmpty()
                    && broadcastId.equals(lastBroadcastId)
                    && (now - lastBroadcastShownAt) < 15000L) {
                Log.d(TAG, "⚡ Skipping duplicate match_broadcast notification for id: " + broadcastId);
                return;
            }
            lastBroadcastId = broadcastId;
            lastBroadcastShownAt = now;

            createNotificationChannels(context);

            Intent acceptIntent = new Intent(context, BroadcastCallAcceptActivity.class);
            acceptIntent.putExtra("broadcastId", broadcastId);
            acceptIntent.putExtra("callerId", callerId);
            acceptIntent.putExtra("callerName", callerName);
            acceptIntent.putExtra("callerAvatar", callerAvatar);
            acceptIntent.putExtra("callerGender", callerGender);
            acceptIntent.putExtra("category", category);
            acceptIntent.putExtra("targetVerified", targetVerified ? "true" : "false");
            acceptIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent fullScreenPendingIntent = PendingIntent.getActivity(context, INCOMING_CALL_NOTIFICATION_ID, acceptIntent, flags);

            String title = "🔴 Live Video Call Waiting!";
            String body = (callerName != null && !callerName.isEmpty() ? callerName : "Someone") + " is searching right now. Tap to connect instantly!";

            androidx.core.app.NotificationCompat.Builder builder = new androidx.core.app.NotificationCompat.Builder(context, CHANNEL_CALLS)
                    .setSmallIcon(R.drawable.ic_notification_camverz)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MAX)
                    .setCategory(androidx.core.app.NotificationCompat.CATEGORY_CALL)
                    .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setOngoing(true)
                    .setTimeoutAfter(15000)
                    .setContentIntent(fullScreenPendingIntent)
                    .setFullScreenIntent(fullScreenPendingIntent, true)
                    .addAction(R.drawable.ic_notification_camverz, "Answer Now", fullScreenPendingIntent)
                    .setColor(androidx.core.content.ContextCompat.getColor(context, R.color.accent_primary));

            android.graphics.Bitmap appLogo = android.graphics.BitmapFactory.decodeResource(context.getResources(), R.drawable.ic_app_logo);
            if (appLogo != null) {
                builder.setLargeIcon(appLogo);
            }

            androidx.core.app.NotificationManagerCompat manager = androidx.core.app.NotificationManagerCompat.from(context);
            manager.notify(INCOMING_CALL_NOTIFICATION_ID, builder.build());

            // Start ringing & vibration
            CallRingtoneManager.getInstance().startIncomingRinging(context);
            Log.d(TAG, "📢 Dispatched heads-up match broadcast notification for caller: " + callerName);
        } catch (SecurityException se) {
            Log.e(TAG, "POST_NOTIFICATIONS permission not granted on this device/profile: " + se.getMessage());
        } catch (Exception e) {
            Log.e(TAG, "Error displaying broadcast notification", e);
        }
    }

    public static void cancelIncomingCallNotification(Context context) {
        if (context == null) return;
        try {
            // Instantly stop audio ringtone
            CallRingtoneManager.getInstance().stop();

            androidx.core.app.NotificationManagerCompat manager = androidx.core.app.NotificationManagerCompat.from(context);
            manager.cancel(INCOMING_CALL_NOTIFICATION_ID);

            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(INCOMING_CALL_NOTIFICATION_ID);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    android.service.notification.StatusBarNotification[] active = nm.getActiveNotifications();
                    if (active != null) {
                        for (android.service.notification.StatusBarNotification sbn : active) {
                            if (CHANNEL_CALLS.equals(sbn.getNotification().getChannelId())) {
                                nm.cancel(sbn.getId());
                            }
                        }
                    }
                }
            }
            Log.d(TAG, "🔕 Cancelled active incoming call notifications and ringtone");
        } catch (Exception e) {
            Log.e(TAG, "Error cancelling call notification", e);
        }
    }
}
