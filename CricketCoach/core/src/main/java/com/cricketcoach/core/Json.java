package com.cricketcoach.core;

import java.util.HashMap;
import java.util.Map;

/** Minimal parser for the flat JSON objects this app exchanges between watch and phone. */
public final class Json {
    private Json() {}
    public static final class Obj {
        final Map<String, Object> m = new HashMap<>();
        public String str(String k, String d) { Object v = m.get(k); return v instanceof String ? (String) v : d; }
        public double num(String k, double d) { Object v = m.get(k); return v instanceof Double ? (Double) v : d; }
        public boolean bool(String k, boolean d) { Object v = m.get(k); return v instanceof Boolean ? (Boolean) v : d; }
    }
    public static Obj parse(String s) {
        Obj o = new Obj(); int i = s.indexOf('{') + 1, n = s.length();
        while (i < n) {
            while (i < n && (Character.isWhitespace(s.charAt(i)) || s.charAt(i) == ',')) i++;
            if (i >= n || s.charAt(i) == '}') break;
            int[] p = {i}; String key = readString(s, p); i = p[0];
            while (s.charAt(i) != ':') i++; i++;
            while (Character.isWhitespace(s.charAt(i))) i++;
            char c = s.charAt(i);
            if (c == '"') { p[0] = i; o.m.put(key, readString(s, p)); i = p[0]; }
            else {
                int j = i; while (j < n && ",}".indexOf(s.charAt(j)) < 0) j++;
                String tok = s.substring(i, j).trim(); i = j;
                if (tok.equals("true") || tok.equals("false")) o.m.put(key, Boolean.valueOf(tok));
                else if (!tok.equals("null")) o.m.put(key, Double.valueOf(tok));
            }
        }
        return o;
    }
    private static String readString(String s, int[] p) {
        int i = s.indexOf('"', p[0]) + 1; StringBuilder b = new StringBuilder();
        while (s.charAt(i) != '"') { char c = s.charAt(i); if (c == '\\') { i++; c = s.charAt(i); } b.append(c); i++; }
        p[0] = i + 1; return b.toString();
    }
}
