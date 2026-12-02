package com.bizpos.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Billezz Pro sync hub that runs inside the Android app (same protocol as hub.js on the PC).
 *   POST /hub/join  {shop, auth, name, dev, create, letter?}  ->  {ok, dev, letter, seq, devices}
 *   POST /hub/sync  {shop, auth, dev, since, changes:[{c,id,t,d,v}], deltas:[{c,id,n}]}  ->  {ok, seq, changes, deltas, ...}
 * Records merge by "latest edit wins". Stock changes travel as +/- amounts so sales on two devices add up.
 */
public class HubServer {

    public static final int PORT = 8787;

    private static class Shop {
        String id, auth, created;
        long seq;
        JSONObject devs = new JSONObject();
        LinkedHashMap<String, JSONObject> recs = new LinkedHashMap<>();
        ArrayList<JSONObject> deltas = new ArrayList<>();
    }

    private final File dir;
    private final Map<String, Shop> cache = new LinkedHashMap<>();
    private final Set<String> dirty = new HashSet<>();
    private final Object lock = new Object();
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private ServerSocket server;
    private volatile boolean running;
    private Thread flusher;

    public HubServer(File dir) {
        this.dir = dir;
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
    }

    public boolean isRunning() { return running; }

    /** Binds the port (throws if something else is using it) and starts answering requests. */
    public synchronized void start() throws Exception {
        if (running) return;
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(PORT));
        server = ss;
        running = true;
        Thread t = new Thread(() -> {
            while (running) {
                try {
                    final Socket s = ss.accept();
                    pool.execute(() -> serve(s));
                } catch (Exception e) {
                    if (!running) break;
                }
            }
        }, "billezz-hub-accept");
        t.setDaemon(true);
        t.start();
        flusher = new Thread(() -> {
            while (running) {
                try { Thread.sleep(1500); } catch (InterruptedException e) { return; }
                flush();
            }
        }, "billezz-hub-flush");
        flusher.setDaemon(true);
        flusher.start();
    }

    public synchronized void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        server = null;
        flush();
    }

    public static List<String> lanUrls() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof java.net.Inet4Address && !a.isLoopbackAddress()) {
                        out.add("http://" + a.getHostAddress() + ":" + PORT);
                    }
                }
            }
        } catch (Exception ignored) { }
        return out;
    }

    // ------------------------------------------------------------------ storage

    private static String safe(String s) {
        String t = (s == null ? "" : s).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        return t.length() > 40 ? t.substring(0, 40) : t;
    }

    private File file(String id) { return new File(dir, safe(id) + ".json"); }

    private Shop load(String raw) {
        String id = safe(raw);
        if (id.isEmpty()) return null;
        Shop s = cache.get(id);
        if (s != null) return s;
        File f = file(id);
        if (!f.exists()) return null;
        try {
            byte[] b = new byte[(int) f.length()];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                int n = 0;
                while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; }
            }
            JSONObject o = new JSONObject(new String(b, StandardCharsets.UTF_8));
            s = new Shop();
            s.id = id;
            s.auth = o.optString("auth");
            s.seq = o.optLong("seq");
            s.created = o.optString("created");
            s.devs = o.optJSONObject("devs") == null ? new JSONObject() : o.getJSONObject("devs");
            JSONObject recs = o.optJSONObject("recs");
            if (recs != null) {
                java.util.Iterator<String> it = recs.keys();
                while (it.hasNext()) { String k = it.next(); s.recs.put(k, recs.getJSONObject(k)); }
            }
            JSONArray ds = o.optJSONArray("deltas");
            if (ds != null) for (int i = 0; i < ds.length(); i++) s.deltas.add(ds.getJSONObject(i));
            cache.put(id, s);
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    private void markDirty(Shop s) { synchronized (lock) { dirty.add(s.id); } }

    public void flush() {
        synchronized (lock) {
            for (String id : new ArrayList<>(dirty)) {
                dirty.remove(id);
                Shop s = cache.get(id);
                if (s == null) continue;
                try {
                    JSONObject o = new JSONObject();
                    o.put("id", s.id).put("auth", s.auth).put("seq", s.seq).put("created", s.created).put("devs", s.devs);
                    JSONObject recs = new JSONObject();
                    for (Map.Entry<String, JSONObject> e : s.recs.entrySet()) recs.put(e.getKey(), e.getValue());
                    o.put("recs", recs);
                    o.put("deltas", new JSONArray(s.deltas));
                    File f = file(id), t = new File(f.getPath() + ".tmp");
                    try (FileOutputStream out = new FileOutputStream(t)) {
                        out.write(o.toString().getBytes(StandardCharsets.UTF_8));
                        out.getFD().sync();
                    }
                    if (!t.renameTo(f)) { //noinspection ResultOfMethodCallIgnored
                        f.delete(); t.renameTo(f); }
                } catch (Exception ignored) { }
            }
        }
    }

    // ------------------------------------------------------------------ http

    private static final String CORS = "Access-Control-Allow-Origin: *\r\n"
            + "Access-Control-Allow-Headers: Content-Type, Authorization\r\n"
            + "Access-Control-Allow-Methods: GET,POST,PUT,OPTIONS\r\n"
            + "Access-Control-Allow-Private-Network: true\r\n";

    private static void reply(OutputStream out, int code, String type, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + " " + (code == 200 ? "OK" : code == 204 ? "No Content" : "Error") + "\r\n"
                + "Content-Type: " + type + "; charset=utf-8\r\n" + CORS
                + "Content-Length: " + b.length + "\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        if (code != 204) out.write(b);
        out.flush();
    }

    private static void json(OutputStream out, int code, JSONObject o) throws Exception {
        reply(out, code, "application/json", o.toString());
    }

    private static JSONObject err(String m) {
        try { return new JSONObject().put("error", m); } catch (Exception e) { return new JSONObject(); }
    }

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 16384) throw new Exception("line too long");
        }
        if (c < 0 && b.size() == 0) return null;
        return b.toString("ISO-8859-1");
    }

    private void serve(Socket s) {
        try {
            s.setSoTimeout(60000);
            InputStream in = new BufferedInputStream(s.getInputStream(), 16384);
            OutputStream out = s.getOutputStream();
            String line = readLine(in);
            if (line == null || line.isEmpty()) return;
            String[] parts = line.split(" ");
            String method = parts[0].toUpperCase(Locale.ROOT);
            String path = parts.length > 1 ? parts[1] : "/";
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);
            long len = 0;
            String h;
            while ((h = readLine(in)) != null && !h.isEmpty()) {
                int i = h.indexOf(':');
                if (i > 0 && h.substring(0, i).trim().equalsIgnoreCase("content-length")) {
                    try { len = Long.parseLong(h.substring(i + 1).trim()); } catch (Exception ignored) { }
                }
            }
            if (method.equals("OPTIONS")) { reply(out, 204, "text/plain", ""); return; }
            if (path.equals("/") || path.equals("/hub/ping")) {
                if (path.equals("/")) { reply(out, 200, "text/plain", "Billezz Pro sync hub is running."); return; }
                json(out, 200, new JSONObject().put("ok", true).put("hub", 1).put("time", System.currentTimeMillis()));
                return;
            }
            if (!path.equals("/hub/join") && !path.equals("/hub/sync")) { reply(out, 404, "application/json", "{}"); return; }
            if (!method.equals("POST")) { json(out, 405, err("Use POST")); return; }
            long max = path.equals("/hub/sync") ? 40_000_000L : 20_000L;
            if (len > max) { json(out, 413, err("Bad request")); return; }
            byte[] body = new byte[(int) len];
            int n = 0;
            while (n < body.length) { int r = in.read(body, n, body.length - n); if (r < 0) break; n += r; }
            JSONObject j;
            try { j = new JSONObject(new String(body, 0, n, StandardCharsets.UTF_8)); }
            catch (Exception e) { json(out, 400, err("Bad request")); return; }
            JSONObject res;
            int code = 200;
            synchronized (lock) {
                Object[] r = path.equals("/hub/join") ? join(j) : sync(j);
                code = (Integer) r[0];
                res = (JSONObject) r[1];
            }
            json(out, code, res);
        } catch (Throwable ignored) {
            // a dropped connection is normal on Wi-Fi
        } finally {
            try { s.close(); } catch (Exception ignored) { }
        }
    }

    // ------------------------------------------------------------------ protocol

    private static boolean okAuth(Shop s, String a) { return a != null && a.length() >= 20 && a.equals(s.auth); }

    private static String letterFor(int k) {
        return String.valueOf((char) ('A' + k % 26)) + (k >= 26 ? String.valueOf(k / 26) : "");
    }

    private Object[] join(JSONObject j) throws Exception {
        String id = safe(j.optString("shop"));
        if (id.length() < 4) return new Object[]{400, err("Shop code is too short")};
        Shop shop = load(id);
        String auth = j.optString("auth", null);
        if (shop == null) {
            if (!j.optBoolean("create")) return new Object[]{404, err("No shop with that code on this hub. Check the code, or create it from the first PC.")};
            if (auth == null || auth.length() < 20) return new Object[]{400, err("Bad key")};
            shop = new Shop();
            shop.id = id;
            shop.auth = auth;
            shop.created = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(new java.util.Date());
            cache.put(id, shop);
        } else if (!okAuth(shop, auth)) {
            return new Object[]{401, err("Wrong sync key")};
        }
        String did = j.optString("dev", "");
        if (did.length() > 24) did = did.substring(0, 24);
        if (did.isEmpty()) did = Long.toString(Math.abs(new java.util.Random().nextLong()), 36);
        if (!shop.devs.has(did)) {
            Set<String> used = new HashSet<>();
            java.util.Iterator<String> it = shop.devs.keys();
            while (it.hasNext()) used.add(shop.devs.getJSONObject(it.next()).optString("letter"));
            String hint = j.optString("letter", "");
            String letter = null;
            if (hint.matches("^[A-Z][0-9]?$") && !used.contains(hint)) letter = hint;
            if (letter == null) { int k = 0; while (used.contains(letterFor(k))) k++; letter = letterFor(k); }
            shop.devs.put(did, new JSONObject().put("letter", letter).put("first", System.currentTimeMillis()));
        }
        JSONObject d = shop.devs.getJSONObject(did);
        String nm = j.optString("name", "");
        d.put("name", nm.length() > 40 ? nm.substring(0, 40) : nm);
        d.put("seen", System.currentTimeMillis());
        markDirty(shop);
        return new Object[]{200, new JSONObject().put("ok", true).put("dev", did).put("letter", d.getString("letter"))
                .put("seq", shop.seq).put("devices", shop.devs.length())};
    }

    private Object[] sync(JSONObject j) throws Exception {
        String id = safe(j.optString("shop"));
        if (id.length() < 4) return new Object[]{400, err("Shop code is too short")};
        Shop shop = load(id);
        if (shop == null || !okAuth(shop, j.optString("auth", null))) return new Object[]{401, err("Not allowed")};
        String mine = j.optString("dev", "");
        JSONObject dev = shop.devs.optJSONObject(mine);
        if (dev == null) return new Object[]{401, err("This PC is not joined. Join again.")};
        long now = System.currentTimeMillis();
        long since = Math.max(0, j.optLong("since", 0));
        int accepted = 0;

        JSONArray changes = j.optJSONArray("changes");
        if (changes != null) for (int i = 0; i < changes.length(); i++) {
            JSONObject ch = changes.optJSONObject(i);
            if (ch == null || !(ch.opt("c") instanceof String) || ch.isNull("id") || !ch.has("id")) continue;
            String c = ch.getString("c"), cid = String.valueOf(ch.get("id"));
            String key = c + "|" + cid;
            long t = ch.has("t") && !ch.isNull("t") && ch.optDouble("t", 0) != 0 ? (long) ch.optDouble("t") : now;
            t = Math.min(t, now + 5 * 60_000L);
            JSONObject old = shop.recs.get(key);
            if (old != null && old.optLong("t") > t) continue;
            boolean del = ch.has("d") && !ch.isNull("d") && !(ch.opt("d") instanceof Boolean && !ch.optBoolean("d"))
                    && !(ch.opt("d") instanceof Number && ch.optDouble("d") == 0);
            JSONObject r = new JSONObject().put("c", c).put("id", cid).put("t", t).put("d", del ? 1 : 0).put("by", mine).put("seq", ++shop.seq);
            if (!del) {
                Object v = ch.opt("v");
                if (c.equals("products") && v instanceof JSONObject) {
                    JSONObject nv = new JSONObject(v.toString());
                    if (old != null && old.optInt("d") == 0 && old.optJSONObject("v") != null) {
                        JSONObject ov = old.getJSONObject("v");
                        if (ov.has("stock")) nv.put("stock", ov.get("stock")); else nv.remove("stock");
                    }
                    v = nv;
                }
                if (v != null) r.put("v", v);
            }
            shop.recs.put(key, r);
            accepted++;
        }

        JSONArray dl = j.optJSONArray("deltas");
        if (dl != null) for (int i = 0; i < dl.length(); i++) {
            JSONObject d = dl.optJSONObject(i);
            if (d == null || !"products".equals(d.optString("c")) || d.isNull("id")) continue;
            double nn = d.optDouble("n", 0);
            if (Double.isNaN(nn) || Double.isInfinite(nn) || nn == 0) continue;
            JSONObject r = shop.recs.get("products|" + d.get("id"));
            if (r == null || r.optInt("d") == 1 || r.optJSONObject("v") == null) continue;
            JSONObject v = r.getJSONObject("v");
            double st = Math.round((v.optDouble("stock", 0) + nn) * 1e6) / 1e6;
            v.put("stock", st);
            shop.deltas.add(new JSONObject().put("seq", ++shop.seq).put("dev", mine).put("c", "products")
                    .put("id", String.valueOf(d.get("id"))).put("n", nn));
            accepted++;
        }
        if (shop.deltas.size() > 300000) shop.deltas.subList(0, shop.deltas.size() - 300000).clear();

        dev.put("seen", now).put("last", shop.seq);
        JSONArray outC = new JSONArray(), outD = new JSONArray();
        for (JSONObject r : shop.recs.values()) if (r.optLong("seq") > since && !mine.equals(r.optString("by"))) outC.put(r);
        for (JSONObject d : shop.deltas) if (d.optLong("seq") > since && !mine.equals(d.optString("dev"))) outD.put(d);
        markDirty(shop);
        return new Object[]{200, new JSONObject().put("ok", true).put("seq", shop.seq).put("accepted", accepted)
                .put("changes", outC).put("deltas", outD).put("devices", shop.devs.length()).put("now", now)};
    }
}
