package io.github.emordnilap67.ratiovitae;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.FileObserver;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Link extends Service {
    static final String CH = "link";
    static final int NID = 5700;
    static final long EVERY = 10 * 60000L;
    private static LinkCore core;
    private static volatile Link instance;
    private final Handler h = new Handler(Looper.getMainLooper());
    private FileObserver eye;
    private ConnectivityManager.NetworkCallback net;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            core(Link.this).kick(0);
            h.postDelayed(this, EVERY);
        }
    };

    static synchronized LinkCore core(Context c) {
        if (core == null) core = new LinkCore(new Phone(c.getApplicationContext()));
        return core;
    }

    static void changed() {
        LinkCore l = core;
        if (l != null && l.paired()) l.kick(400);
    }

    static void wake(Context c) {
        LinkCore l = core(c);
        if (!l.paired()) return;
        l.lookAgain();
        if (instance == null) {
            try { c.getApplicationContext().startForegroundService(new Intent(c.getApplicationContext(), Link.class)); } catch (Exception ignored) { }
        }
        l.kick(0);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        NotificationChannel ch = new NotificationChannel(CH, "Linked devices", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(ch);
        int icon = getResources().getIdentifier("ic_note", "drawable", getPackageName());
        String who = core(this).other();
        PendingIntent open = PendingIntent.getActivity(this, 5701, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CH).setSmallIcon(icon != 0 ? icon : android.R.drawable.ic_popup_sync)
                .setContentTitle("Ratio Vitae").setContentText("Linked with " + (who.isEmpty() ? "your other device" : who))
                .setOngoing(true).setContentIntent(open).build();
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            else startForeground(NID, n);
        } catch (Exception x) {
            instance = null;
            stopSelf();
            return;
        }
        try {

            eye = new FileObserver(MainActivity.folder().getAbsolutePath(), FileObserver.CLOSE_WRITE | FileObserver.MOVED_TO) {
                @Override
                public void onEvent(int ev, String name) {
                    if (name != null && java.util.Arrays.asList(MainActivity.linked()).contains(name)) core(Link.this).kick(2500);
                }
            };
            eye.startWatching();
        } catch (Throwable ignored) { }
        try {
            net = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network x) {
                    core(Link.this).lookAgain();
                    core(Link.this).kick(4000);
                }
            };
            ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).registerDefaultNetworkCallback(net);
        } catch (Throwable ignored) { net = null; }
        h.postDelayed(tick, 5000);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (!core(this).paired()) stopSelf();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        h.removeCallbacks(tick);
        if (eye != null) eye.stopWatching();
        if (net != null) try { ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(net); } catch (Exception ignored) { }
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    public static final class Boot extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) { wake(c); }
    }

    static final class Phone implements LinkCore.Env {
        final Context a;
        final SharedPreferences sp;
        final Handler h = new Handler(Looper.getMainLooper());

        Phone(Context a) {
            this.a = a;
            sp = a.getSharedPreferences("link", Context.MODE_PRIVATE);
            if (!sp.contains("kind")) sp.edit().putString("kind", a.getResources().getConfiguration().smallestScreenWidthDp >= 600 ? "tablet" : "phone").commit();
        }

        public File folder() { return MainActivity.folder(); }
        public File home() { return new File(a.getFilesDir(), "link"); }
        public String[] files() { return MainActivity.linked(); }
        public boolean tablet() { return "tablet".equals(sp.getString("kind", "phone")); }
        public int door(boolean mine) { return mine == tablet() ? LinkCore.TABLET : LinkCore.PHONE; }

        public String name() {
            String n = null;
            try { n = Settings.Global.getString(a.getContentResolver(), "device_name"); } catch (Exception ignored) { }
            return n == null || n.trim().isEmpty() ? Build.MODEL : n.trim();
        }

        public boolean ready() { return Fresh.hasAccess() && folder().isDirectory(); }
        public String get(String k, String d) { return sp.getString(k, d); }
        public void put(String k, String v) { sp.edit().putString(k, v).commit(); }
        public Object lock() { return MainActivity.FILES; }
        public void write(File f, String t) throws Exception { MainActivity.writeWhole(f, t); }

        public void wrote(List<String> names) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    MainActivity.linkData();
                    if (instance != null && !core(a).paired()) instance.stopSelf();
                }
            });
            Fresh.kick(a);
        }

        public void tell(List<String> told) {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < told.size(); i++) s.append(i == 0 ? "" : "\n").append(told.get(i));
            Alerts.post(a, "linktold", "logged", "Both devices had changes", s.toString(), 0);
        }

        public long settle() { return new File(folder(), ".stfolder").exists() ? 60000L : 1000L; }

        public List<String> hosts() {
            List<String> L = new ArrayList<String>();
            try {
                for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!n.isUp() || n.isLoopback() || !n.getName().startsWith("wlan")) continue;
                    for (InetAddress x : Collections.list(n.getInetAddresses())) {
                        if (!(x instanceof Inet4Address) || !x.isSiteLocalAddress()) continue;
                        String me = x.getHostAddress(), p = me.substring(0, me.lastIndexOf('.') + 1);
                        for (int i = 1; i < 255; i++) if (!me.equals(p + i)) L.add(p + i);
                    }
                }
            } catch (Exception ignored) { }
            return L;
        }
    }
}
