package de.cloudjah86.xbulkloader;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import de.cloudjah86.xbulkloader.api.AccessFactory;
import de.cloudjah86.xbulkloader.api.Credentials;
import de.cloudjah86.xbulkloader.api.Mode;
import de.cloudjah86.xbulkloader.api.ScreenName;
import de.cloudjah86.xbulkloader.api.XAccess;
import de.cloudjah86.xbulkloader.download.DownloadJob;
import de.cloudjah86.xbulkloader.download.MediaDownloader;
import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.net.HttpFetcher;
import de.cloudjah86.xbulkloader.net.JavaHttpFetcher;
import de.cloudjah86.xbulkloader.storage.MediaStoreSink;

public class MainActivity extends Activity {

    private static final String PREFS = "xbulk_prefs";
    private static final int REQ_STORAGE = 42;

    private EditText inputUser;
    private EditText inputBearer;
    private EditText inputConsumerKey;
    private EditText inputConsumerSecret;
    private EditText inputAccessToken;
    private EditText inputAccessTokenSecret;
    private Spinner spinnerMode;
    private Spinner spinnerQuality;
    private View panelBearer;
    private View panelOAuth;
    private View textExperimental;
    private Button buttonStart;
    private Button buttonCancel;
    private ProgressBar progress;
    private TextView textStatus;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancel = new AtomicBoolean(false);
    private volatile boolean running;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);

        inputUser = findViewById(R.id.inputUser);
        inputBearer = findViewById(R.id.inputBearer);
        inputConsumerKey = findViewById(R.id.inputConsumerKey);
        inputConsumerSecret = findViewById(R.id.inputConsumerSecret);
        inputAccessToken = findViewById(R.id.inputAccessToken);
        inputAccessTokenSecret = findViewById(R.id.inputAccessTokenSecret);
        spinnerMode = findViewById(R.id.spinnerMode);
        spinnerQuality = findViewById(R.id.spinnerQuality);
        panelBearer = findViewById(R.id.panelBearer);
        panelOAuth = findViewById(R.id.panelOAuth);
        textExperimental = findViewById(R.id.textExperimental);
        buttonStart = findViewById(R.id.buttonStart);
        buttonCancel = findViewById(R.id.buttonCancel);
        progress = findViewById(R.id.progress);
        textStatus = findViewById(R.id.textStatus);

        String[] modeLabels = new String[Mode.values().length];
        for (Mode m : Mode.values()) {
            modeLabels[m.ordinal()] = m.label;
        }
        spinnerMode.setAdapter(new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item, modeLabels));

        String[] qualityLabels = {
                getString(R.string.quality_original), getString(R.string.quality_ultra),
                getString(R.string.quality_large), getString(R.string.quality_medium),
                getString(R.string.quality_small)};
        spinnerQuality.setAdapter(new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item, qualityLabels));

        spinnerMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateModePanels();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        buttonStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startDownload();
            }
        });
        buttonCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancel.set(true);
                textStatus.setText(R.string.status_cancelling);
            }
        });

        loadPrefs();
        updateModePanels();
    }

    @Override
    protected void onPause() {
        super.onPause();
        savePrefs();
    }

    @Override
    protected void onDestroy() {
        cancel.set(true);
        worker.shutdownNow();
        super.onDestroy();
    }

    // ------------------------------------------------------------ UI-Zustand

    private void updateModePanels() {
        Mode mode = Mode.fromOrdinalSafe(spinnerMode.getSelectedItemPosition());
        panelBearer.setVisibility(mode == Mode.BEARER ? View.VISIBLE : View.GONE);
        panelOAuth.setVisibility(mode == Mode.OAUTH1 ? View.VISIBLE : View.GONE);
        textExperimental.setVisibility(mode.experimental ? View.VISIBLE : View.GONE);
    }

    private void setBusy(boolean busy) {
        running = busy;
        buttonStart.setEnabled(!busy);
        buttonCancel.setEnabled(busy);
        progress.setVisibility(busy ? View.VISIBLE : View.INVISIBLE);
        if (busy) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void showStatus(final String text) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                textStatus.setText(text);
            }
        });
    }

    // ------------------------------------------------------------ Start

    private void startDownload() {
        if (running) {
            return;
        }
        String screenName;
        try {
            screenName = ScreenName.normalize(inputUser.getText().toString());
        } catch (IllegalArgumentException e) {
            textStatus.setText(R.string.msg_missing_user);
            return;
        }

        Mode mode = Mode.fromOrdinalSafe(spinnerMode.getSelectedItemPosition());
        Quality quality = Quality.fromOrdinalSafe(spinnerQuality.getSelectedItemPosition());
        final Credentials creds = new Credentials(
                inputBearer.getText().toString(),
                inputConsumerKey.getText().toString(),
                inputConsumerSecret.getText().toString(),
                inputAccessToken.getText().toString(),
                inputAccessTokenSecret.getText().toString());

        String missing = creds.missingFor(mode);
        if (missing != null) {
            textStatus.setText(getString(R.string.msg_error, missing));
            return;
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }

        savePrefs();
        cancel.set(false);
        setBusy(true);
        textStatus.setText(R.string.status_lookup);
        progress.setIndeterminate(true);

        final String account = screenName;
        final Mode finalMode = mode;
        final Quality finalQuality = quality;
        final Context appContext = getApplicationContext();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                runJob(appContext, finalMode, creds, finalQuality, account);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            textStatus.setText(granted ? R.string.msg_storage_permission : R.string.msg_storage_denied);
        }
    }

    // ------------------------------------------------------------ Hintergrund-Job

    private void runJob(Context appContext, Mode mode, Credentials creds, Quality quality, String account) {
        HttpFetcher http = new JavaHttpFetcher();
        try {
            XAccess access = AccessFactory.create(mode, creds, quality, http);
            MediaStoreSink sink = new MediaStoreSink(appContext, account);
            DownloadJob.Result result = DownloadJob.run(access, account, sink,
                    new MediaDownloader(http),
                    new DownloadJob.Phase() {
                        @Override
                        public void onPhase(String text) {
                            showStatus(text);
                        }
                    },
                    new MediaDownloader.Listener() {
                        @Override
                        public void onStart(final int index, final int total, final String fileName) {
                            ui.post(new Runnable() {
                                @Override
                                public void run() {
                                    progress.setIndeterminate(false);
                                    progress.setMax(total);
                                    progress.setProgress(index - 1);
                                    textStatus.setText(getString(R.string.status_download, index, total, fileName));
                                }
                            });
                        }

                        @Override
                        public void onDone(final int index, final int total, String fileName, String outcome) {
                            ui.post(new Runnable() {
                                @Override
                                public void run() {
                                    progress.setProgress(index);
                                }
                            });
                        }
                    },
                    cancel);
            final String summary = result.summary.toString() + " (" + result.found + " Medien gefunden)";
            final boolean wasCancelled = result.summary.cancelled;
            final String username = result.username;
            ui.post(new Runnable() {
                @Override
                public void run() {
                    textStatus.setText(wasCancelled
                            ? getString(R.string.msg_cancelled, summary)
                            : getString(R.string.msg_done, summary, username));
                }
            });
        } catch (IOException e) {
            showStatus(getString(R.string.msg_error, e.getMessage()));
        } catch (RuntimeException e) {
            showStatus(getString(R.string.msg_error, String.valueOf(e)));
        } finally {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    setBusy(false);
                }
            });
        }
    }

    // ------------------------------------------------------------ Einstellungen

    private void loadPrefs() {
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        spinnerMode.setSelection(Mode.fromOrdinalSafe(p.getInt("mode", 0)).ordinal());
        spinnerQuality.setSelection(Quality.fromOrdinalSafe(p.getInt("quality", 0)).ordinal());
        inputBearer.setText(p.getString("bearer", ""));
        inputConsumerKey.setText(p.getString("ck", ""));
        inputConsumerSecret.setText(p.getString("cs", ""));
        inputAccessToken.setText(p.getString("at", ""));
        inputAccessTokenSecret.setText(p.getString("ats", ""));
        inputUser.setText(p.getString("user", ""));
    }

    private void savePrefs() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt("mode", spinnerMode.getSelectedItemPosition())
                .putInt("quality", spinnerQuality.getSelectedItemPosition())
                .putString("bearer", inputBearer.getText().toString())
                .putString("ck", inputConsumerKey.getText().toString())
                .putString("cs", inputConsumerSecret.getText().toString())
                .putString("at", inputAccessToken.getText().toString())
                .putString("ats", inputAccessTokenSecret.getText().toString())
                .putString("user", inputUser.getText().toString())
                .apply();
    }
}
