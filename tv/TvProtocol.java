package cn.qsd.tv;

import android.content.SharedPreferences;
import android.os.SystemClock;
import org.json.JSONException;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** The 0.15 phone protocol, with TV identity and binding stored in the Android app. */
final class TvProtocol {
    static final int PORT = 18765;
    private static final int MAX_PHOTO = 128 * 1024;
    private static final int MAX_CLIP = 384 * 1024;
    static final int MAX_PACKET = 2 * 4 * ((MAX_PHOTO + 2) / 3 + (MAX_CLIP + 2) / 3) + 4096;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SharedPreferences prefs;
    private final String tv;
    private String secret, pin;
    private boolean ready;
    private Runnable changed;
    synchronized void onChange(Runnable listener) { changed = listener; }
    private void notifyChange() { if (changed != null) changed.run(); }
    private long last = -1;
    private final LinkedHashMap<String, Long> tickets = new LinkedHashMap<>();
    private final LinkedHashMap<String, Long> seen = new LinkedHashMap<>();
    private final LinkedHashMap<String, ArrayList<Long>> failures = new LinkedHashMap<>();
    private Call call;

    static final class Call {
        final String id, name, action;
        final int type;
        final boolean speech;
        final byte[] photo, clip;
        final long until;
        Call(String id, String name, String action, int type, boolean speech, byte[] photo, byte[] clip, long until) {
            this.id = id; this.name = name; this.action = action; this.type = type; this.speech = speech;
            this.photo = photo; this.clip = clip; this.until = until;
        }
        Call renew(long until) { return new Call(id, name, action, type, speech, photo, clip, until); }
    }

    static final class ViewState {
        final boolean paired;
        final String pin;
        final long age;
        final Call call;
        ViewState(boolean paired, String pin, long age, Call call) {
            this.paired = paired; this.pin = pin; this.age = age; this.call = call;
        }
    }

    static final class Response {
        final int code;
        final String body;
        Response(int code, String body) { this.code = code; this.body = body; }
    }

    TvProtocol(SharedPreferences prefs) {
        this.prefs = prefs;
        String identity = prefs.getString("tv", "");
        secret = prefs.getString("secret", "");
        if (!identity.matches("[0-9a-f]{32}")) {
            identity = randomHex(16);
            secret = "";
            if (!prefs.edit().putString("tv", identity).putString("secret", secret).commit()) {
                throw new IllegalStateException("Could not store TV identity");
            }
        }
        if (!secret.matches("([0-9a-f]{64})?")) throw new IllegalStateException("Invalid saved TV binding");
        tv = identity;
        pin = newPin();
    }

    private static String randomHex(int count) {
        byte[] bytes = new byte[count]; RANDOM.nextBytes(bytes); return hex(bytes);
    }
    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte value : bytes) result.append(Integer.toHexString(256 + (value & 255)).substring(1));
        return result.toString();
    }
    private static byte[] unhex(String value) {
        byte[] result = new byte[value.length() / 2];
        for (int i = 0; i < result.length; i++) result[i] = (byte) Integer.parseInt(value.substring(2*i, 2*i+2), 16);
        return result;
    }
    private static String newPin() { return String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1000000)); }
    private static long now() { return SystemClock.elapsedRealtime(); }
    private static boolean equal(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
    }
    private static Response reply(int code) { return new Response(code, "{}"); }
    private String sign(String prefix, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(unhex(secret), "HmacSHA256"));
            mac.update(prefix.getBytes(StandardCharsets.US_ASCII));
            return hex(mac.doFinal(data));
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    private static final byte[] EMPTY = new byte[0];

    synchronized void setReady(boolean value) { ready = value; }
    synchronized ViewState state() {
        long time = now();
        expire(time);
        return new ViewState(!secret.isEmpty(), secret.isEmpty() ? pin : "", last < 0 ? -1 : (time - last) / 1000, call);
    }
    synchronized String discovery(String query) {
        return !secret.isEmpty() && query.equals("QSD15?" + tv) ? "QSD15!" + tv : null;
    }
    synchronized boolean forget() { return save(""); }
    synchronized void dismiss(String id) {
        if (call != null && call.id.equals(id)) {
            call = null;
            remember(id, now());
            notifyChange();
        }
    }

    private boolean save(String key) {
        if (!prefs.edit().putString("secret", key).commit()) return false;
        secret = key;
        pin = newPin();
        tickets.clear(); seen.clear(); failures.clear(); call = null; last = -1;
        notifyChange();
        return true;
    }

    synchronized Response request(String route, Map<String, String> headers, byte[] body, String peer) {
        if (headers.containsKey("origin")) return reply(403);
        long time = now();
        expire(time);
        String proof = headers.getOrDefault("x-qsd", "");
        String nonce = headers.getOrDefault("x-nonce", "");
        if (route.equals("/pair")) {
            if (!secret.isEmpty()) return reply(409);
            if (!failures.containsKey(peer) && failures.size() >= 256) return reply(429);
            ArrayList<Long> attempts = failures.computeIfAbsent(peer, ignored -> new ArrayList<>());
            attempts.removeIf(value -> value <= time - 60000);
            if (attempts.size() >= 12) return reply(429);
            if (!equal(pin, proof)) { attempts.add(time); return reply(403); }
            if (!save(randomHex(32))) return reply(500);
            last = time;
            return new Response(200, tv + "." + secret + ".");
        }
        if (!route.equals("/check") && !route.equals("/event") && !route.equals("/unpair")) return reply(403);
        if (!tv.equals(headers.getOrDefault("x-tv", ""))) return reply(404);
        if (route.equals("/check")) {
            if (secret.isEmpty() || !nonce.matches("[0-9a-f]{32}") || !equal(sign("check:" + nonce, EMPTY), proof)) return reply(410);
            tickets.values().removeIf(value -> value <= time);
            if (tickets.size() >= 256) tickets.remove(tickets.keySet().iterator().next());
            String ticket = randomHex(16);
            tickets.put(ticket, time + 12000);
            String value = ticket + (ready ? ".ready" : ".closed");
            last = time;
            return new Response(200, value + "." + sign("tv:" + nonce + ":" + value, EMPTY));
        }
        if (secret.isEmpty() || tickets.getOrDefault(nonce, 0L) <= time ||
            !equal(sign(route + ":" + nonce + ":", body), proof)) return reply(403);
        tickets.remove(nonce);
        if (route.equals("/unpair")) return reply(save("") ? 200 : 500);
        try {
            event(new JSONObject(new String(body, StandardCharsets.UTF_8)), time);
            notifyChange();
            return reply(200);
        } catch (JSONException | IllegalArgumentException e) { return reply(400); }
    }

    private void expire(long time) {
        if (call != null && call.until <= time) call = null;
        seen.values().removeIf(value -> value <= time);
        Iterator<ArrayList<Long>> errors = failures.values().iterator();
        while (errors.hasNext()) {
            ArrayList<Long> values = errors.next();
            values.removeIf(value -> value <= time - 60000);
            if (values.isEmpty()) errors.remove();
        }
    }

    private void remember(String id, long time) {
        if (!seen.containsKey(id) && seen.size() >= 8192) seen.remove(seen.keySet().iterator().next());
        seen.put(id, time + 120000);
    }

    private static byte[] media(JSONObject data, String field, int maximum) {
        Object encoded = data.opt(field);
        if (!(encoded instanceof String) || ((String) encoded).length() > 4 * ((maximum + 2) / 3)) return null;
        try {
            byte[] raw = Base64.getDecoder().decode((String) encoded);
            if (raw.length > maximum) return null;
            if (field.equals("photo")) return raw.length >= 3 && (raw[0] & 255) == 255 &&
                (raw[1] & 255) == 216 && (raw[2] & 255) == 255 ? raw : null;
            return raw.length >= 8 && raw[4] == 'f' && raw[5] == 't' && raw[6] == 'y' && raw[7] == 'p' ? raw : null;
        } catch (IllegalArgumentException badData) { return null; }
    }

    private void event(JSONObject data, long time) throws JSONException {
        String action = data.getString("action");
        if (action.equals("ping") || action.equals("phonePing") || action.equals("familyPing") || action.equals("loopPing")) {
            last = time; return;
        }
        Object rawId = data.get("id");
        if (!(rawId instanceof String) || !((String) rawId).matches("[a-zA-Z0-9-]{1,64}")) throw new IllegalArgumentException();
        String id = (String) rawId;
        switch (action) {
            case "stillRinging":
                if (call != null && call.id.equals(id) && call.action.equals("ring")) {
                    call = call.renew(Math.max(call.until, time + 15000)); remember(id, time); last = time;
                }
                return;
            case "end":
                if (call != null && call.id.equals(id)) call = null;
                break;
            case "ring": case "test":
                Object rawName = data.get("name"), rawType = data.get("type"), rawSpeech = data.get("speech");
                if (!(rawName instanceof String) || !(rawType instanceof Integer) || !(rawSpeech instanceof Boolean)) throw new IllegalArgumentException();
                String name = (String) rawName;
                int length = name.codePointCount(0, name.length()), type = (Integer) rawType;
                if (length < 1 || length > 16 || type < 1 || type > 3) throw new IllegalArgumentException();
                if (seen.containsKey(id) || (action.equals("test") && call != null && call.action.equals("ring"))) return;
                boolean speech = (Boolean) rawSpeech;
                byte[] photo = media(data, "photo", MAX_PHOTO), clip = speech ? media(data, "clip", MAX_CLIP) : null;
                long duration = action.equals("test") ? (clip == null ? 8000 : 32000) : 60000;
                call = new Call(id, name, action, type, speech, photo, clip, time + duration);
                break;
            default: throw new IllegalArgumentException();
        }
        last = time;
        remember(id, time);
    }
}
