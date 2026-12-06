package com.example.vpnrotator;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public class RotatorService extends Service {

    static volatile String status = "متوقف";
    private volatile boolean stop = false;
    private volatile String current = null;
    private Thread worker;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startAsForeground();
        if (worker == null || !worker.isAlive()) {
            stop = false;
            worker = new Thread(this::loop, "rotator");
            worker.start();
        }
        return START_STICKY;
    }

    private void startAsForeground() {
        String ch = "rotator";
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(
                new NotificationChannel(ch, "VPN Rotator", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, ch)
                .setContentTitle("VpnRotator يعمل")
                .setContentText("مراقبة أنفاق WireGuard")
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    private void loop() {
        try {
            SharedPreferences sp = getSharedPreferences("cfg", MODE_PRIVATE);
            List<String> names = new ArrayList<>();
            for (String s : sp.getString("names", "").split("\n")) {
                s = s.trim();
                if (!s.isEmpty()) names.add(s);
            }
            long interval = sp.getInt("interval", 30) * 1000L;
            if (names.isEmpty()) {
                status = "أضف أسماء الأنفاق أولاً";
                return;
            }

            status = "إطفاء كل الأنفاق وقياس الآي بي الحقيقي...";
            for (String n : names) send(n, false);
            Thread.sleep(4000);
            String base = fetchIp();
            if (base == null) base = "";

            int idx = 0;
            while (!stop) {
                if (current != null) {
                    String ip = fetchIp();
                    if (ip != null && !ip.equals(base)) {
                        status = "متصل: " + current + "\nIP: " + ip;
                        Thread.sleep(interval);
                        continue;
                    }
                    status = "فشل " + current + "، جاري التبديل...";
                    send(current, false);
                    current = null;
                    Thread.sleep(1500);
                }

                boolean found = false;
                for (int t = 0; t < names.size() && !stop; t++) {
                    String n = names.get(idx % names.size());
                    idx++;
                    status = "تجربة: " + n;
                    send(n, true);
                    Thread.sleep(7000);
                    String ip = fetchIp();
                    if (ip != null && !ip.equals(base)) {
                        current = n;
                        status = "متصل: " + n + "\nIP: " + ip;
                        found = true;
                        break;
                    }
                    send(n, false);
                    Thread.sleep(1500);
                }

                if (!stop) {
                    if (!found) status = "كل الأنفاق فشلت. إعادة المحاولة...";
                    Thread.sleep(interval);
                }
            }
        } catch (InterruptedException ignored) {
        }
    }

    private String fetchIp() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://api.ipify.org").openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() != 200) return null;
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()));
            String s = r.readLine();
            r.close();
            return s == null ? null : s.trim();
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void send(String name, boolean up) {
        Intent i = new Intent("com.wireguard.android.action.SET_TUNNEL_" + (up ? "UP" : "DOWN"));
        i.setPackage("com.wireguard.android");
        i.putExtra("tunnel", name);
        sendBroadcast(i);
    }

    @Override
    public void onDestroy() {
        stop = true;
        if (worker != null) worker.interrupt();
        if (current != null) send(current, false);
        status = "متوقف";
        super.onDestroy();
    }
                      }
