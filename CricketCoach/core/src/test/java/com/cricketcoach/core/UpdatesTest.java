package com.cricketcoach.core;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Random;

/** Updates over a real (local) web server that drops connections, lies and serves login pages. */
public final class UpdatesTest {
    static int n = 0; static void ok(String w, boolean b) { n++; if (!b) throw new AssertionError("UPDATES: " + w); }
    static volatile byte[] served; static volatile int cutAfter = -1, requests = 0, ranged = 0, status = 200; static volatile boolean ranges = true;
    static String hex(byte[] b) throws Exception { StringBuilder s = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x)); return s.toString(); }
    static String entry(int code, String url, long size, String sha) { return "{\"name\":\"9.0\",\"notes\":\"One|Two\",\"phoneCode\":" + code + ",\"phoneUrl\":\"" + url + "\",\"phoneSize\":" + size + ",\"phoneSha256\":\"" + sha + "\"}"; }
    interface Run { void go() throws Exception; }
    static boolean fails(Class<?> c, Run r) { try { r.go(); return false; } catch (Exception e) { return c.isInstance(e); } }

    public static void main(String[] a) {
        try { run(); } catch (AssertionError e) { throw e; } catch (Exception e) { throw new AssertionError(e); }
        System.out.println("ALL " + n + " UPDATE CHECKS PASSED");
    }
    static void run() throws Exception {
        byte[] app = new byte[700_000]; new Random(3).nextBytes(app); served = app; final String[] list = {""};
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); String base = "http://127.0.0.1:" + s.getAddress().getPort() + "/";
        s.createContext("/list", x -> { byte[] b = list[0].getBytes("UTF-8"); x.sendResponseHeaders(status, b.length); x.getResponseBody().write(b); x.close(); });
        s.createContext("/app", x -> { requests++; String r = x.getRequestHeaders().getFirst("Range"); int from = 0; if (r != null && ranges) { ranged++; from = Integer.parseInt(r.substring(6, r.length() - 1)); }
            byte[] b = served; int len = b.length - from; x.sendResponseHeaders(from > 0 ? 206 : status, len); int send = cutAfter >= 0 ? Math.min(cutAfter, len) : len; x.getResponseBody().write(b, from, send); if (send < len) throw new java.io.IOException("cut"); x.close(); });
        s.start();
        File dir = Files.createTempDirectory("upd").toFile(); Updates u = new Updates(base + "list", base); Updates.Opener o = l -> (HttpURLConnection) l.openConnection(); Updates.Progress go = p -> true;
        try {
            list[0] = entry(12, base + "app", app.length, hex(app)); Updates.Info i = u.read(u.fetchList(o), "phone");
            ok("reads the list", i != null && i.code == 12 && i.name.equals("9.0") && i.notes.equals("One|Two") && i.size == app.length); ok("no watch entry in it", u.read(list[0], "watch") == null);
            // never trusted
            for (String bad : new String[]{"", "<html><body>Sign in to WiFi { x }</body></html>", "{", "null", "{\"phoneCode\":12}", list[0].substring(0, list[0].length() / 2), entry(12, "http://evil.example/app", 5, hex(app)), entry(12, base + "../x", 5, hex(app)), entry(12, base + "app", 5, "abc"), entry(0, base + "app", 5, hex(app)), entry(12, base + "app", 1L << 40, hex(app)), entry(12, base + "app", -1, hex(app))}) ok("refused: " + bad, u.read(bad, "phone") == null);
            ok("official list is https", Updates.OFFICIAL.read(entry(12, "http://raw.githubusercontent.com/suthargovind2051-tech14/Data/x", 5, hex(app)), "phone") == null);
            status = 404; ok("missing list is an error, not an update", fails(java.io.IOException.class, () -> u.fetchList(o))); status = 200;
            // a clean download, then no second one
            int[] top = {0}; File f = u.download(i, dir, o, p -> { ok("progress only grows", p >= top[0] && p <= 100); top[0] = p; return true; }); ok("whole file", java.util.Arrays.equals(app, Files.readAllBytes(f.toPath())) && top[0] == 100); requests = 0; u.download(i, dir, o, go); ok("not fetched twice", requests == 0);
            // the connection drops again and again
            f.delete(); cutAfter = 150_000; requests = 0; ranged = 0; f = u.download(i, dir, o, go); ok("carries on after drops", java.util.Arrays.equals(app, Files.readAllBytes(f.toPath())) && requests >= 4 && ranged == requests - 1); cutAfter = -1;
            // stopped halfway, continued later
            f.delete(); ok("stops when asked", fails(Updates.Stopped.class, () -> u.download(i, dir, o, p -> p < 40))); long half = new File(dir, "app-12.part").length(); ok("keeps what it has", half > 0 && half < app.length); u.download(i, dir, o, go); ok("then finishes", f.exists());
            // a server that can't continue starts over cleanly
            f.delete(); fails(Updates.Stopped.class, () -> u.download(i, dir, o, p -> p < 40)); ranges = false; f = u.download(i, dir, o, go); ok("start over", Updates.matches(f, i)); ranges = true;
            // swapped, damaged, longer and shorter files
            f.delete(); byte[] odd = app.clone(); odd[500_000] ^= 1; served = odd; ok("one changed bit is refused", fails(Updates.Damaged.class, () -> u.download(i, dir, o, go)) && !new File(dir, "app-12.apk").exists() && !new File(dir, "app-12.part").exists());
            served = java.util.Arrays.copyOf(app, app.length + 10); ok("longer is refused", fails(Updates.Damaged.class, () -> u.download(i, dir, o, go)));
            served = app; Files.write(f.toPath(), odd); f = u.download(i, dir, o, go); ok("a damaged saved file is replaced", Updates.matches(f, i));
            // a file that came from the phone instead
            f.delete(); File pt = Updates.part(i, dir); Files.write(pt.toPath(), java.util.Arrays.copyOf(app, 1000)); ok("half a file isn't finished", u.finished(i, dir) == null && pt.length() == 1000);
            Files.write(pt.toPath(), odd); ok("a wrong file is thrown away", u.finished(i, dir) == null && !pt.exists()); Files.write(pt.toPath(), app); ok("the right one is taken", Updates.matches(u.finished(i, dir), i) && !pt.exists());
            // no internet at all gives up, and old versions are cleaned away
            f.delete(); s.stop(0); long t = System.nanoTime(); ok("gives up offline", fails(java.io.IOException.class, () -> u.download(i, dir, o, go)) && (System.nanoTime() - t) / 1e9 < 20);
        } finally { s.stop(0); File[] l = dir.listFiles(); if (l != null) for (File x : l) x.delete(); dir.delete(); }
    }
}
