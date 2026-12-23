package org.evnavwrapper;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import java.lang.ref.WeakReference;

/**
 * Lightweight foreground keep-alive service that binds OlaEVNavigation's exported
 * NavigationService so OlaEVNavigation binds ProfileManagerService and VehicleParserService
 * inside its own process. Automatically unbinds and stops on Exit/Home to save RAM.
 */
public final class NavBridgeService extends Service {
    static final String ACTION_LAUNCH = "org.evnavwrapper.ACTION_LAUNCH";
    static final String ACTION_UPDATE_THEME = "org.evnavwrapper.ACTION_UPDATE_THEME";
    static final String ACTION_DISCONNECT = "org.evnavwrapper.ACTION_DISCONNECT";
    static final String EXTRA_DESTINATION = "destination";

    private static final String CHANNEL_ID = "ev_nav_bridge";
    private static final int NOTIF_ID = 1001;
    private static final long DUPLICATE_HOME_WINDOW_MS = 750L;

    interface StatusListener {
        void onConnecting();
        void onLaunched();
        void onError(String message);
        void onDisconnected();
    }

    private static volatile boolean running = false;
    private static WeakReference<StatusListener> statusListenerRef = new WeakReference<>(null);

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private IBinder navBinder;
    private boolean isBound = false;
    private int pendingDestination = -1;
    private long lastExitElapsedMs = 0L;

    private final Runnable autoThemeRunnable = new Runnable() {
        @Override
        public void run() {
            if (navBinder != null) {
                pushTheme();
            }
            scheduleNextAutoTheme();
        }
    };

    private final NavIpc.BtnCallbacksStub btnCallbacks = new NavIpc.BtnCallbacksStub(
            new NavIpc.BtnCallbacksStub.Listener() {
                @Override
                public void onExitClicked() {
                    lastExitElapsedMs = SystemClock.elapsedRealtime();
                    mainHandler.post(() -> disconnectAndStop());
                }

                @Override
                public void onHomeClicked() {
                    final long now = SystemClock.elapsedRealtime();
                    mainHandler.post(() -> {
                        boolean isDuplicateAfterExit = (now - lastExitElapsedMs) < DUPLICATE_HOME_WINDOW_MS;
                        if (!isDuplicateAfterExit) {
                            goHome();
                        }
                        disconnectAndStop();
                    });
                }
            });

    private final NavIpc.SetFragmentCallbackStub setFragmentCallback =
            new NavIpc.SetFragmentCallbackStub(new NavIpc.SetFragmentCallbackStub.Listener() {
                @Override
                public void onSuccess() {
                    mainHandler.post(() -> {
                        StatusListener listener = statusListenerRef.get();
                        if (listener != null) {
                            listener.onLaunched();
                        }
                    });
                }

                @Override
                public void onFailure() {
                    mainHandler.post(() -> notifyError("Navigation failed to open — try again"));
                }
            });

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            navBinder = service;
            try {
                NavIpc.setBtnCallback(service, btnCallbacks);
            } catch (RemoteException ignored) {
                // Non-fatal: navigation can still open even if callback registration fails.
            }
            pushTheme();
            scheduleNextAutoTheme();
            if (pendingDestination >= 0) {
                int dest = pendingDestination;
                pendingDestination = -1;
                dispatchDestination(dest);
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            navBinder = null;
            cancelAutoTheme();
            disconnectAndStop();
        }

        @Override
        public void onBindingDied(ComponentName name) {
            navBinder = null;
            cancelAutoTheme();
            disconnectAndStop();
        }
    };

    static boolean isRunning() {
        return running;
    }

    static void setStatusListener(StatusListener listener) {
        statusListenerRef = new WeakReference<>(listener);
    }

    static void clearStatusListener(StatusListener listener) {
        if (statusListenerRef.get() == listener) {
            statusListenerRef = new WeakReference<>(null);
        }
    }

    static void launchDestination(Context context, int destinationOrdinal) {
        Intent intent = new Intent(context, NavBridgeService.class);
        intent.setAction(ACTION_LAUNCH);
        intent.putExtra(EXTRA_DESTINATION, destinationOrdinal);
        context.startForegroundService(intent);
    }

    static void applyThemeIfRunning(Context context) {
        if (!running) {
            return;
        }
        Intent intent = new Intent(context, NavBridgeService.class);
        intent.setAction(ACTION_UPDATE_THEME);
        context.startService(intent);
    }

    static void disconnect(Context context) {
        if (!running) {
            return;
        }
        Intent intent = new Intent(context, NavBridgeService.class);
        intent.setAction(ACTION_DISCONNECT);
        context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        createNotificationChannel();
        startForeground(NOTIF_ID, buildNotification());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_DISCONNECT.equals(action)) {
            disconnectAndStop();
            return START_NOT_STICKY;
        }
        if (ACTION_UPDATE_THEME.equals(action)) {
            pushTheme();
            scheduleNextAutoTheme();
            updateNotification();
            return START_NOT_STICKY;
        }
        if (ACTION_LAUNCH.equals(action)) {
            int dest = intent.getIntExtra(EXTRA_DESTINATION, NavIpc.DEST_SEARCH);
            StatusListener listener = statusListenerRef.get();
            if (listener != null) {
                listener.onConnecting();
            }
            if (navBinder != null && navBinder.isBinderAlive()) {
                pushTheme();
                scheduleNextAutoTheme();
                dispatchDestination(dest);
            } else {
                pendingDestination = dest;
                bindToNavigationService();
            }
            return START_NOT_STICKY;
        }
        return START_NOT_STICKY;
    }

    private void bindToNavigationService() {
        if (isBound) {
            return;
        }
        Intent serviceIntent = new Intent(NavIpc.NAV_SERVICE_ACTION);
        serviceIntent.setComponent(new ComponentName(NavIpc.NAV_PACKAGE, NavIpc.NAV_SERVICE_CLASS));
        try {
            boolean bound = bindService(serviceIntent, connection, Context.BIND_AUTO_CREATE);
            isBound = bound;
            if (!bound) {
                notifyError("OlaEVNavigation service not found");
                disconnectAndStop();
            }
        } catch (SecurityException se) {
            notifyError("Permission denied binding NavigationService");
            disconnectAndStop();
        } catch (Exception e) {
            notifyError("Failed to bind NavigationService");
            disconnectAndStop();
        }
    }

    private void dispatchDestination(int destinationOrdinal) {
        IBinder remote = navBinder;
        if (remote == null) {
            notifyError("NavigationService disconnected");
            return;
        }
        try {
            NavIpc.setDestinationFragment(remote, destinationOrdinal, setFragmentCallback);
        } catch (RemoteException e) {
            notifyError("IPC error launching navigation");
            disconnectAndStop();
        }
    }

    private void pushTheme() {
        IBinder remote = navBinder;
        if (remote == null) {
            return;
        }
        try {
            NavIpc.setTheme(remote, ThemePrefs.resolveIsDark(this));
        } catch (RemoteException ignored) {
            // Theme push failure should not block navigation.
        }
    }

    private void scheduleNextAutoTheme() {
        cancelAutoTheme();
        long delayMs = ThemePrefs.millisUntilNextTransition(this);
        if (delayMs > 0L) {
            mainHandler.postDelayed(autoThemeRunnable, delayMs);
        }
    }

    private void cancelAutoTheme() {
        mainHandler.removeCallbacks(autoThemeRunnable);
    }

    private void goHome() {
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(home);
        } catch (Exception ignored) {
        }
    }

    private void notifyError(String message) {
        StatusListener listener = statusListenerRef.get();
        if (listener != null) {
            listener.onError(message);
        }
    }

    private void disconnectAndStop() {
        cancelAutoTheme();
        pendingDestination = -1;
        navBinder = null;
        if (isBound) {
            try {
                unbindService(connection);
            } catch (Exception ignored) {
            }
            isBound = false;
        }
        running = false;
        StatusListener listener = statusListenerRef.get();
        if (listener != null) {
            listener.onDisconnected();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        cancelAutoTheme();
        if (isBound) {
            try {
                unbindService(connection);
            } catch (Exception ignored) {
            }
            isBound = false;
        }
        navBinder = null;
        running = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "EV Nav Bridge", NotificationManager.IMPORTANCE_MIN);
        channel.setShowBadge(false);
        channel.setSound(null, null);
        channel.enableVibration(false);
        nm.createNotificationChannel(channel);
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIF_ID, buildNotification());
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, LauncherActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, NavBridgeService.class);
        stopIntent.setAction(ACTION_DISCONNECT);
        PendingIntent stopPi = PendingIntent.getService(
                this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE);

        String themeLabel = ThemePrefs.resolveIsDark(this) ? "Dark" : "Light";
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("EV Nav active")
                .setContentText("Bridge bound · Theme: " + themeLabel)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(null, "Release RAM", stopPi).build())
                .build();
    }
}
