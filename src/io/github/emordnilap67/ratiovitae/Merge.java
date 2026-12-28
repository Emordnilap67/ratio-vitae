package io.github.emordnilap67.ratiovitae;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Merge {

    static final class Out {
        String text;
        String why = "";
        final List<String> told = new ArrayList<String>();
    }

    static final Map<String, Integer> KEY = new HashMap<String, Integer>();

    static final Set<String> QUIET = new HashSet<String>(Arrays.asList("networth_log.csv", "invest_log.csv"));

    static {
        KEY.put("weight_log.csv", 1);
        KEY.put("pills_log.csv", 2);
        KEY.put("budget_log.csv", 4);
        KEY.put("groceries_trips.csv", 3);
        KEY.put("food_log.csv", 4);
        KEY.put("cards.csv", 1);
        KEY.put("credit_log.csv", 1);
        KEY.put("holdings.csv", 1);
        KEY.put("dividends.csv", 1);
        KEY.put("crypto_holdings.csv", 2);
        KEY.put("investments.csv", 1);
        KEY.put("goals.csv", 1);
        KEY.put("networth_log.csv", 1);
        KEY.put("grocery_list.csv", 1);
        KEY.put("grocery_items.csv", 4);
        KEY.put("temp_log.csv", 2);
        KEY.put("invest_log.csv", 3);
        KEY.put("debt_log.csv", 3);
        KEY.put("health_notes.csv", 2);
        KEY.put("pill_groups.csv", 1);
        KEY.put("paid_off.csv", 2);
    }

    private static final Pattern CHAIN = Pattern.compile("\\((-?\\d+\\.\\d\\d) -> (-?\\d+\\.\\d\\d)\\)");
    private static final Pattern READING = Pattern.compile("app READ (-?\\d+\\.\\d\\d) ([A-Z][a-z]{2}) (\\d{1,2}) (\\d{1,2}):(\\d\\d) (AM|PM)");
    private static final Pattern WHEN = Pattern.compile("^([A-Z][a-z]{2}) (\\d{1,2}) (\\d{1,2}):(\\d\\d) (AM|PM) ");
    private static final Pattern WHAT = Pattern.compile("^[A-Z][a-z]{2} \\d{1,2} \\d{1,2}:\\d\\d (?:AM|PM) (.+? \\d+\\.\\d\\d (?:out|in)) \\(");
    private static final String MONTHS = "JanFebMarAprMayJunJulAugSepOctNovDec";

    private Merge() { }

    static Out merge(String file, String base, String mine, String theirs, boolean mineLater) {
        Out o = new Out();
        if (mine.equals(theirs) || theirs.equals(base)) { o.text = mine; return o; }
        if (mine.equals(base)) { o.text = theirs; return o; }
        List<String> B = lines(base), M = lines(mine), T = lines(theirs);
        if (B.isEmpty() || M.isEmpty() || T.isEmpty()) { o.why = "one of the copies is empty"; return o; }
        String head = B.get(0);
        if (!M.get(0).equals(head) || !T.get(0).equals(head)) { o.why = "the columns are not the same on both"; return o; }
        String[] H = head.split(",", -1);
        for (List<String> L : Arrays.asList(B, M, T))
            for (int i = 1; i < L.size(); i++)
                if (L.get(i).split(",", -1).length != H.length) { o.why = "a row has the wrong number of fields"; return o; }
        int k = KEY.containsKey(file) ? KEY.get(file) : 0;
        LinkedHashMap<String, String> b = keyed(B, k), m = keyed(M, k), t = keyed(T, k);
        if (b == null || m == null || t == null) {
            k = 0;
            b = keyed(B, 0);
            m = keyed(M, 0);
            t = keyed(T, 0);
        }

        LinkedHashMap<String, String> done = new LinkedHashMap<String, String>();
        List<String> order = new ArrayList<String>();
        for (String key : m.keySet()) {
            String r = row(file, H, k, b.get(key), m.get(key), t.get(key), mineLater, o);
            if (r != null) { done.put(key, r); order.add(key); }
        }

        int at = 0;
        for (String key : t.keySet()) {
            if (m.containsKey(key)) {
                int i = order.indexOf(key);
                if (i >= 0) at = i + 1;
                continue;
            }
            String r = row(file, H, k, b.get(key), null, t.get(key), mineLater, o);
            if (r == null) continue;
            done.put(key, r);
            order.add(at++, key);
        }

        int last = -1;
        for (int i = 0; i < order.size(); i++) if (b.containsKey(order.get(i))) last = i;
        final int d = index(H, "date"), tm = index(H, "time");
        if (d >= 0 && last + 1 < order.size()) {
            final LinkedHashMap<String, String> rows = done;
            List<String> tail = new ArrayList<String>(order.subList(last + 1, order.size()));
            Collections.sort(tail, new Comparator<String>() {
                @Override
                public int compare(String x, String y) {
                    String[] a = rows.get(x).split(",", -1), c = rows.get(y).split(",", -1);
                    int r = a[d].compareTo(c[d]);
                    return r != 0 || tm < 0 ? r : a[tm].compareTo(c[tm]);
                }
            });
            order = new ArrayList<String>(order.subList(0, last + 1));
            order.addAll(tail);
        }
        StringBuilder s = new StringBuilder(head).append('\n');
        for (String key : order) s.append(done.get(key)).append('\n');
        if (file.equals("pills_taken.csv")) doses(H, b, m, t, o);
        o.text = s.toString();
        return o;
    }

    static List<String> lines(String text) {
        List<String> L = new ArrayList<String>();
        for (String l : text.split("\n", -1)) if (!l.isEmpty()) L.add(l);
        return L;
    }

    private static int index(String[] H, String name) {
        for (int i = 0; i < H.length; i++) if (H[i].equals(name)) return i;
        return -1;
    }

    private static LinkedHashMap<String, String> keyed(List<String> L, int k) {
        LinkedHashMap<String, String> m = new LinkedHashMap<String, String>();
        Map<String, Integer> n = new HashMap<String, Integer>();
        for (int i = 1; i < L.size(); i++) {
            String r = L.get(i), key;
            if (k > 0) {
                String[] f = r.split(",", -1);
                StringBuilder s = new StringBuilder();
                for (int j = 0; j < k; j++) s.append(f[j]).append(',');
                key = s.toString();
                if (m.containsKey(key)) return null;
            } else {
                int c = n.containsKey(r) ? n.get(r) + 1 : 1;
                n.put(r, c);
                key = r + "#" + c;
            }
            m.put(key, r);
        }
        return m;
    }

    private static String row(String file, String[] H, int k, String b, String m, String t, boolean mineLater, Out o) {
        boolean quiet = QUIET.contains(file);
        if (b != null) {
            if (m == null && t == null) return null;
            if (m == null || t == null) {
                String left = m == null ? t : m;
                if (left.equals(b)) return null;
                if (!quiet) o.told.add(name(H, k, b) + " was taken off on one device and changed on the other - it is still here");
                return left;
            }
        } else {
            if (m == null) return t;
            if (t == null) return m;
        }
        if (m.equals(t) || (b != null && t.equals(b))) return m;
        if (b != null && m.equals(b)) return t;
        String[] B = b == null ? null : b.split(",", -1), M = m.split(",", -1), T = t.split(",", -1), R = M.clone();
        int nt = index(H, "note");
        String sum = file.equals("budget_log.csv") ? "amount" : file.equals("cards.csv") ? "balance" : file.equals("groceries_trips.csv") ? "eggs_have" : "";
        for (int i = 0; i < H.length; i++) {
            if (M[i].equals(T[i])) { R[i] = M[i]; continue; }
            if (B != null && M[i].equals(B[i])) { R[i] = T[i]; continue; }
            if (B != null && T[i].equals(B[i])) { R[i] = M[i]; continue; }
            R[i] = mineLater ? M[i] : T[i];
        }
        int a = sum.isEmpty() ? -1 : index(H, sum);
        boolean moved = B != null && a >= 0 && !M[a].equals(B[a]) && !T[a].equals(B[a]);
        if (file.equals("budget_log.csv") && a >= 0 && nt >= 0) money(B, M, T, R, a, nt, mineLater, o, name(H, k, m));
        else {
            if (nt >= 0 && !M[nt].equals(T[nt])) R[nt] = notes(B == null ? "" : B[nt], M[nt], T[nt], 0);
            if (moved) {
                boolean eggs = sum.equals("eggs_have");
                Long x = num(B[a]), y = num(M[a]), z = num(T[a]);
                if (x != null && y != null && z != null) {
                    long v = y + z - x;
                    if (eggs) R[a] = String.valueOf(Math.max(0, v) / 100);
                    else R[a] = two(v);
                    o.told.add(name(H, k, m) + ": changed on both devices - now " + R[a]);
                }
            } else if (!quiet) o.told.add(name(H, k, m) + " was changed on both devices - look at it once");
        }
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < R.length; i++) s.append(i == 0 ? "" : ",").append(R[i]);
        return s.toString();
    }

    private static String name(String[] H, int k, String row) {
        String[] f = row.split(",", -1);
        if (k <= 0) return row.length() > 60 ? row.substring(0, 60) : row;
        String n = f[k - 1];
        return n.isEmpty() ? f[0] : n;
    }

    static Long num(String s) {
        if (s == null || !s.matches("-?\\d{1,9}(\\.\\d{1,2})?")) return null;
        return Math.round(Double.parseDouble(s) * 100);
    }

    static String two(long c) {
        return (c < 0 ? "-" : "") + (Math.abs(c) / 100) + "." + String.format(Locale.US, "%02d", Math.abs(c) % 100);
    }

    private static boolean paid(String note) {
        return note.contains("PAID ") || note.contains("RECEIVED ") || note.contains("CAME OUT ") || note.contains("BOUGHT ");
    }

    private static void money(String[] B, String[] M, String[] T, String[] R, int a, int n, boolean mineLater, Out o, String who) {
        boolean account = M[1].equals("balance") || M[1].equals("cash") || M[1].equals("account");
        Long y = num(M[a]), z = num(T[a]), x = B == null ? null : num(B[a]);
        if (y == null || z == null || (B != null && x == null)) {
            R[n] = notes(B == null ? "" : B[n], M[n], T[n], 0);
            o.told.add(who + " was changed on both devices - look at it once");
            return;
        }
        if (!account) {
            if (B == null) {
                if (paid(M[n]) && paid(T[n]) && !M[n].equals(T[n])) {
                    R[a] = two(y + z);
                    R[n] = M[n] + " - " + T[n];
                } else R[n] = mineLater ? M[n] : T[n];
            } else if (!paid(B[n]) && paid(M[n]) && paid(T[n])) {
                R[n] = mineLater ? M[n] : T[n];
                R[a] = mineLater ? M[a] : T[a];
                o.told.add(who + " was paid on both devices - it counts once on its line. Check that it left your account only once");
                return;
            } else {
                R[a] = two(y + z - x);
                R[n] = notes(B[n], M[n], T[n], 0);
            }
            o.told.add(who + ": changed on both devices - now " + R[a]);
            return;
        }
        if (B == null) {
            R[a] = mineLater ? M[a] : T[a];
            R[n] = mineLater ? M[n] : T[n];
            o.told.add(who + " was made on both devices - now " + R[a] + ", check it");
            return;
        }
        String bn = B[n], join = " - ";
        boolean ends = M[n].startsWith(bn) && T[n].startsWith(bn);
        List<String> pm = pieces(ends ? M[n].substring(bn.length()) : ""), pt = pieces(ends ? T[n].substring(bn.length()) : "");
        twice(pm, pt, o);
        int rm = reading(pm), rt = reading(pt);
        if (ends && (rm >= 0 || rt >= 0)) {
            boolean fromMine = rt < 0 || (rm >= 0 && when(pm.get(rm), READING) >= when(pt.get(rt), READING));
            List<String> P = fromMine ? pm : pt, Q = fromMine ? pt : pm;
            long at = when(P.get(fromMine ? rm : rt), READING), v = fromMine ? y : z;
            StringBuilder early = new StringBuilder(), late = new StringBuilder();
            for (String q : Q) {
                long w = when(q, WHEN), c = change(q);
                if (w > at && reading(Arrays.asList(q)) < 0) {
                    late.append(join).append(rechain(q, v));
                    v += c;
                } else early.append(join).append(q);
            }
            StringBuilder s = new StringBuilder(bn).append(early);
            for (String p : P) s.append(join).append(p);
            R[n] = clean(s.append(late).toString());
            R[a] = two(v);
        } else {
            R[a] = two(y + z - x);
            R[n] = notes(bn, M[n], T[n], y - x);
        }
        o.told.add(who + ": money moved on both devices - now " + R[a]);
    }

    private static String clean(String s) {
        return s.startsWith(" - ") ? s.substring(3) : s;
    }

    static List<String> pieces(String tail) {
        List<String> L = new ArrayList<String>();
        String s = clean(tail);
        while (!s.isEmpty()) {
            int i = s.indexOf(" - Ratio Vitae - ");
            if (i < 0) { L.add(s); break; }
            L.add(s.substring(0, i + 14));
            s = s.substring(i + 17);
        }
        return L;
    }

    private static int reading(List<String> P) {
        int at = -1;
        for (int i = 0; i < P.size(); i++) if (READING.matcher(P.get(i)).find()) at = i;
        return at;
    }

    private static long when(String p, Pattern pat) {
        Matcher m = pat.matcher(p);
        if (!m.find()) return Long.MAX_VALUE;
        int g = pat == READING ? 1 : 0;
        int mon = MONTHS.indexOf(m.group(1 + g)) / 3, h = Integer.parseInt(m.group(3 + g)) % 12 + (m.group(5 + g).equals("PM") ? 12 : 0);

        long v = ((mon + 6) % 12) * 44640L + Integer.parseInt(m.group(2 + g)) * 1440L + h * 60L + Integer.parseInt(m.group(4 + g));
        return v;
    }

    private static long change(String p) {
        Matcher m = CHAIN.matcher(p);
        long c = 0;
        while (m.find()) c += num(m.group(2)) - num(m.group(1));
        return c;
    }

    private static String rechain(String p, long from) {
        Matcher m = CHAIN.matcher(p);
        if (!m.find()) return p;
        long a = num(m.group(1));
        return shift(p, from - a);
    }

    static String shift(String p, long by) {
        if (by == 0) return p;
        Matcher m = CHAIN.matcher(p);
        StringBuffer s = new StringBuffer();
        while (m.find()) m.appendReplacement(s, "(" + two(num(m.group(1)) + by) + " -> " + two(num(m.group(2)) + by) + ")");
        return m.appendTail(s).toString();
    }

    private static void twice(List<String> P, List<String> Q, Out o) {
        for (String p : P) {
            Matcher m = WHAT.matcher(p);
            if (!m.find()) continue;
            for (String q : Q) {
                Matcher n = WHAT.matcher(q);
                if (n.find() && n.group(1).equals(m.group(1)) && !p.equals(q))
                    o.told.add(0, m.group(1) + " is in from both devices - if it was one, take one off in Activity");
            }
        }
    }

    static String notes(String base, String mine, String theirs, long shiftTheirs) {
        if (mine.equals(theirs) || theirs.equals(base)) return mine;
        if (mine.equals(base)) return theirs;
        if (base.isEmpty()) return mine + " - " + theirs;
        List<String> b = Arrays.asList(base.split(" - ", -1)), m = Arrays.asList(mine.split(" - ", -1)), t = Arrays.asList(theirs.split(" - ", -1));
        int[] im = match(b, m), it = match(b, t);
        List<String> out = new ArrayList<String>();
        int pm = 0, pt = 0;
        for (int i = 0; i <= b.size(); i++) {
            int em = i == b.size() ? m.size() : im[i], et = i == b.size() ? t.size() : it[i];
            if (i < b.size() && (em < 0 || et < 0)) continue;
            List<String> am = new ArrayList<String>(m.subList(pm, em)), at = new ArrayList<String>(t.subList(pt, et));

            for (int j = 0; j < b.size(); j++) {
                if (im[j] >= pm && im[j] < em && it[j] < 0) am.set(im[j] - pm, null);
                if (it[j] >= pt && it[j] < et && im[j] < 0) at.set(it[j] - pt, null);
            }
            am.removeAll(Collections.singleton(null));
            at.removeAll(Collections.singleton(null));
            out.addAll(am);
            if (!at.equals(am)) for (String s : at) out.add(shift(s, shiftTheirs));
            if (i < b.size()) out.add(b.get(i));
            pm = em + 1;
            pt = et + 1;
        }
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < out.size(); i++) s.append(i == 0 ? "" : " - ").append(out.get(i));
        return s.toString();
    }

    private static int[] match(List<String> b, List<String> x) {
        int n = b.size(), k = x.size(), p = 0;
        int[] at = new int[n];
        Arrays.fill(at, -1);
        while (p < n && p < k && b.get(p).equals(x.get(p))) { at[p] = p; p++; }
        int[][] L = new int[n - p + 1][k - p + 1];
        for (int i = n - 1; i >= p; i--)
            for (int j = k - 1; j >= p; j--)
                L[i - p][j - p] = b.get(i).equals(x.get(j)) ? L[i - p + 1][j - p + 1] + 1 : Math.max(L[i - p + 1][j - p], L[i - p][j - p + 1]);
        for (int i = p, j = p; i < n && j < k; ) {
            if (b.get(i).equals(x.get(j))) { at[i] = j; i++; j++; }
            else if (L[i - p + 1][j - p] >= L[i - p][j - p + 1]) i++;
            else j++;
        }
        return at;
    }

    private static void doses(String[] H, Map<String, String> b, Map<String, String> m, Map<String, String> t, Out o) {
        int d = index(H, "date"), md = index(H, "medication");
        if (d < 0 || md < 0) return;
        Set<String> mine = new HashSet<String>();
        List<String> both = new ArrayList<String>();
        for (Map.Entry<String, String> e : m.entrySet()) if (!b.containsKey(e.getKey()) && !t.containsKey(e.getKey())) {
            String[] f = e.getValue().split(",", -1);
            mine.add(f[d] + "," + f[md]);
        }
        for (Map.Entry<String, String> e : t.entrySet()) if (!b.containsKey(e.getKey()) && !m.containsKey(e.getKey())) {
            String[] f = e.getValue().split(",", -1);
            if (mine.contains(f[d] + "," + f[md]) && !both.contains(f[md])) both.add(f[md]);
        }
        if (!both.isEmpty()) {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < both.size(); i++) s.append(i == 0 ? "" : ", ").append(both.get(i));
            o.told.add(0, "Pills logged on both devices for the same day: " + s + " - if it was one set, undo one on Health");
        }
    }
}
