package ai.storyteller.craftmobile;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int OPEN_APK = 1;
    private static final long MAX_BYTES = 512L * 1024 * 1024;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Button open;
    private TextView report;

    private String message(String english, String spanish) {
        return getPackageName().endsWith(".es") ? spanish : english;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        open = new Button(this);
        open.setText(message("Open APK", "Abrir APK"));
        open.setOnClickListener(view -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("*/*");
            startActivityForResult(picker, OPEN_APK);
        });
        layout.addView(open);
        report = new TextView(this);
        report.setTextSize(17);
        report.setTextIsSelectable(true);
        report.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        report.setText(message("Select an APK to inspect its package, version and permissions.",
            "Selecciona una APK para ver su paquete, versión y permisos."));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(report);
        layout.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(layout);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != OPEN_APK || result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        open.setEnabled(false);
        report.setText(message("Reading APK…", "Leyendo APK…"));
        worker.execute(() -> {
            String details = inspect(uri);
            runOnUiThread(() -> {
                if (!isDestroyed()) {
                    report.setText(details);
                    open.setEnabled(true);
                }
            });
        });
    }

    private String inspect(Uri uri) {
        File apk = null;
        try {
            apk = File.createTempFile("inspection-", ".apk", getCacheDir());
            try (InputStream input = getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(apk)) {
                if (input == null) {
                    throw new IOException("Missing file stream");
                }
                byte[] buffer = new byte[65536];
                long total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_BYTES) {
                        return message("This APK exceeds 512 MiB.", "Esta APK supera los 512 MiB.");
                    }
                    if (Thread.currentThread().isInterrupted()) {
                        return "";
                    }
                    output.write(buffer, 0, count);
                }
            }

            PackageInfo info = getPackageManager().getPackageArchiveInfo(
                apk.getAbsolutePath(), PackageManager.GET_PERMISSIONS);
            if (info == null) {
                return message("Android could not read this APK.", "Android no pudo leer esta APK.");
            }
            String[] permissions = info.requestedPermissions;
            if (permissions != null) {
                Arrays.sort(permissions);
            }
            return message("Package", "Paquete") + "\n" + info.packageName + "\n\n"
                + message("Version", "Versión") + "\n" + info.versionName + " (" + info.getLongVersionCode() + ")\n\n"
                + message("Declared permissions", "Permisos declarados") + "\n"
                + (permissions == null || permissions.length == 0
                    ? message("None", "Ninguno")
                    : String.join("\n", permissions));
        } catch (IOException | SecurityException failure) {
            return message("The selected file could not be read.", "No se pudo leer el archivo seleccionado.");
        } finally {
            if (apk != null) {
                apk.delete();
            }
        }
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
