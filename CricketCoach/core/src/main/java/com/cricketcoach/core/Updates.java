package com.cricketcoach.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Finds and fetches new versions of the app. One small public file says what the newest version is; each app in it is an exact
 * file with its size and SHA-256. Nothing about the player is ever sent. Android itself also refuses an update signed by anyone else.
 */
public final class Updates {
    private static final String REPO = "https://raw.githubusercontent.com/suthargovind2051-tech14/Data/";
    public static final Updates OFFICIAL = new Updates(REPO + "claude/adoring-ramanujan-c78h0t/apk/update.json", REPO);

    /** one app in the list */
    public static final class Info {
        public final int code; public final String name, notes, url, sha256; public final long size;
        Info(int code, String name, String notes, String url, String sha256, long size) { this.code = code; this.name = name; this.notes = notes; this.url = url; this.sha256 = sha256; this.size = size; }
    }
    public interface Opener { HttpURLConnection open(URL u) throws IOException; }
    /** returns false to stop */
    public interface Progress { boolean at(int percent); }
    /** the file isn't the one that was promised: trying again with the same bytes can't help */
    public static final class Damaged extends IOException { Damaged(String m) { super(m); } }
    public static final class Stopped extends IOException { Stopped() { super("stopped"); } }

    private static final int MAX_LIST = 64 * 1024; private static final long MAX_APP = 200L << 20;
    private final String list, prefix;
    public Updates(String list, String prefix) { this.list = list; this.prefix = prefix; }

    /** the text of the update list */
    public String fetchList(Opener o) throws IOException {
        HttpURLConnection c = open(o, list);
        try {
            c.setRequestProperty("Cache-Control", "no-cache");
            if (c.getResponseCode() != 200) throw new IOException("list: HTTP " + c.getResponseCode());
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
            try (InputStream in = c.getInputStream()) { while ((n = in.read(buf)) > 0) { b.write(buf, 0, n); if (b.size() > MAX_LIST) throw new IOException("list too long"); } }
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        } finally { c.disconnect(); }
    }

    /** @param app "phone" or "watch". Null when the text isn't a complete, trustworthy entry (a wifi login page, a half file...) */
    public Info read(String text, String app) {
        try {
            Json.Obj o = Json.parse(text);
            Info i = new Info((int) o.num(app + "Code", 0), o.str("name", ""), o.str("notes", ""), o.str(app + "Url", ""), o.str(app + "Sha256", "").toLowerCase(java.util.Locale.ROOT), (long) o.num(app + "Size", 0));
            boolean ok = i.code > 0 && !i.name.isEmpty() && i.url.startsWith(prefix) && !i.url.contains("..") && i.sha256.matches("[0-9a-f]{64}") && i.size > 0 && i.size <= MAX_APP;
            return ok ? i : null;
        } catch (RuntimeException e) { return null; }
    }

    /** Downloads to [dir], carrying on where a dropped connection left off, and hands the file over only if it is exactly the promised one. */
    public File download(Info i, File dir, Opener o, Progress p) throws IOException {
        dir.mkdirs(); File done = new File(dir, "app-" + i.code + ".apk"), part = new File(dir, "app-" + i.code + ".part");
        File[] old = dir.listFiles(); if (old != null) for (File f : old) if (!f.equals(done) && !f.equals(part)) f.delete();
        if (done.exists()) { if (matches(done, i)) return done; done.delete(); }
        IOException last = null; int stuck = 0;
        while (stuck < 4) {
            long before = part.length();
            try { if (before < i.size) pull(i, part, o, p); last = null; break; }
            catch (Stopped | Damaged e) { throw e; }
            catch (IOException e) { last = e; stuck = part.length() > before ? 0 : stuck + 1; try { Thread.sleep(400L << stuck); } catch (InterruptedException x) { throw new Stopped(); } }
        }
        if (last != null) throw last;
        if (!matches(part, i)) { part.delete(); throw new Damaged("not the promised file"); }
        if (!part.renameTo(done)) throw new IOException("can't save");
        return done;
    }

    /** where an unfinished file for [i] lives */
    public static File part(Info i, File dir) { dir.mkdirs(); return new File(dir, "app-" + i.code + ".part"); }
    /** the finished file for [i], however it got here, or null. A complete but wrong file is thrown away. */
    public File finished(Info i, File dir) throws IOException {
        File done = new File(dir, "app-" + i.code + ".apk"), part = part(i, dir); if (done.exists() && matches(done, i)) return done;
        if (part.length() < i.size) return null;
        if (!matches(part, i)) { part.delete(); return null; }
        done.delete(); return part.renameTo(done) ? done : null;
    }

    private void pull(Info i, File part, Opener o, Progress p) throws IOException {
        long have = part.length(); HttpURLConnection c = open(o, i.url);
        try {
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            c.setRequestProperty("Accept-Encoding", "identity");
            int code = c.getResponseCode();
            if (code == 416) { part.delete(); throw new IOException("restart"); }
            if (code != 200 && code != 206) throw new IOException("app: HTTP " + code);
            if (code == 200) have = 0; // the server starts over
            byte[] buf = new byte[64 * 1024]; int n, shown = -1;
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(part, have > 0)) {
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n); have += n;
                    if (have > i.size) { out.close(); part.delete(); throw new Damaged("too long"); }
                    int now = (int) (have * 100 / i.size); if (now != shown) { shown = now; if (!p.at(now)) throw new Stopped(); }
                }
            }
            if (have < i.size) throw new IOException("cut off at " + have);
        } finally { c.disconnect(); }
    }

    private static HttpURLConnection open(Opener o, String url) throws IOException {
        HttpURLConnection c = o.open(new URL(url)); c.setConnectTimeout(15_000); c.setReadTimeout(20_000); c.setInstanceFollowRedirects(false); c.setUseCaches(false); return c;
    }

    static boolean matches(File f, Info i) throws IOException {
        if (f.length() != i.size) return false;
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256"); byte[] buf = new byte[64 * 1024]; int n; while ((n = in.read(buf)) > 0) d.update(buf, 0, n);
            StringBuilder s = new StringBuilder(); for (byte b : d.digest()) s.append(String.format("%02x", b)); return s.toString().equals(i.sha256);
        } catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
    }
}
