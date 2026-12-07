package fr.lisiera.app;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
/**
 * Notifications du fil de battue quand l'application n'est pas affichee (ecran eteint, autre application).
 * Appele par LisieraTrackerService apres chaque reponse du serveur a l'envoi de position : quand le numero
 * de version du fil (feed_rev) ou du gibier (game_rev) change, on demande les nouveaux elements (feed_peek),
 * on notifie, puis on les LIT A VOIX HAUTE (GuideVoice, meme voix que le guidage, dans l'oreillette).
 * La lecture suit les memes regles que la page (voir vcFeedSentence et vcMarkSentence dans app.html).
 */
final class LisieraFeedNotifier {
    /** son active (cloche du fil) : sinon vibration seule, et pas de voix */
    static volatile boolean sound = true;
    /** off | chef | tout : reglage "lecture a voix haute" de la page (voir LisieraFeedPlugin.prefs) */
    static volatile String voice = "tout";
    static final int ID = 4741;
    private static final String CH = "lisiera_feed";
    private static final String CH_Q = "lisiera_feed_q";
    private static final int SAY_MAX = 3;
    private static final long FIX_MAX_AGE_MS = 120000L;
    private static final String[] CARD_AT = {
        "au nord", "au nord-est", "\u00e0 l\u2019est", "au sud-est", "au sud", "au sud-ouest", "\u00e0 l\u2019ouest", "au nord-ouest"
    };
    private static final HashMap<String, String> SP = new HashMap<String, String>();
    private static final HashMap<String, String> SX = new HashMap<String, String>();
    static {
        SP.put("sanglier", "Sanglier");
        SP.put("chevreuil", "Chevreuil");
        SP.put("cerf", "Cerf");
        SP.put("daim", "Daim");
        SP.put("mouflon", "Mouflon");
        SP.put("chamois", "Chamois");
        SP.put("renard", "Renard");
        SP.put("lievre", "Li\u00e8vre");
        SP.put("lapin", "Lapin");
        SP.put("faisan", "Faisan");
        SP.put("perdrix", "Perdrix");
        SP.put("blaireau", "Blaireau");
        SP.put("becasse", "B\u00e9casse");
        SP.put("pigeon", "Pigeon");
        SP.put("grive", "Grive, merle");
        SP.put("canard", "Canard");
        SP.put("oie", "Oie");
        SP.put("corvide", "Corvid\u00e9");
        SP.put("mustelide", "Fouine, martre");
        SP.put("ragondin", "Ragondin");
        SP.put("autre", "Autre gibier");
        SP.put("becassine", "B\u00e9cassine");
        SP.put("raton", "Raton laveur");

        SX.put("sanglier|m", "M\u00e2le");
        SX.put("sanglier|f", "Laie");
        SX.put("sanglier|j", "Marcassin");
        SX.put("chevreuil|m", "Brocard");
        SX.put("chevreuil|f", "Chevrette");
        SX.put("chevreuil|j", "Chevrillard");
        SX.put("cerf|m", "Cerf");
        SX.put("cerf|f", "Biche");
        SX.put("cerf|j", "Faon");
        SX.put("daim|m", "Daim");
        SX.put("daim|f", "Daine");
        SX.put("daim|j", "Faon");
        SX.put("mouflon|m", "B\u00e9lier");
        SX.put("mouflon|f", "Brebis");
        SX.put("mouflon|j", "Agneau");
        SX.put("chamois|m", "Bouc");
        SX.put("chamois|f", "Ch\u00e8vre");
        SX.put("chamois|j", "Cabri");
        SX.put("renard|m", "M\u00e2le");
        SX.put("renard|f", "Renarde");
        SX.put("renard|j", "Renardeau");
        SX.put("lievre|m", "Bouquin");
        SX.put("lievre|f", "Hase");
        SX.put("lievre|j", "Levraut");
        SX.put("lapin|m", "M\u00e2le");
        SX.put("lapin|f", "Lapine");
        SX.put("lapin|j", "Lapereau");
        SX.put("faisan|m", "Coq");
        SX.put("faisan|f", "Poule");
        SX.put("faisan|j", "Faisandeau");
        SX.put("perdrix|m", "M\u00e2le");
        SX.put("perdrix|f", "Femelle");
        SX.put("perdrix|j", "Perdreau");
        SX.put("canard|m", "Canard");
        SX.put("canard|f", "Cane");
        SX.put("canard|j", "Caneton");
        SX.put("oie|m", "Jars");
        SX.put("oie|f", "Oie");
        SX.put("oie|j", "Oison");
        SX.put("pigeon|j", "Pigeonneau");
    }
    private final Service svc;
    private String curCode = "";
    private long lastRev = Long.MIN_VALUE;
    private long lastId = -1;
    private long lastGRev = Long.MIN_VALUE;
    private long lastGid = -1;
    private boolean gameOff = false;
    LisieraFeedNotifier(Service svc) {
        this.svc = svc;
    }
    /** Appele depuis le thread reseau du service, avec la reponse d'un envoi de position (me = derniere position connue, ou null). */
    void onPing(JSONObject jr, String pingUrl, String code, String token, boolean visible, Location me) {
        try {
            if (code == null || token == null || pingUrl == null) return;
            if (!code.equals(curCode)) {
                curCode = code;
                lastRev = Long.MIN_VALUE;
                lastId = -1;
                lastGRev = Long.MIN_VALUE;
                lastGid = -1;
                gameOff = false;
            }
            JSONObject b = jr.optJSONObject("battue");
            if (b == null) return;
            boolean feedOn = b.optInt("feed_on", 0) >= 1;
            long rev = b.optLong("feed_rev", -1L);
            long grev = b.optLong("game_rev", -1L);
            boolean feedNew = feedOn && rev >= 0 && !(lastId >= 0 && rev == lastRev);
            boolean gameNew = !gameOff && grev >= 0 && !(lastGid >= 0 && grev == lastGRev);
            if (!feedNew && !gameNew) return;
            JSONObject r = peek(pingUrl, code, token, lastId, lastGid);
            if (r == null) return;
            JSONArray notes = null;
            JSONArray gnotes = null;
            if (feedOn && rev >= 0) {
                notes = r.optJSONArray("notes");
                lastRev = rev;
                lastId = r.optLong("max", 0L);
            }
            if (grev >= 0) {
                if (r.has("gmax")) {
                    gnotes = r.optJSONArray("gnotes");
                    lastGRev = grev;
                    lastGid = r.optLong("gmax", 0L);
                } else {
                    gameOff = true; // serveur sans lecture du gibier : on ne redemande pas a chaque envoi
                }
            }
            if (visible) return; // la page est affichee : c'est elle qui notifie et qui parle
            JSONObject mj = jr.optJSONObject("me");
            boolean obs = mj != null && "observateur".equals(mj.optString("role", "poste"));
            if (notes != null && notes.length() > 0) {
                try {
                    show(notes);
                } catch (Throwable t) {
                    // notification impossible : la lecture ci-dessous reste possible
                }
            }
            try {
                speak(notes, gnotes, obs ? null : me);
            } catch (Throwable t) {
                // pas de voix : la notification a deja ete affichee
            }
        } catch (Throwable t) {
            // jamais d'erreur visible : la position continue d'etre envoyee
        }
    }
    private JSONObject peek(String pingUrl, String code, String token, long since, long gsince) throws Exception {
        String base = pingUrl;
        int q = base.indexOf('?');
        if (q >= 0) base = base.substring(0, q);
        if (base.length() == 0) return null;
        JSONObject p = new JSONObject();
        p.put("code", code);
        p.put("token", token);
        p.put("since", since);
        p.put("gsince", gsince);
        HttpURLConnection c = (HttpURLConnection) new URL(base + "?a=feed_peek").openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            byte[] data = p.toString().getBytes("UTF-8");
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.close();
            if (c.getResponseCode() != 200) return null;
            InputStream is = c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            JSONObject r = new JSONObject(bos.toString("UTF-8"));
            return r.has("error") ? null : r;
        } finally {
            c.disconnect();
        }
    }
    private void show(JSONArray notes) throws Exception {
        int top = 0;
        JSONObject best = null;
        for (int i = 0; i < notes.length(); i++) {
            JSONObject n = notes.getJSONObject(i);
            int l = n.optInt("lvl", 1);
            if (l >= top) {
                top = l;
                best = n;
            }
        }
        if (best == null) return;
        String title = best.optString("title", "Lisiera");
        String text = best.optString("text", "");
        int others = notes.length() - 1;
        if (others > 0) text = text + " (+" + others + " autre" + (others > 1 ? "s" : "") + ")";
        notifyUser(top, title, text);
    }
    @SuppressWarnings("deprecation")
    private void notifyUser(int lvl, String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) svc.getSystemService(Context.NOTIFICATION_SERVICE);
            boolean snd = sound;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel a = new NotificationChannel(CH, "Lisiera \u2013 fil de battue (son)", NotificationManager.IMPORTANCE_HIGH);
                a.enableVibration(false);
                nm.createNotificationChannel(a);
                NotificationChannel q = new NotificationChannel(CH_Q, "Lisiera \u2013 fil de battue (silencieux)", NotificationManager.IMPORTANCE_HIGH);
                q.enableVibration(false);
                q.setSound(null, null);
                nm.createNotificationChannel(q);
            }
            Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(svc, snd ? CH : CH_Q) : new Notification.Builder(svc);
            nb.setContentTitle(title);
            nb.setContentText(text);
            nb.setStyle(new Notification.BigTextStyle().bigText(text));
            nb.setSmallIcon(android.R.drawable.stat_notify_chat);
            nb.setAutoCancel(true);
            if (Build.VERSION.SDK_INT < 26) {
                nb.setPriority(Notification.PRIORITY_HIGH);
                if (snd) nb.setDefaults(Notification.DEFAULT_SOUND);
            }
            Intent li = svc.getPackageManager().getLaunchIntentForPackage(svc.getPackageName());
            if (li != null) {
                nb.setContentIntent(PendingIntent.getActivity(svc, 2, li, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            }
            nm.notify(ID, nb.build());
        } catch (Exception e) {
            // notification refusee : la vibration ci-dessous reste possible
        }
        try {
            Vibrator v = (Vibrator) svc.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            long[] p = lvl >= 2 ? new long[]{0, 400, 150, 400} : new long[]{0, 150};
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createWaveform(p, -1));
            } else {
                v.vibrate(p, -1);
            }
        } catch (Exception e) {
            // pas de vibreur ou permission absente
        }
    }
    /* ---------- lecture a voix haute (ecran eteint) ---------- */
    private static int rankOf(String v) {
        if ("off".equals(v)) return 0;
        if ("chef".equals(v)) return 1;
        return 2;
    }
    /** une seule phrase par envoi : les messages sont lus a la suite, au plus SAY_MAX, puis "Et N autres" */
    private void speak(JSONArray notes, JSONArray gnotes, Location me) {
        if (!sound) return;
        int rank = rankOf(voice);
        if (rank <= 0) return;
        long now = System.currentTimeMillis();
        boolean have = false;
        if (me != null) {
            long fa = now - me.getTime();
            have = fa < FIX_MAX_AGE_MS && fa > -60000L;
        }
        List<String> parts = new ArrayList<String>();
        if (notes != null) {
            for (int i = 0; i < notes.length(); i++) {
                JSONObject n = notes.optJSONObject(i);
                if (n == null) continue;
                String s = noteSentence(n, rank);
                if (s != null) parts.add(s);
            }
        }
        if (gnotes != null) {
            for (int i = 0; i < gnotes.length(); i++) {
                JSONObject g = gnotes.optJSONObject(i);
                if (g == null) continue;
                double lat = g.optDouble("lat", Double.NaN);
                double lng = g.optDouble("lng", Double.NaN);
                boolean pos = have && !Double.isNaN(lat) && !Double.isNaN(lng);
                double d = pos ? dist(me.getLatitude(), me.getLongitude(), lat, lng) : 0.0;
                double br = pos ? brg(me.getLatitude(), me.getLongitude(), lat, lng) : 0.0;
                String s = gameSentence(g.optString("k", ""), g.optString("s", "x"), g.optString("st", ""), g.optInt("nb", 0), g.optString("fn", ""), g.optString("cn", ""), pos, d, br, rank);
                if (s != null) parts.add(s);
            }
        }
        if (parts.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size() && i < SAY_MAX; i++) {
            if (i > 0) sb.append(' ');
            sb.append(endSentence(parts.get(i)));
        }
        int more = parts.size() - SAY_MAX;
        if (more > 0) sb.append(" Et ").append(more).append(more > 1 ? " autres messages." : " autre message.");
        GuideVoice.speakAdd(svc, sb.toString());
    }
    /** chaque message se termine par un point : la voix marque une pause entre deux messages */
    private static String endSentence(String s) {
        String t = s.trim();
        if (t.length() == 0) return t;
        char c = t.charAt(t.length() - 1);
        return (c == '.' || c == '!' || c == '?' || c == '\u2026') ? t : t + ".";
    }
    /** serveur recent : kind, key, imp, fn, body ; ancien serveur : titre et texte de la notification */
    private static String noteSentence(JSONObject n, int rank) {
        String kind = n.optString("kind", "");
        if (kind.length() == 0) {
            int sl = n.optInt("lvl", 1) >= 2 ? 1 : 2;
            if (sl > rank) return null;
            String t = n.optString("title", "");
            String x = n.optString("text", "");
            String s = (t + (t.length() > 0 && x.length() > 0 ? ". " : "") + x).trim();
            return s.length() == 0 ? null : s;
        }
        return feedSentence(kind, n.optString("key", ""), n.optBoolean("imp", false), n.optString("fn", ""), n.optString("body", ""), rank);
    }
    /* ---------- phrases : memes regles que la page (vcFeedSentence, vcMarkSentence) ---------- */
    /** rank : 1 = annonces du chef, 2 = tout */
    static String feedSentence(String kind, String key, boolean imp, String name, String body, int rank) {
        if (rank < 1) return null;
        String nm = first(name);
        if (nm.length() == 0) nm = "Un participant";
        boolean all = rank >= 2;
        if ("announce".equals(kind)) {
            String b = clip(body, 200);
            if (b.length() == 0) return null;
            return (imp ? "Attention. " : "") + "Annonce de " + nm + " : " + b;
        }
        if ("text".equals(kind)) {
            String b = clip(body, 200);
            return (all && b.length() > 0) ? nm + " : " + b : null;
        }
        if ("photo".equals(kind)) {
            return all ? nm + " a envoy\u00e9 une photo." : null;
        }
        if ("quick".equals(kind)) {
            if ("help".equals(key)) return nm + " a besoin du chef.";
            if ("move".equals(key)) return nm + " change de poste.";
            if (!all) return null;
            if ("late".equals(key)) return nm + " arrive en retard.";
            if ("place".equals(key)) return nm + " est en place.";
            if ("done".equals(key)) return nm + " : fin de traque.";
        }
        return null;
    }
    /** pos : position de l'utilisateur connue (d en metres, brg en degres depuis lui vers l'animal) */
    static String gameSentence(String k, String s, String st, int nb, String who, String custom, boolean pos, double d, double brg, int rank) {
        String stt = stateWord(st);
        if (stt == null || rank < 1) return null;
        if (rank < 2 && !"tire".equals(st) && !"blesse".equals(st)) return null;
        String w = first(who);
        if (w.length() == 0) w = "Un participant";
        String label = null;
        if (s != null && s.length() > 0 && !"x".equals(s)) label = sexWord(k, s);
        if (label == null || label.length() == 0) {
            if (custom != null && custom.trim().length() > 0) label = custom.trim();
            else {
                label = SP.get(k);
                if (label == null) label = "animal";
            }
        }
        label = label.toLowerCase(Locale.FRANCE);
        if (nb > 1) label = nb + " " + label + (endsWithSX(label) ? "" : "s");
        StringBuilder sb = new StringBuilder(cap(label)).append(", ").append(stt).append(" par ").append(w);
        if (pos && d <= 1000.0) {
            sb.append(", \u00e0 ").append(roundDist(d)).append(" m\u00e8tres ").append(CARD_AT[cardIdx(brg)]);
        }
        return sb.append('.').toString();
    }
    private static String stateWord(String st) {
        if ("vu".equals(st)) return "vu";
        if ("tire".equals(st)) return "tir\u00e9";
        if ("blesse".equals(st)) return "bless\u00e9";
        if ("tue".equals(st)) return "pr\u00e9lev\u00e9";
        return null;
    }
    private static String sexWord(String k, String s) {
        String v = SX.get(k + "|" + s);
        if (v == null) return null;
        if ("f".equals(s) || "j".equals(s) || "cerf".equals(k) || "chevreuil".equals(k)) return v;
        return null;
    }
    private static boolean endsWithSX(String s) {
        if (s.length() == 0) return false;
        char c = s.charAt(s.length() - 1);
        return c == 's' || c == 'x';
    }
    static String cap(String s) {
        if (s == null || s.length() == 0) return "";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
    static String first(String name) {
        if (name == null) return "";
        String t = name.trim();
        for (int i = 0; i < t.length(); i++) {
            if (Character.isWhitespace(t.charAt(i))) return t.substring(0, i);
        }
        return t;
    }
    static String clip(String s, int n) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > n ? t.substring(0, n - 1) + "\u2026" : t;
    }
    static String roundDist(double d) {
        if (d < 10.0) return "moins de 10";
        if (d < 100.0) return String.valueOf(Math.round(d / 10.0) * 10L);
        return String.valueOf(Math.round(d / 50.0) * 50L);
    }
    static int cardIdx(double deg) {
        long r = Math.round(deg / 45.0) % 8L;
        return (int) ((r + 8L) % 8L);
    }
    static double dist(double la1, double lo1, double la2, double lo2) {
        double rad = Math.PI / 180.0;
        double dla = (la2 - la1) * rad;
        double dlo = (lo2 - lo1) * rad;
        double sa = Math.sin(dla / 2.0);
        double so = Math.sin(dlo / 2.0);
        double h = sa * sa + Math.cos(la1 * rad) * Math.cos(la2 * rad) * so * so;
        return 2.0 * 6371000.0 * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }
    static double brg(double la1, double lo1, double la2, double lo2) {
        double rad = Math.PI / 180.0;
        double a1 = la1 * rad;
        double a2 = la2 * rad;
        double dl = (lo2 - lo1) * rad;
        double y = Math.sin(dl) * Math.cos(a2);
        double x = Math.cos(a1) * Math.sin(a2) - Math.sin(a1) * Math.cos(a2) * Math.cos(dl);
        return ((Math.atan2(y, x) / rad) + 360.0) % 360.0;
    }
}
