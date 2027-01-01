package com.stradaos.launcher;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * CarLinkr: een autofoto van de telefoon ontvangen via het eigen wifi-netwerk, zonder server of account. Luistert alleen
 * zolang de QR-code op het scherm staat, neemt precies één foto aan en alleen op het adres met de eenmalige sleutel.
 */
final class PhotoDrop {
    interface Listener { void onPhoto(File f); }

    static final int MAX_BYTES = 12 * 1024 * 1024;
    private static final int MAX_SIDE = 12000, MAX_CLIENTS = 6, SOCKET_MS = 15000, REQUEST_MS = 90000;

    private final Context app;
    private final Listener listener;
    private final String token;
    private final AtomicInteger clients = new AtomicInteger();
    private final AtomicBoolean busy = new AtomicBoolean();
    private ServerSocket server;
    private volatile boolean closed;

    /** Titel en uitleg op de pagina van de telefoon (Spaans, wordt vertaald). */
    private final String title, text;

    PhotoDrop(Context c, String title, String text, Listener l) {
        this.title = title;
        this.text = text;
        app = c.getApplicationContext();
        listener = l;
        byte[] r = new byte[16];
        new SecureRandom().nextBytes(r);
        StringBuilder b = new StringBuilder();
        for (byte x : r) b.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        token = b.toString();
    }

    /** Het adres voor in de QR-code, of null als er geen netwerk is of de poort niet open wil. */
    String start() {
        String ip = bestIp(Link.localIps());
        if (ip == null) return null;
        File[] old = app.getCacheDir().listFiles();
        if (old != null) for (File f : old) if (f.getName().startsWith("fotoqr")) f.delete();
        try {
            server = new ServerSocket(0, 8, InetAddress.getByName(ip));
        } catch (Throwable e) { return null; }
        final ServerSocket ss = server;
        Thread t = new Thread(new Runnable() { public void run() {
            while (!closed) {
                final Socket k;
                try { k = ss.accept(); } catch (Throwable e) { break; }
                if (clients.incrementAndGet() > MAX_CLIENTS) { clients.decrementAndGet(); shut(k); continue; }
                Thread w = new Thread(new Runnable() { public void run() {
                    try { serve(k); } catch (Throwable ignored) { } finally { shut(k); clients.decrementAndGet(); }
                }}, "fotoqr-klant");
                w.setDaemon(true);
                w.start();
            }
        }}, "fotoqr");
        t.setDaemon(true);
        t.start();
        return "http://" + ip + ":" + ss.getLocalPort() + "/" + token;
    }

    void stop() {
        closed = true;
        try { if (server != null) server.close(); } catch (Throwable ignored) { }
    }

    /** Thuiswifi en hotspots zijn bijna altijd 192.168.x of 172.16-31.x; een 10.x-adres kan ook van de simkaart zijn. */
    static String bestIp(List<String> ips) {
        String best = null;
        int top = -1;
        for (String ip : ips) {
            int v = ip.startsWith("192.168.") ? 3 : ip.matches("172\\.(1[6-9]|2\\d|3[01])\\..*") ? 2 : ip.startsWith("10.") ? 1 : 0;
            if (v > top) { top = v; best = ip; }
        }
        return best;
    }

    private static void shut(Socket k) { try { k.close(); } catch (Throwable ignored) { } }

    private void serve(Socket k) throws Exception {
        k.setSoTimeout(SOCKET_MS);
        long until = SystemClock.elapsedRealtime() + REQUEST_MS;
        InputStream in = new java.io.BufferedInputStream(k.getInputStream());
        OutputStream out = k.getOutputStream();
        String head = head(in, until);
        if (head == null) return;
        String[] lines = head.split("\r?\n");
        String[] rq = lines[0].split(" ");
        if (rq.length < 2 || !MessageDigest.isEqual(rq[1].getBytes("UTF-8"), ("/" + token).getBytes("UTF-8"))) { reply(out, "404 Not Found", "text/plain", "404"); return; }
        if ("GET".equals(rq[0])) { reply(out, "200 OK", "text/html", page()); return; }
        if (!"POST".equals(rq[0])) { reply(out, "405 Method Not Allowed", "text/plain", "405"); return; }
        long len = -1;
        for (String l : lines) if (l.toLowerCase(java.util.Locale.US).startsWith("content-length:"))
            try { len = Long.parseLong(l.substring(15).trim()); } catch (NumberFormatException ignored) { }
        if (len <= 0) { reply(out, "411 Length Required", "text/plain", "411"); return; }
        if (len > MAX_BYTES) { reply(out, "413 Payload Too Large", "text/plain", "413"); return; }
        if (closed || !busy.compareAndSet(false, true)) { reply(out, "409 Conflict", "text/plain", "409"); return; }
        File f = null;
        boolean ok = false;
        try {
            f = File.createTempFile("fotoqr", ".img", app.getCacheDir());
            ok = save(in, f, len, until) && isImage(f) && !closed;
        } finally {
            if (!ok) { if (f != null) f.delete(); busy.set(false); }
        }
        if (!ok) { reply(out, "415 Unsupported Media Type", "text/plain", "415"); return; }
        // busy blijft staan: er past maar één foto in één QR-code
        try { reply(out, "200 OK", "text/plain", "ok"); } finally { stop(); listener.onPhoto(f); }
    }

    private static String head(InputStream in, long until) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c, nl = 0;
        while (nl < 2) {
            if ((c = in.read()) < 0 || b.size() > 16384 || SystemClock.elapsedRealtime() > until) return null;
            b.write(c);
            if (c == '\n') nl++; else if (c != '\r') nl = 0;
        }
        return b.toString("UTF-8");
    }

    private static boolean save(InputStream in, File f, long len, long until) throws Exception {
        FileOutputStream os = new FileOutputStream(f);
        try {
            byte[] buf = new byte[16384];
            while (len > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, len));
                if (n < 0 || SystemClock.elapsedRealtime() > until) return false;
                os.write(buf, 0, n);
                len -= n;
            }
            return true;
        } finally { os.close(); }
    }

    private static boolean isImage(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        return o.outWidth > 0 && o.outHeight > 0 && o.outWidth <= MAX_SIDE && o.outHeight <= MAX_SIDE && o.outMimeType != null && o.outMimeType.startsWith("image/");
    }

    private static void reply(OutputStream out, String status, String type, String body) throws Exception {
        byte[] b = body.getBytes("UTF-8");
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + b.length
            + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\n"
            + "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src blob:; connect-src 'self'\r\n"
            + "Connection: close\r\n\r\n").getBytes("UTF-8"));
        out.write(b);
        out.flush();
    }

    private static String h(String es) { return I18n.t(es).replace("&", "&amp;").replace("<", "&lt;"); }
    private static String j(String es) { return org.json.JSONObject.quote(I18n.t(es)); }

    /** De pagina op de telefoon: kiest een foto, verkleint hem daar al en stuurt hem op. PNG blijft PNG (doorzichtige achtergrond). */
    private String page() {
        return "<!doctype html><html lang=\"" + I18n.lang + "\"" + ("ar".equals(I18n.lang) ? " dir=\"rtl\"" : "") + "><head><meta charset=\"utf-8\">"
            + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>CarLinkrOS</title><style>"
            + "body{margin:0;background:#0d1117;color:#f2f5f9;font:17px/1.45 system-ui,sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center}"
            + "main{width:100%;max-width:420px;padding:28px;box-sizing:border-box}h1{font-size:24px;margin:0 0 8px}p{color:#aab4c0;margin:0 0 24px}"
            + "label,button{display:block;width:100%;box-sizing:border-box;padding:17px;border:0;border-radius:14px;background:#0a84ff;color:#fff;font:600 17px system-ui,sans-serif;text-align:center}"
            + "label{background:#26303c}button{margin-top:14px}button[hidden],img[hidden]{display:none}input{position:absolute;opacity:0;width:1px;height:1px}"
            + "input:focus-visible+label{outline:3px solid #7ab8ff}img{display:block;width:100%;max-height:46vh;object-fit:contain;margin:0 0 18px;border-radius:12px}"
            + "#m{margin:20px 0 0;color:#f2f5f9;min-height:1.5em}</style></head><body><main>"
            + "<h1>" + h(title) + "</h1><p>" + h(text) + "</p>"
            + "<img id=\"v\" alt=\"\" hidden><input id=\"f\" type=\"file\" accept=\"image/*\"><label for=\"f\">" + h("Elegir foto") + "</label>"
            + "<button id=\"b\" hidden>" + h("Enviar a la pantalla") + "</button><p id=\"m\" role=\"status\"></p></main><script>"
            + "var f=document.getElementById('f'),b=document.getElementById('b'),v=document.getElementById('v'),m=document.getElementById('m'),ready=null;"
            + "function say(t){m.textContent=t}"
            + "f.onchange=function(){var x=f.files[0];if(!x)return;ready=null;b.hidden=true;v.hidden=true;say('');var u=URL.createObjectURL(x),i=new Image();"
            + "i.onerror=function(){say(" + j("Esta foto no se puede abrir. Elige otra.") + ")};"
            + "i.onload=function(){var k=Math.min(1,1600/Math.max(i.naturalWidth,i.naturalHeight)),c=document.createElement('canvas');"
            + "c.width=Math.max(1,Math.round(i.naturalWidth*k));c.height=Math.max(1,Math.round(i.naturalHeight*k));c.getContext('2d').drawImage(i,0,0,c.width,c.height);"
            + "c.toBlob(function(o){if(!o){i.onerror();return}ready=o;v.src=u;v.hidden=false;b.hidden=false;b.disabled=false},/png|webp|avif/.test(x.type)?'image/png':'image/jpeg',0.92)};i.src=u};"
            + "b.onclick=function(){if(!ready)return;b.disabled=true;say(" + j("Enviando…") + ");var r=new XMLHttpRequest();r.open('POST',location.pathname);"
            + "r.onload=function(){if(r.status==200){b.hidden=true;document.querySelector('label').style.display='none';say(" + j("Listo. Sigue en la pantalla del carro.") + ")}"
            + "else{b.disabled=false;say(r.status==415||r.status==413?" + j("Esta foto no se puede abrir. Elige otra.") + ":" + j("El código ya no sirve. Abre uno nuevo en la pantalla.") + ")}};"
            + "r.onerror=function(){b.disabled=false;say(" + j("El código ya no sirve. Abre uno nuevo en la pantalla.") + ")};r.send(ready)};"
            + "</script></body></html>";
    }
}
