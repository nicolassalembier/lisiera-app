package fr.lisiera.app;
import android.app.NotificationManager;
import android.content.Context;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
/** Reglages des notifications du fil (son ou vibration seule, lecture a voix haute) et retrait de la notification au retour dans l'application. */
@CapacitorPlugin(name = "LisieraFeed")
public class LisieraFeedPlugin extends Plugin {
    @Override
    protected void handleOnResume() {
        try {
            NotificationManager nm = (NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(LisieraFeedNotifier.ID);
        } catch (Exception e) {
            // sans importance
        }
    }
    /** sound : true = son, false = vibration seule (et pas de voix) ; voice : off | chef | tout (vide = inchange) */
    @PluginMethod
    public void prefs(PluginCall call) {
        Boolean s = call.getBoolean("sound", true);
        LisieraFeedNotifier.sound = s == null || s.booleanValue();
        String v = call.getString("voice", null);
        if (v != null && v.length() > 0) {
            LisieraFeedNotifier.voice = ("off".equals(v) || "chef".equals(v)) ? v : "tout";
        }
        call.resolve();
    }
}
