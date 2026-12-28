package io.github.emordnilap67.ratiovitae;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

final class LinkCore {
    static final int PHONE = 47187, TABLET = 47188, V = 1;
    static final String FROM = "// Ratio Vitae keeps these the same by itself - start", TO = "// Ratio Vitae - end";

    interface Env {
        File folder();
        File home();
        String[] files();
        boolean tablet();
        int door(boolean mine);
        String name();
        boolean ready();
        String get(String k, String def);
        void put(String k, String v);
        Object lock();
        void write(File f, String text) throws Exception;
        void wrote(List<String> names);
        void tell(List<String> told);
        List<String> hosts();
        long settle();
    }

    private final Env e;
    private static final SecureRandom RNG = new SecureRandom();
    private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "rv-link");
            t.setDaemon(true);
            return t;
        }
    });
    private final Object kickLock = new Object();
    private ScheduledFuture<?> next;
    private long nextAt;
    private volatile ServerSocket door;
    private final AtomicInteger guests = new AtomicInteger();
    private volatile long lookedAt;
    private volatile String turnNow = "";

    LinkCore(Env e) {
        this.e = e;
        if (!e.get("id", "").matches("[0-9a-f]{16}")) e.put("id", hex(random(8)));
    }

    String id() { return e.get("id", ""); }

    String other() { return e.get("peerName", ""); }

    boolean paired() { return e.get("key", "").matches("[0-9a-f]{64}"); }

    int port() { return e.door(true); }

    int otherPort() { return e.door(false); }

    void kick(long in) {
        synchronized (kickLock) {
            long at = System.currentTimeMillis() + in;
            if (next != null && !next.isDone() && nextAt <= at && nextAt >= System.currentTimeMillis()) return;
            if (next != null) next.cancel(false);
            nextAt = at;
            next = work.schedule(new Runnable() {
                @Override
                public void run() {
                    try {
                        turn();
                    } catch (Throwable t) {
                        e.put("err", String.valueOf(t));
                    }
                }
            }, in, TimeUnit.MILLISECONDS);
        }
    }

    boolean turn() throws Exception {
        if (!paired()) return false;
        try { listen(); } catch (Exception busy) { e.put("err", "the door is taken: " + busy.getMessage()); }
        if (!e.ready()) return false;
        if (e.tablet()) return call(new JSONObject().put("op", "nudge")) != null;
        return round();
    }

    private synchronized boolean round() throws Exception {
        String turn = hex(random(8));
        JSONObject st = call(new JSONObject().put("op", "state").put("turn", turn));
        if (st == null) return false;
        if (st.optInt("v") != V) {
            e.put("err", "update Ratio Vitae on both devices");
            return false;
        }
        e.put("err", "");
        JSONObject F = st.getJSONObject("files");
        String phase = e.get("phase", "");
        if (!phase.equals("on")) return begin(phase, F, st.put("turn", turn));
        Map<String, String> mine = new LinkedHashMap<String, String>(), want = new LinkedHashMap<String, String>();
        List<String> need = new ArrayList<String>();
        JSONObject stuck = new JSONObject();
        for (String n : e.files()) {
            JSONObject t = F.optJSONObject(n);
            String th = t == null ? "none" : t.optString("h"), m = read(n);
            settlePending(n, t == null ? "" : t.optString("put"));
            m = read(n);
            String mh = hash(m), base = base(n);
            mine.put(n, m);
            if (mh.equals(th)) {
                if (m != null && !m.equals(base)) base(n, m);
                continue;
            }
            if (base == null) stuck.put(n, "not the same on both");
            else if (m != null && (th.equals("none") || th.equals(hash(base)))) want.put(n, m);
            else need.add(n);
        }
        List<String> told = new ArrayList<String>();
        if (!need.isEmpty()) {
            JSONObject got = call(new JSONObject().put("op", "get").put("names", new JSONArray(need)));
            if (got == null) return false;
            for (String n : need) {
                String t = got.optJSONObject("files") == null || !got.getJSONObject("files").has(n) ? null : got.getJSONObject("files").getString(n);
                String m = mine.get(n), base = base(n);
                if (t == null || !hash(t).equals(F.getJSONObject(n).optString("h"))) continue;
                Merge.Out o;
                if (m == null) { o = new Merge.Out(); o.text = t; }
                else o = Merge.merge(n, base, m, t, new File(e.folder(), n).lastModified() >= F.getJSONObject(n).optLong("m"));
                String odd = o.text == null ? o.why : odd(base, o.text);
                if (odd != null) { stuck.put(n, odd); continue; }
                want.put(n, o.text);
                told.addAll(o.told);
            }
        }
        for (Iterator<Map.Entry<String, String>> it = want.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, String> x = it.next();
            String odd = odd(base(x.getKey()), x.getValue());
            if (odd != null) { stuck.put(x.getKey(), odd); it.remove(); }
        }
        boolean again = false;
        List<String> wrote = new ArrayList<String>();
        if (!want.isEmpty()) {
            JSONObject put = new JSONObject();
            for (Map.Entry<String, String> x : want.entrySet()) {
                String n = x.getKey();
                JSONObject t = F.optJSONObject(n);
                save(new File(dir("wait"), n + ".mine"), mine.get(n) == null ? "" : mine.get(n));
                save(new File(dir("wait"), n), x.getValue());
                put.put(n, new JSONObject().put("expect", t == null ? "none" : t.optString("h")).put("text", x.getValue()));
            }
            JSONObject r = call(new JSONObject().put("op", "put").put("turn", turn).put("files", put).put("told", new JSONArray(told)));
            if (r == null) return false;
            for (String n : want.keySet()) {
                if ("ok".equals(r.optString(n))) {
                    if (land(n)) wrote.add(n);
                } else {
                    forget(n);
                    if ("changed".equals(r.optString(n))) again = true;
                    else stuck.put(n, r.optString(n, "it did not arrive"));
                }
            }
        }
        if (!wrote.isEmpty()) e.wrote(wrote);
        if (!told.isEmpty()) told(told);
        e.put("stuck", stuck.toString());
        boolean same = stuck.length() == 0 && !again;
        long now = System.currentTimeMillis();
        if (same) e.put("same", String.valueOf(now));
        call(new JSONObject().put("op", "done").put("phase", "on").put("same", same).put("stuck", stuck));
        if (again) kick(900);
        return true;
    }

    private boolean begin(String phase, JSONObject F, JSONObject st) throws Exception {
        long now = System.currentTimeMillis();
        if (phase.equals("take")) {
            long left = Long.parseLong(e.get("takeAt", "0")) + e.settle() - now;
            if (left <= 0) {
                e.put("phase", "on");
                kick(50);
            } else kick(left + 50);
            call(new JSONObject().put("op", "done").put("phase", left <= 0 ? "on" : "take").put("same", false).put("stuck", new JSONObject()));
            return true;
        }
        JSONObject stuck = new JSONObject();
        Map<String, String> all = new LinkedHashMap<String, String>();
        List<String> differ = new ArrayList<String>();
        for (String n : e.files()) {
            String m = read(n), th = F.optJSONObject(n) == null ? "none" : F.getJSONObject(n).optString("h");
            if (!hash(m).equals(th)) differ.add(n);
            else if (m != null) all.put(n, m);
        }
        if (!differ.isEmpty()) {
            JSONObject got = call(new JSONObject().put("op", "get").put("names", new JSONArray(differ)));
            if (got == null) return false;
            Map<String, Boolean> from = new LinkedHashMap<String, Boolean>();
            for (String n : differ) {
                int m = rows(read(n)), t = rows(got.getJSONObject("files").optString(n, null));
                boolean blank = m <= 0 != t <= 0, quiet = Merge.QUIET.contains(n);
                if (blank || quiet || m < 0 || t < 0) from.put(n, m >= t);
                else stuck.put(n, "not the same on both");
            }
            if (!from.isEmpty()) {
                JSONObject no = give(from, F, st.optString("turn"));
                if (no == null) return false;
                if (no.length() == 0 && stuck.length() == 0) {
                    kick(50);
                    return true;
                }
                for (Iterator<String> it = no.keys(); it.hasNext(); ) {
                    String n = it.next();
                    stuck.put(n, no.getString(n));
                }
            }
        }
        e.put("stuck", stuck.toString());
        if (stuck.length() == 0) {
            JSONObject r = call(new JSONObject().put("op", "take"));
            if (r == null || !r.optBoolean("ok") || !take()) return false;
            for (Map.Entry<String, String> x : all.entrySet()) base(x.getKey(), x.getValue());
            e.put("takeAt", String.valueOf(System.currentTimeMillis()));
            e.put("phase", "take");
            kick(e.settle() + 50);
        } else kick(60000L);
        call(new JSONObject().put("op", "done").put("phase", e.get("phase", "")).put("same", false).put("stuck", stuck));
        return true;
    }

    private JSONObject give(Map<String, Boolean> from, JSONObject F, String turn) throws Exception {
        JSONObject put = new JSONObject(), no = new JSONObject();
        List<String> need = new ArrayList<String>(), wrote = new ArrayList<String>();
        Map<String, String> seen = new LinkedHashMap<String, String>();
        for (Map.Entry<String, Boolean> x : from.entrySet()) {
            String n = x.getKey(), m = read(n), th = F.optJSONObject(n) == null ? "none" : F.getJSONObject(n).optString("h");
            if (hash(m).equals(th)) continue;
            if (x.getValue() ? m != null : th.equals("none")) put.put(n, new JSONObject().put("expect", th).put("text", m));
            else { need.add(n); seen.put(n, hash(m)); }
        }
        if (put.length() > 0) {
            JSONObject r = call(new JSONObject().put("op", "put").put("turn", turn).put("files", put));
            if (r == null) return null;
            for (Iterator<String> it = put.keys(); it.hasNext(); ) {
                String n = it.next(), a = r.optString(n, "it did not arrive");
                if ("ok".equals(a)) base(n, put.getJSONObject(n).getString("text"));
                else no.put(n, "changed".equals(a) ? "it changed just now" : a);
            }
        }
        if (!need.isEmpty()) {
            JSONObject r = call(new JSONObject().put("op", "get").put("names", new JSONArray(need)));
            if (r == null) return null;
            JSONObject g = r.getJSONObject("files");
            for (String n : need) {
                String why = g.has(n) ? bad(n, g.getString(n)) : "it did not arrive";
                if (why != null) { no.put(n, why); continue; }
                synchronized (e.lock()) {
                    if (!hash(read(n)).equals(seen.get(n))) { no.put(n, "it changed just now"); continue; }
                    keep(n);
                    e.write(new File(e.folder(), n), g.getString(n));
                }
                base(n, g.getString(n));
                wrote.add(n);
            }
        }
        if (!wrote.isEmpty()) e.wrote(wrote);
        return no;
    }

    synchronized String choose(boolean fromHere) {
        try {
            if (!paired()) return "not linked";
            if (e.tablet()) {
                JSONObject r = call(new JSONObject().put("op", "choose").put("tablet", fromHere));
                return r == null ? "the phone does not answer" : r.optString("r", "ok");
            }
            String turn = hex(random(8));
            JSONObject st = call(new JSONObject().put("op", "state").put("turn", turn));
            if (st == null) return "the tablet does not answer";
            JSONObject F = st.getJSONObject("files"), stuck = new JSONObject(e.get("stuck", "{}"));
            Map<String, Boolean> from = new LinkedHashMap<String, Boolean>();
            for (String n : e.files()) if (stuck.has(n)) from.put(n, fromHere);
            JSONObject no = give(from, F, turn);
            if (no == null) return "the tablet does not answer";
            e.put("stuck", no.toString());
            kick(50);
            if (no.length() == 0) return "ok";
            String n = no.keys().next();
            return n + ": " + no.getString(n);
        } catch (Exception x) {
            return "it did not work: " + x.getMessage();
        }
    }

    private File dir(String n) {
        File d = new File(e.home(), n);
        d.mkdirs();
        return d;
    }

    String read(String n) throws Exception {
        File f = new File(e.folder(), n);
        return f.isFile() ? plain(text(f)) : null;
    }

    static String plain(String t) {
        if (t.startsWith("\uFEFF")) t = t.substring(1);
        t = t.replace("\r\n", "\n").replace('\r', '\n');
        return t.isEmpty() || t.endsWith("\n") ? t : t + "\n";
    }

    private static int rows(String t) { return t == null ? -1 : Math.max(0, Merge.lines(t).size() - 1); }

    private String base(String n) throws Exception {
        File f = new File(dir("base"), n);
        return f.isFile() ? text(f) : null;
    }

    private void base(String n, String text) throws Exception {
        save(new File(dir("base"), n), text);
    }

    private void forget(String n) {
        new File(dir("wait"), n).delete();
        new File(dir("wait"), n + ".mine").delete();
    }

    private void settlePending(String n, String theirPut) throws Exception {
        File w = new File(dir("wait"), n);
        if (!w.isFile()) return;
        if (hash(text(w)).equals(theirPut)) {
            if (land(n)) e.wrote(Arrays.asList(n));
        } else forget(n);
    }

    private boolean land(String n) throws Exception {
        File w = new File(dir("wait"), n);
        String made = text(w), was = text(new File(dir("wait"), n + ".mine"));
        boolean wrote = false;
        synchronized (e.lock()) {
            String cur = read(n), to = made;
            if (cur != null && !cur.equals(was) && !cur.equals(made)) {
                Merge.Out o = was.isEmpty() ? new Merge.Out() : Merge.merge(n, was, cur, made, true);
                to = o.text == null ? cur : o.text;
            }
            if (!to.equals(cur)) {
                keep(n);
                e.write(new File(e.folder(), n), to);
                wrote = true;
            }
        }
        base(n, made);
        forget(n);
        return wrote;
    }

    private void keep(String n) {
        try {
            String t = read(n);
            if (t == null) return;
            File d = new File(dir("kept"), n);
            d.mkdirs();
            save(new File(d, String.valueOf(System.currentTimeMillis())), t);
            String[] L = d.list();
            Arrays.sort(L);
            for (int i = 0; i < L.length - 8; i++) new File(d, L[i]).delete();
        } catch (Exception ignored) {

        }
    }

    static String odd(String base, String now) {
        if (now == null || now.isEmpty() || !now.endsWith("\n")) return "a copy is empty or cut off";
        if (base == null) return null;
        int b = Merge.lines(base).size(), n = Merge.lines(now).size();
        return b - n > 20 && (b - n) * 4 > b ? "a copy lost " + (b - n) + " rows" : null;
    }

    private String bad(String n, String t) throws Exception {
        if (!Arrays.asList(e.files()).contains(n)) return "not one of the files";
        if (t.isEmpty() || !t.endsWith("\n")) return "cut off";
        List<String> L = Merge.lines(t);
        String cur = read(n);
        if (rows(cur) > 0 && !Merge.lines(cur).get(0).equals(L.get(0))) return "other columns";
        int c = L.get(0).split(",", -1).length;
        for (String l : L) if (l.split(",", -1).length != c || l.indexOf('\r') >= 0) return "a row is not plain csv";
        return null;
    }

    private void told(List<String> T) throws Exception {
        JSONArray a = new JSONArray(e.get("told", "[]")), b = new JSONArray();
        for (String s : T) b.put(new JSONObject().put("t", System.currentTimeMillis()).put("s", s));
        for (int i = 0; i < a.length() && b.length() < 20; i++) b.put(a.get(i));
        e.put("told", b.toString());
        e.tell(T);
    }

    boolean take() throws Exception {
        if (!new File(e.folder(), ".stfolder").exists()) return true;
        File f = new File(e.folder(), ".stignore");
        String t = f.isFile() ? text(f) : "";
        StringBuilder s = new StringBuilder(without(t));
        if (s.length() > 0 && s.charAt(s.length() - 1) != '\n') s.append('\n');
        s.append(FROM).append('\n');
        for (String n : e.files()) s.append('/').append(n).append('\n');
        s.append("/.*.rv\n").append(TO).append('\n');
        if (!s.toString().equals(t)) e.write(f, s.toString());
        return s.toString().equals(text(f));
    }

    void release() throws Exception {
        File f = new File(e.folder(), ".stignore");
        if (!f.isFile()) return;
        String t = text(f), w = without(t);
        if (!w.equals(t)) e.write(f, w);
    }

    private static String without(String t) {
        int a = t.indexOf(FROM), b = t.indexOf(TO);
        return a < 0 || b < a ? t : t.substring(0, a) + t.substring(Math.min(t.length(), b + TO.length() + 1));
    }

    synchronized void off(boolean tellOther) throws Exception {
        if (tellOther && paired()) call(new JSONObject().put("op", "off"));
        release();
        for (String k : new String[]{"key", "peer", "peerName", "host", "phase", "takeAt", "stuck", "same", "seen", "err"}) e.put(k, "");
        for (String d : new String[]{"base", "wait"}) {
            File[] L = dir(d).listFiles();
            if (L != null) for (File x : L) x.delete();
        }
    }

    private JSONObject answer(JSONObject q) throws Exception {
        String op = q.optString("op");
        JSONObject r = new JSONObject();
        if (op.equals("nudge")) {
            kick(30);
            return r.put("ok", true);
        }
        if (op.equals("off")) {
            work.schedule(new Runnable() {
                @Override
                public void run() {
                    try { off(false); e.wrote(new ArrayList<String>()); } catch (Exception ignored) { }
                }
            }, 300, TimeUnit.MILLISECONDS);
            return r.put("ok", true);
        }
        if (!e.ready()) return r.put("err", "no file access");
        if (!e.tablet()) return op.equals("choose") ? r.put("r", choose(!q.optBoolean("tablet"))) : r.put("err", "?");
        if (op.equals("state")) {
            JSONObject F = new JSONObject();
            synchronized (e.lock()) { turnNow = q.optString("turn"); }
            for (String n : e.files()) {
                String t = read(n);
                if (t != null) F.put(n, new JSONObject().put("h", hash(t)).put("m", new File(e.folder(), n).lastModified()).put("put", e.get("put." + n, "")));
            }
            return r.put("v", V).put("files", F);
        }
        if (op.equals("get")) {
            JSONObject F = new JSONObject();
            JSONArray a = q.getJSONArray("names");
            for (int i = 0; i < a.length(); i++) {
                String n = a.getString(i), t = Arrays.asList(e.files()).contains(n) ? read(n) : null;
                if (t != null) F.put(n, t);
            }
            return r.put("files", F);
        }
        if (op.equals("put")) {
            JSONObject F = q.getJSONObject("files");
            List<String> wrote = new ArrayList<String>();
            for (Iterator<String> it = F.keys(); it.hasNext(); ) {
                String n = it.next(), t = F.getJSONObject(n).getString("text"), why = bad(n, t);
                if (why == null) synchronized (e.lock()) {
                    String cur = read(n);

                    if (!q.optString("turn").equals(turnNow) || !hash(cur).equals(F.getJSONObject(n).optString("expect"))) why = "changed";
                    else {
                        if (!t.equals(cur)) {
                            keep(n);
                            e.write(new File(e.folder(), n), t);
                            wrote.add(n);
                        }
                        e.put("put." + n, hash(t));
                    }
                }
                r.put(n, why == null ? "ok" : why);
            }
            if (!wrote.isEmpty()) e.wrote(wrote);
            JSONArray a = q.optJSONArray("told");
            if (a != null && a.length() > 0) {
                List<String> T = new ArrayList<String>();
                for (int i = 0; i < a.length(); i++) T.add(a.getString(i));
                told(T);
            }
            return r;
        }
        if (op.equals("take")) return r.put("ok", take());
        if (op.equals("done")) {
            e.put("phase", q.optString("phase"));
            e.put("stuck", q.optJSONObject("stuck") == null ? "{}" : q.getJSONObject("stuck").toString());
            if (q.optBoolean("same")) e.put("same", String.valueOf(System.currentTimeMillis()));
            return r.put("ok", true);
        }
        return r.put("err", "?");
    }

    private JSONObject call(JSONObject q) {
        String h = e.get("host", "");
        JSONObject r = h.isEmpty() ? null : ask(h, q);
        if (r == null && find()) r = ask(e.get("host", ""), q);
        if (r != null) e.put("seen", String.valueOf(System.currentTimeMillis()));
        return r;
    }

    private JSONObject ask(String host, JSONObject q) {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, otherPort()), 2500);
            s.setSoTimeout(20000);
            s.setTcpNoDelay(true);
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            DataInputStream in = new DataInputStream(s.getInputStream());
            byte[] mine = random(16);
            out.writeBytes("RVL1X");
            out.writeBytes(id());
            out.write(mine);
            out.flush();
            byte[] theirs = new byte[16];
            in.readFully(theirs);
            String key = e.get("key", ""), once = hex(mine) + hex(theirs);
            box(out, seal(key, "q" + once, q.toString().getBytes("UTF-8")));
            return new JSONObject(new String(open(key, "a" + once, box(in)), "UTF-8"));
        } catch (Exception x) {
            return null;
        } finally {
            shut(s);
        }
    }

    private boolean find() {
        long now = System.currentTimeMillis();
        if (now - lookedAt < 600000L) return false;
        String net = net(e.get("host", ""));
        List<String> H = new ArrayList<String>();
        for (String h : e.hosts()) if (net.isEmpty() || net(h).equals(net)) H.add(h);
        if (H.isEmpty()) return false;
        lookedAt = now;
        for (JSONObject o : knock(H)) if (o.optString("id").equals(e.get("peer", ""))) {
            e.put("host", o.optString("host"));
            return true;
        }
        return false;
    }

    void lookAgain() { if (System.currentTimeMillis() - lookedAt > 45000L) lookedAt = 0; }

    private static String net(String host) {
        int i = host.lastIndexOf('.');
        return i < 0 ? "" : host.substring(0, i);
    }

    private List<JSONObject> knock(List<String> hosts) {
        final List<JSONObject> found = java.util.Collections.synchronizedList(new ArrayList<JSONObject>());
        ExecutorService x = Executors.newFixedThreadPool(48);
        for (final String h : hosts) x.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject o = plain(h, 'I', new JSONObject(), 700);
                    if (o != null) found.add(o.put("host", h));
                } catch (Exception ignored) { }
            }
        });
        x.shutdown();
        try { x.awaitTermination(12, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        return found;
    }

    private JSONObject plain(String host, char op, JSONObject q, int ms) {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, otherPort()), ms);
            s.setSoTimeout(4000);
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.writeBytes("RVL1" + op);
            box(out, q.toString().getBytes("UTF-8"));
            return new JSONObject(new String(box(new DataInputStream(s.getInputStream())), "UTF-8"));
        } catch (Exception x) {
            return null;
        } finally {
            shut(s);
        }
    }

    boolean open() { return door != null && !door.isClosed(); }

    synchronized void listen() throws Exception {
        if (open()) return;
        final ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(port()));
        door = ss;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (!ss.isClosed()) {
                    final Socket s;
                    try { s = ss.accept(); } catch (Exception x) { break; }
                    if (guests.incrementAndGet() > 8) { guests.decrementAndGet(); shut(s); continue; }
                    Thread g = new Thread(new Runnable() {
                        @Override
                        public void run() {
                            try { guest(s); } catch (Throwable ignored) { } finally { guests.decrementAndGet(); shut(s); }
                        }
                    }, "rv-guest");
                    g.setDaemon(true);
                    g.start();
                }
                shut(ss);
            }
        }, "rv-door");
        t.setDaemon(true);
        t.start();
    }

    void close() { if (door != null) shut(door); }

    private void guest(Socket s) throws Exception {
        s.setSoTimeout(15000);
        s.setTcpNoDelay(true);
        DataInputStream in = new DataInputStream(s.getInputStream());
        DataOutputStream out = new DataOutputStream(s.getOutputStream());
        byte[] h = new byte[5];
        in.readFully(h);
        String w = new String(h, "US-ASCII");
        if (w.equals("RVL1I")) {
            box(in);
            box(out, new JSONObject().put("id", id()).put("pairing", pairing()).toString().getBytes("UTF-8"));
        } else if (w.equals("RVL1P")) {
            box(out, pairAnswer(new JSONObject(new String(box(in), "UTF-8")), s.getInetAddress().getHostAddress()).toString().getBytes("UTF-8"));
        } else if (w.equals("RVL1X")) {
            byte[] who = new byte[16], theirs = new byte[16], mine = random(16);
            in.readFully(who);
            in.readFully(theirs);
            if (!paired() || !new String(who, "US-ASCII").equals(e.get("peer", ""))) return;
            out.write(mine);
            out.flush();
            String key = e.get("key", ""), once = hex(theirs) + hex(mine);
            JSONObject q = new JSONObject(new String(open(key, "q" + once, box(in)), "UTF-8"));
            e.put("host", s.getInetAddress().getHostAddress());
            e.put("seen", String.valueOf(System.currentTimeMillis()));
            JSONObject r;
            try { r = answer(q); } catch (Exception x) { r = new JSONObject().put("err", String.valueOf(x)); }
            box(out, seal(key, "a" + once, r.toString().getBytes("UTF-8")));
        }
    }

    private static void box(DataOutputStream out, byte[] b) throws Exception {
        out.writeInt(b.length);
        out.write(b);
        out.flush();
    }

    private static byte[] box(DataInputStream in) throws Exception {
        int n = in.readInt();
        if (n < 0 || n > (24 << 20)) throw new Exception("too long");
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[32768];
        while (n > 0) {
            int r = in.read(b, 0, Math.min(n, b.length));
            if (r < 0) throw new Exception("cut off");
            o.write(b, 0, r);
            n -= r;
        }
        return o.toByteArray();
    }

    private static void shut(java.io.Closeable s) {
        try { s.close(); } catch (Exception ignored) { }
    }

    private volatile long pairUntil;
    private KeyPair kp;
    private byte[] nonce, theirCommit;
    private volatile String pKey = "", pCode = "", pId = "", pName = "", pHost = "", pErr = "";
    private volatile boolean pMine, pDone;

    boolean pairing() { return System.currentTimeMillis() < pairUntil && !pDone; }

    void pairOpen() throws Exception {
        listen();
        synchronized (this) {
            fresh();
            pairUntil = System.currentTimeMillis() + 180000L;
        }
        if (!e.tablet()) {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try { pairRun(); } catch (Exception x) { pErr = String.valueOf(x.getMessage()); }
                }
            }, "rv-pair");
            t.setDaemon(true);
            t.start();
        }
    }

    void pairClose() { pairUntil = 0; }

    void pairSame() { if (!pCode.isEmpty()) pMine = true; }

    private void fresh() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        kp = g.generateKeyPair();
        nonce = random(16);
        theirCommit = null;
        pKey = pCode = pId = pName = pHost = pErr = "";
        pMine = pDone = false;
    }

    private void pairRun() throws Exception {
        while (pairing() && pCode.isEmpty()) {
            for (JSONObject o : knock(e.hosts())) {
                if (!o.optBoolean("pairing") || !pairing()) continue;
                String host = o.getString("host"), pub = hex(kp.getPublic().getEncoded());
                JSONObject a = plain(host, 'P', new JSONObject().put("s", 1).put("id", id()).put("name", e.name())
                        .put("commit", sha(pub + hex(nonce))), 2500);
                if (a == null || !a.has("pub")) continue;
                JSONObject b = plain(host, 'P', new JSONObject().put("s", 2).put("id", id()).put("pub", pub).put("n", hex(nonce)), 2500);
                if (b == null || !b.optBoolean("ok")) continue;
                agree(a.getString("id"), a.optString("name"), host, a.getString("pub"), pub, a.getString("pub"), hex(nonce), a.getString("n"));
                break;
            }
            if (pCode.isEmpty()) Thread.sleep(1200);
        }
        while (pairing()) {
            if (pMine) {
                JSONObject r = plain(pHost, 'P', new JSONObject().put("s", 3).put("id", id()).put("mac", mac(pKey, "phone")), 2500);
                if (r != null && mac(pKey, "tablet").equals(r.optString("mac"))) { marry(); return; }
                if (r != null && r.optBoolean("no")) { pErr = "the tablet said no"; pairUntil = 0; return; }
            }
            Thread.sleep(900);
        }
    }

    private synchronized JSONObject pairAnswer(JSONObject q, String host) throws Exception {
        JSONObject r = new JSONObject();
        int s = q.optInt("s");
        if (!e.tablet() || (!pairing() && !pDone)) return r.put("no", true);
        String who = q.optString("id");
        if (!who.matches("[0-9a-f]{16}")) return r;
        if (s == 1 && !pMine) {
            fresh();
            theirCommit = q.optString("commit").getBytes("UTF-8");
            pId = who;
            pName = q.optString("name");
            pHost = host;
            return r.put("id", id()).put("name", e.name()).put("pub", hex(kp.getPublic().getEncoded())).put("n", hex(nonce));
        }
        if (s == 2 && theirCommit != null && who.equals(pId) && pCode.isEmpty()) {
            if (!sha(q.getString("pub") + q.getString("n")).equals(new String(theirCommit, "UTF-8"))) return r;
            agree(who, pName, host, q.getString("pub"), q.getString("pub"), hex(kp.getPublic().getEncoded()), q.getString("n"), hex(nonce));
            return r.put("ok", true);
        }
        if (s == 3 && who.equals(pId) && !pKey.isEmpty() && MessageDigest.isEqual(mac(pKey, "phone").getBytes("UTF-8"), q.optString("mac").getBytes("UTF-8"))) {
            if (!pMine) return r.put("wait", true);
            if (!pDone) marry();
            return r.put("mac", mac(pKey, "tablet"));
        }
        return r;
    }

    private void agree(String who, String name, String host, String theirPub, String phonePub, String tabletPub, String n1, String n2) throws Exception {
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(kp.getPrivate());
        ka.doPhase(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(unhex(theirPub))), true);
        String all = phonePub + tabletPub + n1 + n2;
        pKey = sha("rv-link " + hex(ka.generateSecret()) + all);
        long v = Long.parseLong(sha("rv-code " + all).substring(0, 15), 16) % 1000000L;
        pId = who;
        pName = name;
        pHost = host;
        pCode = String.format(Locale.US, "%06d", v);
    }

    private void marry() throws Exception {
        if (!pId.equals(e.get("peer", ""))) {
            for (String d : new String[]{"base", "wait"}) {
                File[] L = dir(d).listFiles();
                if (L != null) for (File x : L) x.delete();
            }
            e.put("phase", "");
            e.put("stuck", "{}");
            e.put("same", "");
        }
        e.put("peer", pId);
        e.put("peerName", pName);
        e.put("host", pHost);
        e.put("key", pKey);
        pDone = true;
        kick(600);
    }

    JSONObject info() throws Exception {
        JSONObject o = new JSONObject();
        return o.put("paired", paired()).put("name", e.get("peerName", "")).put("tablet", e.tablet()).put("me", e.name()).put("phase", e.get("phase", ""))
                .put("seen", num("seen")).put("same", num("same")).put("err", e.get("err", "")).put("stuck", new JSONObject(e.get("stuck", "").isEmpty() ? "{}" : e.get("stuck", "")))
                .put("told", new JSONArray(e.get("told", "[]"))).put("files", e.files().length)
                .put("pairing", pairing()).put("code", pCode).put("pname", pName).put("mine", pMine).put("done", pDone).put("perr", pErr);
    }

    private long num(String k) {
        try { return Long.parseLong(e.get(k, "0")); } catch (Exception x) { return 0; }
    }

    static byte[] seal(String key, String aad, byte[] b) throws Exception {
        byte[] n = random(12);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(unhex(key), "AES"), new GCMParameterSpec(128, n));
        c.updateAAD(aad.getBytes("UTF-8"));
        byte[] x = c.doFinal(b), out = Arrays.copyOf(n, 12 + x.length);
        System.arraycopy(x, 0, out, 12, x.length);
        return out;
    }

    static byte[] open(String key, String aad, byte[] b) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(unhex(key), "AES"), new GCMParameterSpec(128, b, 0, 12));
        c.updateAAD(aad.getBytes("UTF-8"));
        return c.doFinal(b, 12, b.length - 12);
    }

    static String mac(String key, String w) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(unhex(key), "HmacSHA256"));
        return hex(m.doFinal(("rv-same " + w).getBytes("UTF-8")));
    }

    static String sha(String s) throws Exception { return hex(MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"))); }

    static String hash(String text) throws Exception { return text == null ? "none" : sha(text); }

    static byte[] random(int n) {
        byte[] b = new byte[n];
        RNG.nextBytes(b);
        return b;
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    static byte[] unhex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    static String text(File f) throws Exception {
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        } finally {
            in.close();
        }
    }

    static void save(File f, String t) throws Exception {
        File p = new File(f.getParentFile(), f.getName() + ".part");
        FileOutputStream o = new FileOutputStream(p);
        try {
            o.write(t.getBytes("UTF-8"));
            o.getFD().sync();
        } finally {
            o.close();
        }
        if (!p.renameTo(f)) throw new Exception("could not keep " + f.getName());
    }
}
