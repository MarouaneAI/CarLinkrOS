package com.stradaos.launcher;

import android.annotation.TargetApi;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

import java.net.Socket;

/**
 * 2.52 (#137): la red Wi-Fi del escáner OBD (Android 5+). Va en una clase aparte para que Android 4.x nunca la
 * cargue: solo se usa detrás de {@code Build.VERSION.SDK_INT >= 21}.
 *
 * Los escáneres Wi-Fi crean su propia red sin internet. En pantallas con chip 4G (u otra red con internet) Android no
 * la usa como red por defecto y, si nadie la pide, puede soltarla al rato por «no tener internet»: la conexión con el
 * escáner se corta y CarLinkrOS se reconecta sin parar. Aquí se abre el socket por la red Wi-Fi misma y, mientras el
 * escáner Wi-Fi está en uso, se le pide a Android que la mantenga.
 */
@TargetApi(21)
final class WifiNet {
    private WifiNet() { }

    private static ConnectivityManager.NetworkCallback hold;

    private static ConnectivityManager cm(Context c) {
        return (ConnectivityManager) c.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    /** La red Wi-Fi conectada, o null. */
    static Network wifi(Context c) {
        ConnectivityManager cm = cm(c);
        if (cm == null) return null;
        for (Network n : cm.getAllNetworks()) {
            try {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return n;
            } catch (Throwable ignored) { }
        }
        return null;
    }

    /** true si hay Wi-Fi conectada pero la red por defecto es otra (datos del celular, Ethernet…). */
    static boolean wifiNotDefault(Context c) {
        Network w = wifi(c);
        if (w == null) return false;
        ConnectivityManager cm = cm(c);
        try {
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                Network d = cm.getActiveNetwork();
                return d != null && !d.equals(w);
            }
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.getType() != ConnectivityManager.TYPE_WIFI;
        } catch (Throwable e) { return false; }
    }

    /** Un socket (sin conectar) que sale por la red Wi-Fi; null si no hay Wi-Fi. */
    static Socket socket(Context c) throws java.io.IOException {
        Network w = wifi(c);
        if (w == null) return null;
        return w.getSocketFactory().createSocket();
    }

    /** Pide a Android que mantenga la red Wi-Fi aunque no tenga internet (mientras se use el escáner Wi-Fi). */
    static synchronized void hold(Context c) {
        if (hold != null) return;
        try {
            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback();
            cm(c).requestNetwork(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), cb);
            hold = cb;
        } catch (Throwable e) { Obd.log("no se pudo pedir que la Wi-Fi siga conectada: " + e.getMessage()); }
    }

    static synchronized void release(Context c) {
        if (hold == null) return;
        try { cm(c).unregisterNetworkCallback(hold); } catch (Throwable ignored) { }
        hold = null;
    }
}
