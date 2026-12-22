package com.byd.waze.diagnostic;

import android.app.Activity;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Separate-process manual diagnostics. It never launches or stops the Waze main process. */
public final class DiagnosticActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private TextView summary;
    private Button refresh, export;
    private volatile String report;
    @Override public void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); layout.setPadding(24, 18, 24, 18);
        TextView title = new TextView(this); title.setText("Diagnostic Waze — USB"); title.setTextSize(24); layout.addView(title);
        TextView help = new TextView(this);
        help.setText("Si Waze refuse de s’ouvrir : gardez cet état, actualisez puis enregistrez le rapport avant de forcer l’arrêt. Ce diagnostic n’ouvre pas Waze et n’accède pas aux coordonnées GPS ou au compte.");
        layout.addView(help);
        refresh = new Button(this); refresh.setText("Actualiser le rapport"); layout.addView(refresh); refresh.setOnClickListener(v -> capture());
        export = new Button(this); export.setText("Enregistrer dans Téléchargements"); layout.addView(export); export.setEnabled(false); export.setOnClickListener(v -> save());
        summary = new TextView(this); summary.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this); scroll.addView(summary); layout.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(layout); capture();
    }
    private void busy(boolean value) { refresh.setEnabled(!value); export.setEnabled(!value && report != null); }
    private void capture() {
        busy(true); summary.setText("Lecture des informations de Waze…");
        worker.execute(() -> {
            try {
                JSONObject result = DiagnosticData.collect(this); report = result.toString(2);
                JSONObject live = result.getJSONObject("liveWazeProcess");
                String status = "captured".equals(live.optString("status"))
                        ? "Processus Waze présent : " + live.optInt("pid") + ". État Java lu sans solliciter son interface."
                        : "Processus Waze absent ou réponse indisponible. L’historique disponible sera inclus dans le rapport.";
                runOnUiThread(() -> { if (!isDestroyed()) { summary.setText(status + "\n\nEnregistrez le rapport, puis copiez le fichier depuis Téléchargements/Waze-diagnostic sur votre clé USB.\n\nLimites : pas de journal Android global ni de pile native. Une pile Java seule ne prouve pas un blocage."); busy(false); } });
            } catch (Exception failure) {
                report = null;
                runOnUiThread(() -> { if (!isDestroyed()) { summary.setText("Lecture impossible : " + failure.getClass().getSimpleName()); busy(false); } });
            }
        });
    }
    private void save() {
        final String current = report;
        if (current == null) return;
        busy(true);
        worker.execute(() -> {
            Uri uri = null;
            try {
                String name = "Waze-diagnostic-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + "-" + UUID.randomUUID().toString().substring(0, 6) + ".json";
                ContentValues values = new ContentValues(); values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "application/json"); values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Waze-diagnostic"); values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new IllegalStateException("Download provider unavailable");
                try (OutputStream stream = getContentResolver().openOutputStream(uri)) {
                    if (stream == null) throw new IllegalStateException("Download stream unavailable");
                    stream.write(current.getBytes(StandardCharsets.UTF_8));
                }
                values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                if (getContentResolver().update(uri, values, null, null) != 1) throw new IllegalStateException("Download publication failed");
                runOnUiThread(() -> { if (!isDestroyed()) { summary.setText("Rapport enregistré : Téléchargements/Waze-diagnostic/" + name + "\n\nVous pouvez maintenant forcer l’arrêt de Waze si nécessaire. Copiez le rapport sur la clé USB."); busy(false); } });
            } catch (Exception failure) {
                if (uri != null) try { getContentResolver().delete(uri, null, null); } catch (Exception ignored) {}
                runOnUiThread(() -> { if (!isDestroyed()) { summary.setText("Enregistrement impossible : " + failure.getClass().getSimpleName()); busy(false); } });
            }
        });
    }
    @Override public void onDestroy() { worker.shutdownNow(); super.onDestroy(); }
}
