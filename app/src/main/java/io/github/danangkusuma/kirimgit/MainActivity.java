package io.github.danangkusuma.kirimgit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.content.ClipboardManager;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import org.eclipse.jgit.lib.Ref;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.util.LinkedHashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.util.io.DisabledOutputStream;
import android.text.style.RelativeSizeSpan;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.eclipse.jgit.api.CloneCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.AddCommand;
import org.eclipse.jgit.api.RmCommand;
import org.eclipse.jgit.revwalk.RevCommit;
import java.util.Arrays;
import java.util.HashSet;
import org.eclipse.jgit.api.Status;
import android.content.ClipData;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import org.eclipse.jgit.api.PullResult;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.transport.URIish;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String PREF = "kirimgit_prefs";
    private static final String KEY_ACTIVE_REPO = "active_repo";
    private static final String KEY_USER = "git_user";
    private static final String KEY_TOKEN = "git_token";
    private static final String KEY_NAME = "commit_name";
    private static final String KEY_EMAIL = "commit_email";
    private static final String KEY_DARK_MODE = "dark_mode";
    private static final String KEY_LAST_UPDATE_CHECK = "last_update_check_ms";
    private static final String APP_VERSION = "1.0";
    private static final String RELEASES_API_URL = "https://api.github.com/repos/danangkusuma/KirimGit/releases/latest";
    private boolean isDarkMode = true;
    private boolean isTrackTabActive = false;
    private int activeTabIndex = 0; // 0=TERMINAL, 1=TRACK, 2=RIWAYAT
    private static final String KEY_DEV_CODE = "pending_device_code";
    private static final String KEY_USER_CODE = "pending_user_code";
    private static final String KEY_DEV_INTERVAL = "pending_dev_interval";
    private static final String GITHUB_CLIENT_ID = "Ov23liVZGxi9iqyfOahV";
    private View layoutLoginGate, boxDeviceCode;
    private TextView tvDeviceCode, tvLoginStatus;
    private View btnOpenVerifyUrl, btnGithubLogin;
    private String pendingVerifyUrl = "https://github.com/login/device";
    private String pendingUserCode = "";
    private volatile boolean pollingAuth = false;
    private static final int REQ_IMPORT_FILE = 1001;
    private static final int REQ_IMPORT_TREE = 1002;

    private SharedPreferences prefs;
    private TextView btnAuth, tvActiveRepo, tvTerminal, tvCurrentBranch;
    private Button tabTerminal, tabTrack, tabHistory;
    private View panelTerminal, panelTrack, panelHistory, bannerWebDeploy;
    private LinearLayout listTrackFiles, listHistoryCommits;
    private ScrollView scrollTerminal;
    private final SpannableStringBuilder termBuf = new SpannableStringBuilder();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private File reposRoot;
    private File activeRepoDir;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREF, MODE_PRIVATE);
        btnAuth = findViewById(R.id.btnAuth);
        tvActiveRepo = findViewById(R.id.tvActiveRepo);
        tvTerminal = findViewById(R.id.tvTerminal);
        scrollTerminal = findViewById(R.id.scrollTerminal);

        reposRoot = resolveReposRoot();
        if (!reposRoot.exists()) reposRoot.mkdirs();
        ensureStoragePermissionPrompt();

        String savedRepo = prefs.getString(KEY_ACTIVE_REPO, "");
        if (!savedRepo.isEmpty()) {
            File candidate = new File(reposRoot, savedRepo);
            if (candidate.isDirectory()) {
                activeRepoDir = candidate;
            }
        }
        refreshRepoLabel();
        layoutLoginGate = findViewById(R.id.layoutLoginGate);
        if (layoutLoginGate != null) {
            layoutLoginGate.setClickable(true);
            layoutLoginGate.setFocusable(true);
            layoutLoginGate.setOnClickListener(v -> {});
        }
        boxDeviceCode = findViewById(R.id.boxDeviceCode);
        tvDeviceCode = findViewById(R.id.tvDeviceCode);
        tvLoginStatus = findViewById(R.id.tvLoginStatus);
        btnGithubLogin = findViewById(R.id.btnGithubLogin);
        btnOpenVerifyUrl = findViewById(R.id.btnOpenVerifyUrl);
        btnGithubLogin.setOnClickListener(v -> startGithubDeviceFlow());
        btnOpenVerifyUrl.setOnClickListener(v -> openVerifyPageAndCopy());
        bannerWebDeploy = findViewById(R.id.bannerWebDeploy);
        findViewById(R.id.btnPublishWeb).setOnClickListener(v -> startPublishWebFlow());
        findViewById(R.id.btnNewRemoteRepo).setOnClickListener(v -> showCreateGithubRepoDialog());
        isDarkMode = prefs.getBoolean(KEY_DARK_MODE, true);
        View btnTheme = findViewById(R.id.btnTheme);
        if (btnTheme != null) {
            btnTheme.setOnClickListener(v -> {
                isDarkMode = !isDarkMode;
                prefs.edit().putBoolean(KEY_DARK_MODE, isDarkMode).apply();
                applyTheme();
        checkAppUpdate(false);
            });
        }
        updateAuthBadge();
        applyTheme();
        checkLoginGate();

        tabTerminal = findViewById(R.id.tabTerminal);
        tabTrack = findViewById(R.id.tabTrack);
        tabHistory = findViewById(R.id.tabHistory);
        panelTerminal = findViewById(R.id.panelTerminal);
        panelTrack = findViewById(R.id.panelTrack);
        panelHistory = findViewById(R.id.panelHistory);
        tvCurrentBranch = findViewById(R.id.tvCurrentBranch);
        listTrackFiles = findViewById(R.id.listTrackFiles);
        listHistoryCommits = findViewById(R.id.listHistoryCommits);

        tabTerminal.setOnClickListener(v -> switchMainTab(false));
        tabTrack.setOnClickListener(v -> switchMainTabIndex(1));
        tabHistory.setOnClickListener(v -> switchMainTabIndex(2));
        findViewById(R.id.btnRefreshHistory).setOnClickListener(v -> refreshHistoryPanel());
        findViewById(R.id.btnScanGuard).setOnClickListener(v -> runAutoScanDialog());
        findViewById(R.id.btnRefreshTrack).setOnClickListener(v -> refreshTrackPanel());
        findViewById(R.id.btnSwitchBranch).setOnClickListener(v -> showBranchDialog());
        findViewById(R.id.btnVersion).setOnClickListener(v -> showAboutDialog());
        btnAuth.setOnClickListener(v -> showAuthDialog());
        findViewById(R.id.barRepo).setOnClickListener(v -> showRepoPickerDialog());
        findViewById(R.id.btnInit).setOnClickListener(v -> showInitDialog());
        findViewById(R.id.btnClone).setOnClickListener(v -> showCloneDialog());
        findViewById(R.id.btnStatus).setOnClickListener(v -> runStatus());
        findViewById(R.id.btnAdd).setOnClickListener(v -> runAddWithGuard());
        findViewById(R.id.btnCommit).setOnClickListener(v -> showCommitDialog());
        findViewById(R.id.btnPull).setOnClickListener(v -> runPull());
        findViewById(R.id.btnPush).setOnClickListener(v -> runPush());
        findViewById(R.id.btnLog).setOnClickListener(v -> runLog());
        findViewById(R.id.btnImport).setOnClickListener(v -> showImportDialog());
        findViewById(R.id.btnClear).setOnClickListener(v -> {
            termBuf.clear();
            tvTerminal.setText("");
            logInfo("Terminal dibersihkan.");
        });

        logInfo("KirimGit v1.0 siap (local engine).");
        logInfo("Workspace: " + reposRoot.getAbsolutePath());
        if (activeRepoDir != null) {
            logOk("Repo aktif: " + activeRepoDir.getName());
        } else {
            logInfo("Tap INIT untuk repo lokal baru, atau CLONE untuk tarik repo dari GitHub/GitLab.");
        }
    }

    private void updateAuthBadge() {
        String token = prefs.getString(KEY_TOKEN, "").trim();
        if (!token.isEmpty()) {
            String u = prefs.getString(KEY_USER, "").trim();
            btnAuth.setText(u.isEmpty() ? "AKUN OK" : "@" + u);
            btnAuth.setTextColor(Color.parseColor(isDarkMode ? "#3FB950" : "#0F766E"));
        } else {
            btnAuth.setText("LOGIN");
            btnAuth.setTextColor(getColor(R.color.text_secondary));
        }
    }

    private void refreshRepoLabel() {
        updateWebDeployBanner();
        if (activeRepoDir != null && activeRepoDir.isDirectory()) {
            tvActiveRepo.setText(activeRepoDir.getName());
        } else {
            tvActiveRepo.setText("Belum ada repo dipilih");
        }
    }

    private void appendTerm(String text, String hexColor) {
        ui.post(() -> {
            int start = termBuf.length();
            termBuf.append(text).append('\n');
            int end = termBuf.length();
            termBuf.setSpan(new ForegroundColorSpan(Color.parseColor(hexColor)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tvTerminal.setText(termBuf);
            scrollTerminal.post(() -> scrollTerminal.fullScroll(View.FOCUS_DOWN));
        });
    }

    private String getPromptPrefix() {
        String user = prefs.getString(KEY_USER, "").trim();
        if (user.isEmpty()) user = "user";
        String repo = (activeRepoDir != null) ? ("~/" + activeRepoDir.getName()) : "~";
        return user + "@kirimgit:" + repo + "$ ";
    }

    private void appendTermSpan(String text, String hexColor, float relSize) {
        if (tvTerminal == null || text == null) return;
        ui.post(() -> {
            int start = tvTerminal.getText().length();
            SpannableStringBuilder ssb = new SpannableStringBuilder(text);
            ssb.setSpan(new ForegroundColorSpan(Color.parseColor(hexColor)),
                    0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (relSize != 1.0f) {
                ssb.setSpan(new RelativeSizeSpan(relSize),
                        0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            tvTerminal.append(ssb);
            View parent = (View) tvTerminal.getParent();
            if (parent instanceof ScrollView) {
                parent.post(() -> ((ScrollView) parent).fullScroll(View.FOCUS_DOWN));
            }
        });
    }

    private String nowClock() {
        return new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
    }

    private void logCmd(String cmd) {
        String user = prefs.getString(KEY_USER, "user").trim();
        if (user.isEmpty()) user = "user";
        String prompt = "\n" + user + "@kirimgit";
        String clock = " [" + nowClock() + "]";
        String sep = " $ ";
        appendTermSpan(prompt, "#3FB950", 1.0f);     // Hijau user@kirimgit
        appendTermSpan(clock, "#6E7681", 0.80f);     // Jam kecil abu-abu redup
        appendTermSpan(sep, "#8B949E", 1.0f);
        appendTermSpan(cmd + "\n", "#58A6FF", 1.0f); // Biru/cyan untuk command
    }

    private void logOk(String msg) {
        appendTermSpan(msg + "\n", "#3FB950", 1.0f); // Hijau sukses
    }

    private void logWarn(String msg) {
        appendTermSpan(msg + "\n", "#D29922", 1.0f); // Kuning peringatan
    }

    private void logErr(String msg) {
        appendTermSpan(msg + "\n", "#F85149", 1.0f); // Merah error
    }

    private void logInfo(String msg) {
        appendTermSpan(msg + "\n", "#8B949E", 1.0f); // Abu-abu info
    }

    private void checkLoginGate() {
        String token = prefs.getString(KEY_TOKEN, "").trim();
        if (layoutLoginGate != null) {
            layoutLoginGate.setVisibility(token.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void openVerifyPageAndCopy() {
        if (!pendingUserCode.isEmpty()) {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("GitHub Code", pendingUserCode));
            }
            Toast.makeText(this, "Kode " + pendingUserCode + " disalin!", Toast.LENGTH_SHORT).show();
        }
        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(pendingVerifyUrl)));
    }

    private void startGithubDeviceFlow() {
        if (GITHUB_CLIENT_ID.startsWith("GANTI_")) {
            Toast.makeText(this, "Isi GITHUB_CLIENT_ID dulu di MainActivity.java", Toast.LENGTH_LONG).show();
            return;
        }
        if (pollingAuth) return;
        btnGithubLogin.setEnabled(false);
        boxDeviceCode.setVisibility(View.VISIBLE);
        tvLoginStatus.setText("Meminta kode dari GitHub...");

        executor.execute(() -> {
            try {
                String body = "client_id=" + URLEncoder.encode(GITHUB_CLIENT_ID, "UTF-8")
                        + "&scope=" + URLEncoder.encode("repo read:user user:email", "UTF-8");
                JSONObject res = httpPostForm("https://github.com/login/device/code", body);
                String deviceCode = res.getString("device_code");
                String userCode = res.getString("user_code");
                String verifyUri = res.optString("verification_uri", "https://github.com/login/device");
                int intervalSec = Math.max(5, res.optInt("interval", 5));

                pendingUserCode = userCode;
                pendingVerifyUrl = verifyUri;
                pollingAuth = true;

                prefs.edit()
                        .putString(KEY_DEV_CODE, deviceCode)
                        .putString(KEY_USER_CODE, userCode)
                        .putInt(KEY_DEV_INTERVAL, intervalSec)
                        .apply();

                ui.post(() -> {
                    tvDeviceCode.setText(userCode);
                    tvLoginStatus.setText("Buka GitHub, tempel kode di atas & setujui. Lalu kembali ke sini.");
                    btnOpenVerifyUrl.setVisibility(View.VISIBLE);
                });

                pollAccessToken(deviceCode, intervalSec, false);
            } catch (Exception e) {
                pollingAuth = false;
                ui.post(() -> {
                    btnGithubLogin.setEnabled(true);
                    tvLoginStatus.setText("Gagal: " + e.getMessage());
                });
            }
        });
    }

    private void pollAccessToken(String deviceCode, int intervalSec, boolean checkImmediately) {
        int maxAttempts = 60;
        for (int i = 0; i < maxAttempts && pollingAuth; i++) {
            try {
                if (!(i == 0 && checkImmediately)) {
                    Thread.sleep(intervalSec * 1000L);
                }
                String body = "client_id=" + URLEncoder.encode(GITHUB_CLIENT_ID, "UTF-8")
                        + "&device_code=" + URLEncoder.encode(deviceCode, "UTF-8")
                        + "&grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:device_code", "UTF-8");
                JSONObject res = httpPostForm("https://github.com/login/oauth/access_token", body);
                if (res.has("access_token")) {
                    String token = res.getString("access_token");
                    pollingAuth = false;
                    prefs.edit().remove(KEY_DEV_CODE).remove(KEY_USER_CODE).remove(KEY_DEV_INTERVAL).apply();
                    fetchGithubProfileAndSave(token);
                    return;
                }
                String err = res.optString("error", "");
                if ("slow_down".equals(err)) {
                    intervalSec += 5;
                } else if ("expired_token".equals(err) || "access_denied".equals(err)) {
                    pollingAuth = false;
                    prefs.edit().remove(KEY_DEV_CODE).remove(KEY_USER_CODE).remove(KEY_DEV_INTERVAL).apply();
                    ui.post(() -> {
                        btnGithubLogin.setEnabled(true);
                        tvLoginStatus.setText("Dibatalkan / kadaluarsa: " + err);
                    });
                    return;
                }
            } catch (Exception e) {
                pollingAuth = false;
                ui.post(() -> {
                    btnGithubLogin.setEnabled(true);
                    tvLoginStatus.setText("Error polling: " + e.getMessage());
                });
                return;
            }
        }
    }

    private void fetchGithubProfileAndSave(String token) throws Exception {
        JSONObject userObj = new JSONObject(httpGetGithub("https://api.github.com/user", token));
        String login = userObj.optString("login", "");
        String name = userObj.optString("name", login);
        if (name == null || name.trim().isEmpty() || "null".equals(name)) name = login;
        String email = userObj.optString("email", "");
        if (email == null || email.trim().isEmpty() || "null".equals(email)) {
            email = login + "@users.noreply.github.com";
            try {
                JSONArray emails = new JSONArray(httpGetGithub("https://api.github.com/user/emails", token));
                for (int i = 0; i < emails.length(); i++) {
                    JSONObject eo = emails.getJSONObject(i);
                    if (eo.optBoolean("primary", false)) {
                        email = eo.optString("email", email);
                        break;
                    }
                }
            } catch (Exception ignored) {}
        }

        final String fLogin = login, fName = name, fEmail = email;
        prefs.edit()
                .putString(KEY_TOKEN, token)
                .putString(KEY_USER, fLogin)
                .putString(KEY_NAME, fName)
                .putString(KEY_EMAIL, fEmail)
                .apply();

        ui.post(() -> {
            btnGithubLogin.setEnabled(true);
            updateAuthBadge();
            checkLoginGate();
            logOk("Login GitHub berhasil sebagai @" + fLogin + " (" + fName + ")");
            logInfo("Identitas commit otomatis: " + fName + " <" + fEmail + ">");
        });
    }

    private void showCreateGithubRepoDialog() {
        String token = prefs.getString(KEY_TOKEN, "").trim();
        if (token.isEmpty()) {
            checkLoginGate();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 24, 48, 8);

        EditText etName = new EditText(this);
        etName.setHint("Nama repo baru di GitHub");
        etName.setSingleLine(true);
        if (activeRepoDir != null) etName.setText(activeRepoDir.getName());
        box.addView(etName);

        android.widget.CheckBox cbPrivate = new android.widget.CheckBox(this);
        cbPrivate.setText("Jadikan repo Private");
        cbPrivate.setChecked(false);
        box.addView(cbPrivate);

        new AlertDialog.Builder(this)
                .setTitle("Buat Repo Baru di GitHub")
                .setView(box)
                .setPositiveButton("BUAT", (d, w) -> {
                    String rName = etName.getText().toString().trim().replaceAll("[^A-Za-z0-9._-]", "-");
                    if (rName.isEmpty()) {
                        Toast.makeText(this, "Nama repo tidak boleh kosong", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    createGithubRepo(rName, cbPrivate.isChecked());
                })
                .setNegativeButton("BATAL", null)
                .show();
    }

    private void createGithubRepo(String repoName, boolean isPrivate) {
        String token = prefs.getString(KEY_TOKEN, "").trim();
        logCmd("gh repo create " + repoName + (isPrivate ? " --private" : " --public"));
        executor.execute(() -> {
            try {
                JSONObject payload = new JSONObject()
                        .put("name", repoName)
                        .put("private", isPrivate)
                        .put("auto_init", false);
                URL url = new URL("https://api.github.com/user/repos");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Authorization", "Bearer " + token);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.getOutputStream().write(payload.toString().getBytes(StandardCharsets.UTF_8));
                int code = conn.getResponseCode();
                String resp = readHttp(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
                if (code < 200 || code >= 300) {
                    throw new Exception("HTTP " + code + ": " + resp);
                }
                JSONObject obj = new JSONObject(resp);
                String cloneUrl = obj.getString("clone_url");

                File dir = new File(reposRoot, repoName);
                if (!dir.exists()) dir.mkdirs();
                try (Git git = Git.init().setDirectory(dir).call()) {
                    git.remoteAdd().setName("origin").setUri(new URIish(cloneUrl)).call();
                }
                activeRepoDir = dir;
                prefs.edit().putString(KEY_ACTIVE_REPO, repoName).apply();
                ui.post(this::refreshRepoLabel);
                logOk("Repo GitHub dibuat: " + cloneUrl);
                logInfo("Folder lokal siap & origin sudah terhubung. Tap IMPORT -> ADD -> COMMIT -> PUSH.");
            } catch (Exception e) {
                logErr("Gagal buat repo: " + e.getMessage());
            }
        });
    }

    private JSONObject httpPostForm(String urlStr, String formBody) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        conn.getOutputStream().write(formBody.getBytes(StandardCharsets.UTF_8));
        int code = conn.getResponseCode();
        String resp = readHttp(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
        return new JSONObject(resp);
    }

    private String httpGetGithub(String urlStr, String token) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestProperty("Authorization", "Bearer " + token);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        int code = conn.getResponseCode();
        String resp = readHttp(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
        if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
        return resp;
    }

    private String readHttp(InputStream is) throws Exception {
        if (is == null) return "";
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close();
        return sb.toString();
    }

    private void showAuthDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 24, 48, 8);

        EditText etUser = new EditText(this);
        etUser.setHint("Username GitHub / GitLab (opsional)");
        etUser.setSingleLine(true);
        etUser.setText(prefs.getString(KEY_USER, ""));
        box.addView(etUser);

        EditText etToken = new EditText(this);
        etToken.setHint("Personal Access Token (PAT) HTTPS");
        etToken.setSingleLine(true);
        etToken.setText(prefs.getString(KEY_TOKEN, ""));
        box.addView(etToken);

        EditText etName = new EditText(this);
        etName.setHint("Nama Author Commit");
        etName.setSingleLine(true);
        etName.setText(prefs.getString(KEY_NAME, ""));
        box.addView(etName);

        EditText etEmail = new EditText(this);
        etEmail.setHint("Email Author Commit");
        etEmail.setSingleLine(true);
        etEmail.setText(prefs.getString(KEY_EMAIL, ""));
        box.addView(etEmail);

        new AlertDialog.Builder(this)
                .setTitle("Pengaturan Git Auth (HTTPS)")
                .setView(box)
                .setPositiveButton("SIMPAN", (d, w) -> {
                    prefs.edit()
                            .putString(KEY_USER, etUser.getText().toString().trim())
                            .putString(KEY_TOKEN, etToken.getText().toString().trim())
                            .putString(KEY_NAME, etName.getText().toString().trim())
                            .putString(KEY_EMAIL, etEmail.getText().toString().trim())
                            .apply();
                    updateAuthBadge();
                    logOk("Auth & identitas commit disimpan secara lokal.");
                })
                .setNeutralButton("LOGOUT", (d, w) -> {
                    prefs.edit().remove(KEY_TOKEN).remove(KEY_USER).remove(KEY_NAME).remove(KEY_EMAIL).apply();
                    updateAuthBadge();
                    checkLoginGate();
                })
                .setNegativeButton("BATAL", null)
                .show();
    }

    private void showRepoPickerDialog() {
        if (!reposRoot.exists()) reposRoot.mkdirs();
        File[] files = reposRoot.listFiles();
        List<File> dirs = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) {
                    dirs.add(f);
                    boolean isGit = new File(f, ".git").isDirectory();
                    labels.add(f.getName() + (isGit ? " [Git]" : " [Folder Baru]"));
                }
            }
        }
        if (dirs.isEmpty()) {
            Toast.makeText(this, "Folder repos/ masih kosong. Taruh folder proyek atau tap INIT.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] arr = labels.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("Pilih Repo / Folder (" + reposRoot.getName() + "/)")
                .setItems(arr, (d, which) -> {
                    File chosen = dirs.get(which);
                    String name = chosen.getName();
                    boolean isGit = new File(chosen, ".git").isDirectory();
                    if (!isGit) {
                        new AlertDialog.Builder(this)
                                .setTitle("Inisialisasi Git?")
                                .setMessage("Folder '" + name + "' belum menjadi repository Git. Jadikan repo Git sekarang? File di dalamnya tetap aman.")
                                .setPositiveButton("YA, INIT", (d2, w2) -> {
                                    runInit(name);
                                    ui.postDelayed(this::runStatus, 400);
                                })
                                .setNegativeButton("BATAL", null)
                                .show();
                    } else {
                        activeRepoDir = chosen;
                        prefs.edit().putString(KEY_ACTIVE_REPO, name).apply();
                        refreshRepoLabel();
                        logCmd("cd " + name);
                        logOk("Repo aktif diganti ke: " + name);
                        runStatus();
                    }
                })
                .setNegativeButton("TUTUP", null)
                .show();
    }

    private void showInitDialog() {
        EditText et = new EditText(this);
        et.setHint("Nama folder repo baru (contoh: proyek-web)");
        et.setSingleLine(true);
        et.setPadding(48, 28, 48, 28);

        new AlertDialog.Builder(this)
                .setTitle("Inisialisasi Repo Git Lokal")
                .setView(et)
                .setPositiveButton("INIT", (d, w) -> {
                    String name = et.getText().toString().trim().replaceAll("[^A-Za-z0-9._-]", "-");
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Nama repo tidak boleh kosong", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    runInit(name);
                })
                .setNegativeButton("BATAL", null)
                .show();
    }

    private void runInit(String name) {
        logCmd("git init " + name);
        executor.execute(() -> {
            File dir = new File(reposRoot, name);
            try {
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new Exception("Gagal membuat folder " + name);
                }
                try (Git git = Git.init().setDirectory(dir).call()) {
                    activeRepoDir = dir;
                    prefs.edit().putString(KEY_ACTIVE_REPO, name).apply();
                    ui.post(this::refreshRepoLabel);
                    logOk("Initialized empty Git repository in " + dir.getName() + "/.git/");
                }
            } catch (Exception e) {
                logErr("ERROR: " + e.getMessage());
            }
        });
    }

    private void showCloneDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 24, 48, 8);

        EditText etUrl = new EditText(this);
        etUrl.setHint("https://github.com/user/repo.git");
        etUrl.setSingleLine(true);
        box.addView(etUrl);

        EditText etFolder = new EditText(this);
        etFolder.setHint("Nama folder lokal (opsional)");
        etFolder.setSingleLine(true);
        box.addView(etFolder);

        new AlertDialog.Builder(this)
                .setTitle("Clone Repo (HTTPS)")
                .setView(box)
                .setPositiveButton("CLONE", (d, w) -> {
                    String url = etUrl.getText().toString().trim();
                    if (!url.startsWith("http")) {
                        Toast.makeText(this, "Masukkan URL HTTPS yang valid", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String folder = etFolder.getText().toString().trim();
                    if (folder.isEmpty()) {
                        String tail = url.substring(url.lastIndexOf('/') + 1);
                        folder = tail.endsWith(".git") ? tail.substring(0, tail.length() - 4) : tail;
                    }
                    folder = folder.replaceAll("[^A-Za-z0-9._-]", "-");
                    runClone(url, folder);
                })
                .setNegativeButton("BATAL", null)
                .show();
    }

    private void runClone(String url, String folderName) {
        logCmd("git clone " + url + " " + folderName);
        executor.execute(() -> {
            File target = new File(reposRoot, folderName);
            if (target.exists() && target.list() != null && target.list().length > 0) {
                logErr("ERROR: folder '" + folderName + "' sudah ada & tidak kosong.");
                return;
            }
            try {
                logInfo("Menghubungkan ke remote...");
                CloneCommand cc = Git.cloneRepository()
                        .setURI(url)
                        .setDirectory(target);

                String token = prefs.getString(KEY_TOKEN, "").trim();
                String user = prefs.getString(KEY_USER, "").trim();
                if (!token.isEmpty()) {
                    String u = user.isEmpty() ? "git" : user;
                    cc.setCredentialsProvider(new UsernamePasswordCredentialsProvider(u, token));
                }

                try (Git git = cc.call()) {
                    String branch = git.getRepository().getBranch();
                    activeRepoDir = target;
                    prefs.edit().putString(KEY_ACTIVE_REPO, folderName).apply();
                    ui.post(this::refreshRepoLabel);
                    logOk("Clone selesai -> " + folderName + " (branch: " + branch + ")");
                }
            } catch (Exception e) {
                logErr("Clone gagal: " + e.getMessage());
            }
        });
    }

    private void runStatus() {
        if (activeRepoDir == null || !activeRepoDir.isDirectory()) {
            logWarn("Pilih, INIT, atau CLONE repo terlebih dahulu.");
            return;
        }
        logCmd("git status");
        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                String branch = git.getRepository().getBranch();
                Status st = git.status().call();
                logInfo("On branch " + branch);

                Set<String> untracked = st.getUntracked();
                Set<String> modified = st.getModified();
                Set<String> added = st.getAdded();
                Set<String> missing = st.getMissing();

                if (st.isClean()) {
                    logOk("nothing to commit, working tree clean");
                } else {
                    for (String f : added) logOk(" staged: " + f);
                    for (String f : modified) logWarn(" modified: " + f);
                    for (String f : missing) logErr(" deleted: " + f);
                    for (String f : untracked) logInfo(" untracked: " + f);
                }
            } catch (Exception e) {
                logErr("ERROR: " + e.getMessage());
            }
        });
    }

    private static final long LIMIT_HARD_BYTES = 100L * 1024L * 1024L;
    private static final long LIMIT_WARN_BYTES = 50L * 1024L * 1024L;

    private static final Set<String> BLOCKED_DIRS = new HashSet<>(Arrays.asList(
            ".git", "node_modules", "build", ".gradle", "target", "__pycache__", ".venv"
    ));

    private static final Set<String> BLOCKED_EXACT_FILES = new HashSet<>(Arrays.asList(
            ".env", "local.properties", "id_rsa", "google-services.json", ".ds_store", "thumbs.db"
    ));

    private static final Set<String> BLOCKED_EXTS = new HashSet<>(Arrays.asList(
            ".apk", ".aab", ".dex", ".class", ".o", ".so", ".jks", ".keystore", ".swp", ".tmp"
    ));

    private String formatMb(long bytes) {
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /**
     * Mengembalikan alasan skip jika file tidak boleh di-stage, atau null jika aman.
     */
    private String checkGitHubGuard(File root, String relPath) {
        String normalized = relPath.replace('\\', '/');
        String[] parts = normalized.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            String dirLow = parts[i].toLowerCase(Locale.ROOT);
            if (BLOCKED_DIRS.contains(dirLow)) {
                return "folder di-blacklist (" + parts[i] + "/)";
            }
        }

        String fileName = parts[parts.length - 1];
        String nameLow = fileName.toLowerCase(Locale.ROOT);

        if (BLOCKED_EXACT_FILES.contains(nameLow) || nameLow.startsWith(".env.")) {
            return "file rahasia / sampah OS";
        }
        for (String ext : BLOCKED_EXTS) {
            if (nameLow.endsWith(ext)) {
                return "ekstensi di-blacklist (" + ext + ")";
            }
        }

        File f = new File(root, relPath);
        if (f.isFile()) {
            long len = f.length();
            if (len > LIMIT_HARD_BYTES) {
                return formatMb(len) + " > 100 MB (batas GitHub)";
            }
        }
        return null;
    }

    private static final Pattern[] SECRET_PATTERNS = new Pattern[]{
            Pattern.compile("ghp_[A-Za-z0-9]{20,}"),
            Pattern.compile("github_pat_[A-Za-z0-9_]{20,}"),
            Pattern.compile("AIza[0-9A-Za-z_\\-]{30,}"),
            Pattern.compile("sk-[A-Za-z0-9_\\-]{20,}"),
            Pattern.compile("AKIA[0-9A-Z]{16}"),
            Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
            Pattern.compile("(?i)(api[_-]?key|app[_-]?secret|secret|password|passwd|access[_-]?token)\\s*[:=]\\s*['\"]?([^\\s'\";,]{6,})")
    };

    private static final String[] SECRET_LABELS = new String[]{
            "GitHub Token",
            "GitHub PAT",
            "Google/Firebase API Key",
            "API Secret Key (sk-...)",
            "AWS Access Key",
            "Private Key",
            "Kredensial/Secret di isi file"
    };

    private String checkHardBlock(File root, String relPath) {
        String normalized = relPath.replace('\\', '/');
        String[] parts = normalized.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            String dirLow = parts[i].toLowerCase(Locale.ROOT);
            if (BLOCKED_DIRS.contains(dirLow)) {
                return "folder build/cache (" + parts[i] + "/)";
            }
        }
        String fileName = parts[parts.length - 1].toLowerCase(Locale.ROOT);
        if (".ds_store".equals(fileName) || "thumbs.db".equals(fileName)
                || fileName.endsWith(".swp") || fileName.endsWith(".tmp")) {
            return "file sampah OS/editor";
        }
        File f = new File(root, relPath);
        if (f.isFile() && f.length() > LIMIT_HARD_BYTES) {
            return formatMb(f.length()) + " > 100 MB (batas GitHub)";
        }
        return null;
    }

    private String checkSensitiveReason(File root, String relPath) {
        String normalized = relPath.replace('\\', '/');
        String[] parts = normalized.split("/");
        String nameLow = parts[parts.length - 1].toLowerCase(Locale.ROOT);

        if (".env".equals(nameLow) || nameLow.startsWith(".env.")) {
            return "file environment (.env)";
        }
        if ("local.properties".equals(nameLow) || "id_rsa".equals(nameLow) || "google-services.json".equals(nameLow)) {
            return "file konfigurasi rahasia";
        }
        if (nameLow.endsWith(".jks") || nameLow.endsWith(".keystore")) {
            return "keystore signing";
        }
        return scanFileForSecrets(new File(root, relPath));
    }

    private String scanFileForSecrets(File f) {
        if (f == null || !f.isFile() || f.length() == 0 || f.length() > 2L * 1024L * 1024L) {
            return null;
        }
        String nameLow = f.getName().toLowerCase(Locale.ROOT);
        if (nameLow.endsWith(".png") || nameLow.endsWith(".jpg") || nameLow.endsWith(".jpeg")
                || nameLow.endsWith(".webp") || nameLow.endsWith(".gif") || nameLow.endsWith(".pdf")
                || nameLow.endsWith(".docx") || nameLow.endsWith(".xlsx") || nameLow.endsWith(".zip")
                || nameLow.endsWith(".apk") || nameLow.endsWith(".aab") || nameLow.endsWith(".so")) {
            return null;
        }
        try {
            byte[] data = new byte[(int) Math.min(f.length(), 256 * 1024)];
            try (FileInputStream fis = new FileInputStream(f)) {
                int read = fis.read(data);
                if (read <= 0) return null;
                for (int i = 0; i < Math.min(read, 512); i++) {
                    if (data[i] == 0) return null; // binary
                }
                String text = new String(data, 0, read, StandardCharsets.UTF_8);
                for (int p = 0; p < SECRET_PATTERNS.length; p++) {
                    Matcher m = SECRET_PATTERNS[p].matcher(text);
                    if (m.find()) {
                        if (p == SECRET_PATTERNS.length - 1 && m.groupCount() >= 2) {
                            String val = m.group(2).toLowerCase(Locale.ROOT);
                            if (val.contains("example") || val.contains("your_") || val.contains("ganti")
                                    || val.equals("changeme") || val.equals("placeholder") || val.matches("x+")) {
                                continue;
                            }
                        }
                        return "terdeteksi " + SECRET_LABELS[p];
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String detectProjectType(File dir) {
        if (new File(dir, "build.gradle").exists() || new File(dir, "build.gradle.kts").exists()
                || new File(dir, "settings.gradle").exists() || new File(dir, "gradlew").exists()) {
            return "Android / Gradle";
        }
        if (new File(dir, "package.json").exists() || new File(dir, "node_modules").isDirectory()) {
            return "Node.js / JS";
        }
        if (new File(dir, "requirements.txt").exists() || new File(dir, "pyproject.toml").exists()) {
            return "Python";
        }
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (n.endsWith(".py")) return "Python";
            }
        }
        if (new File(dir, "index.html").exists()) {
            return "Web Statis (HTML/CSS/JS)";
        }
        return "Umum / Dokumen";
    }

    private List<String> buildRecommendedIgnoreRules(String projectType) {
        List<String> rules = new ArrayList<>();
        rules.add("# Rahasia & Environment");
        rules.add(".env");
        rules.add(".env.*");
        rules.add("local.properties");
        rules.add("*.jks");
        rules.add("*.keystore");
        rules.add("id_rsa");
        rules.add("google-services.json");
        rules.add("# Sampah OS / Editor");
        rules.add(".DS_Store");
        rules.add("Thumbs.db");
        rules.add("*.swp");
        rules.add("*.tmp");

        if ("Android / Gradle".equals(projectType)) {
            rules.add("# Android / Gradle");
            rules.add(".gradle/");
            rules.add("build/");
            rules.add("app/build/");
            rules.add("*.apk");
            rules.add("*.aab");
            rules.add("*.dex");
        } else if ("Node.js / JS".equals(projectType)) {
            rules.add("# Node.js");
            rules.add("node_modules/");
            rules.add("dist/");
            rules.add("npm-debug.log*");
        } else if ("Python".equals(projectType)) {
            rules.add("# Python");
            rules.add("__pycache__/");
            rules.add("*.py[cod]");
            rules.add(".venv/");
            rules.add("venv/");
        }
        return rules;
    }

    private int writeOrUpdateGitignore(File dir, String projectType) throws Exception {
        File gi = new File(dir, ".gitignore");
        Set<String> existing = new LinkedHashSet<>();
        if (gi.exists()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(gi), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    existing.add(line.trim());
                }
            }
        }
        List<String> recommended = buildRecommendedIgnoreRules(projectType);
        List<String> toAdd = new ArrayList<>();
        for (String r : recommended) {
            if (!r.startsWith("#") && !existing.contains(r)) {
                toAdd.add(r);
            }
        }
        if (toAdd.isEmpty() && gi.exists()) return 0;

        try (FileWriter fw = new FileWriter(gi, true)) {
            if (!gi.exists() || gi.length() == 0) {
                fw.write("# Auto-generated by KirimGit (" + projectType + ")\n");
            } else {
                fw.write("\n# Added by KirimGit Auto-Scan (" + projectType + ")\n");
            }
            for (String r : recommended) {
                if (r.startsWith("#")) {
                    if (!existing.contains(r)) fw.write(r + "\n");
                } else if (!existing.contains(r)) {
                    fw.write(r + "\n");
                }
            }
        }
        return toAdd.size();
    }

    private void runAutoScanDialog() {
        if (activeRepoDir == null || !activeRepoDir.isDirectory()) {
            logWarn("Pilih atau INIT repo terlebih dahulu.");
            return;
        }
        logCmd("kirimgit scan --gitignore --secrets");
        executor.execute(() -> {
            String projType = detectProjectType(activeRepoDir);
            List<String> foundSecrets = new ArrayList<>();
            scanDirRecursive(activeRepoDir, "", foundSecrets, 0);
            File gi = new File(activeRepoDir, ".gitignore");
            boolean hasGi = gi.exists();

            StringBuilder sb = new StringBuilder();
            sb.append("Jenis proyek: ").append(projType).append("\n");
            sb.append("Status.gitignore: ").append(hasGi ? "Sudah ada (akan dilengkapi jika kurang)" : "Belum ada").append("\n\n");
            if (foundSecrets.isEmpty()) {
                sb.append("File berisiko / secret: Tidak ditemukan.");
            } else {
                sb.append("Ditemukan ").append(foundSecrets.size()).append(" file berisiko:\n");
                for (int i = 0; i < Math.min(foundSecrets.size(), 8); i++) {
                    sb.append("• ").append(foundSecrets.get(i)).append("\n");
                }
                if (foundSecrets.size() > 8) {
                    sb.append("•...dan ").append(foundSecrets.size() - 8).append(" lainnya.\n");
                }
            }

            ui.post(() -> new AlertDialog.Builder(this)
                    .setTitle("Hasil Auto-Scan")
                    .setMessage(sb.toString())
                    .setPositiveButton(hasGi ? "LENGKAPI.gitignore" : "BUAT.gitignore", (d, w) -> {
                        executor.execute(() -> {
                            try {
                                int added = writeOrUpdateGitignore(activeRepoDir, projType);
                                if (added > 0) {
                                    logOk(".gitignore diperbarui (" + added + " aturan baru untuk " + projType + ").");
                                } else {
                                    logInfo(".gitignore sudah lengkap untuk " + projType + ".");
                                }
                                ui.post(this::refreshTrackPanel);
                            } catch (Exception e) {
                                logErr("Gagal tulis.gitignore: " + e.getMessage());
                            }
                        });
                    })
                    .setNegativeButton("TUTUP", null)
                    .show());
        });
    }

    private void scanDirRecursive(File dir, String prefix, List<String> out, int depth) {
        if (depth > 4) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            String n = f.getName();
            if (f.isDirectory()) {
                if (BLOCKED_DIRS.contains(n.toLowerCase(Locale.ROOT))) continue;
                scanDirRecursive(f, prefix.isEmpty() ? n : (prefix + "/" + n), out, depth + 1);
            } else {
                String rel = prefix.isEmpty() ? n : (prefix + "/" + n);
                String reason = checkSensitiveReason(activeRepoDir, rel);
                if (reason != null) {
                    out.add(rel + " (" + reason + ")");
                }
            }
        }
    }

    private void runAddWithGuard() {
        if (activeRepoDir == null || !activeRepoDir.isDirectory()) {
            logWarn("Pilih, INIT, atau CLONE repo terlebih dahulu.");
            return;
        }
        logCmd("git add. (Auto-Scan & Guard aktif)");
        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                Status st = git.status().call();
                Set<String> candidates = new LinkedHashSet<>();
                candidates.addAll(st.getUntracked());
                candidates.addAll(st.getModified());

                Set<String> deleted = st.getMissing();
                if (candidates.isEmpty() && deleted.isEmpty()) {
                    logInfo("Tidak ada perubahan baru untuk di-stage.");
                    return;
                }

                List<String> safeFiles = new ArrayList<>();
                List<String> flaggedPaths = new ArrayList<>();
                List<String> flaggedReasons = new ArrayList<>();
                int hardSkipped = 0;

                for (String path : candidates) {
                    String hardReason = checkHardBlock(activeRepoDir, path);
                    if (hardReason != null) {
                        logErr(" SKIP: " + path + " -> " + hardReason);
                        hardSkipped++;
                        continue;
                    }
                    String warnReason = checkSensitiveReason(activeRepoDir, path);
                    if (warnReason != null) {
                        flaggedPaths.add(path);
                        flaggedReasons.add(path + " -> " + warnReason);
                    } else {
                        safeFiles.add(path);
                    }
                }

                final int fHardSkipped = hardSkipped;
                if (!flaggedPaths.isEmpty()) {
                    StringBuilder msg = new StringBuilder("Terdeteksi file sensitif / secret sebelum di-stage:\n\n");
                    for (int i = 0; i < Math.min(flaggedReasons.size(), 8); i++) {
                        msg.append("• ").append(flaggedReasons.get(i)).append("\n");
                    }
                    if (flaggedReasons.size() > 8) {
                        msg.append("•...dan ").append(flaggedReasons.size() - 8).append(" lainnya.\n");
                    }
                    msg.append("\nTetap masukkan file tersebut ke stage?");

                    ui.post(() -> new AlertDialog.Builder(this)
                            .setTitle("Peringatan File Rahasia")
                            .setMessage(msg.toString())
                            .setPositiveButton("SKIP BERISIKO (AMAN)", (d, w) ->
                                    executor.execute(() -> executeStageBatch(safeFiles, new ArrayList<>(), deleted, flaggedPaths.size() + fHardSkipped)))
                            .setNeutralButton("TETAP STAGE", (d, w) ->
                                    executor.execute(() -> executeStageBatch(safeFiles, flaggedPaths, deleted, fHardSkipped)))
                            .setNegativeButton("BATAL", null)
                            .show());
                } else {
                    executeStageBatch(safeFiles, new ArrayList<>(), deleted, hardSkipped);
                }
            } catch (Exception e) {
                logErr("ERROR add: " + e.getMessage());
            }
        });
    }

    private void executeStageBatch(List<String> safeFiles, List<String> forcedFiles, Set<String> deleted, int skippedCount) {
        try (Git git = Git.open(activeRepoDir)) {
            AddCommand addCmd = git.add();
            int stagedCount = 0;

            for (String path : safeFiles) {
                File f = new File(activeRepoDir, path);
                if (f.isFile() && f.length() >= LIMIT_WARN_BYTES) {
                    logWarn(" WARN: " + path + " (" + formatMb(f.length()) + " >= 50 MB)");
                }
                addCmd.addFilepattern(path);
                logOk(" ADD: " + path);
                stagedCount++;
            }
            for (String path : forcedFiles) {
                addCmd.addFilepattern(path);
                logWarn(" ADD*: " + path + " (disetujui user)");
                stagedCount++;
            }
            if (stagedCount > 0) {
                addCmd.call();
            }

            int rmCount = 0;
            if (!deleted.isEmpty()) {
                RmCommand rmCmd = git.rm();
                for (String path : deleted) {
                    rmCmd.addFilepattern(path);
                    logWarn(" RM: " + path);
                    rmCount++;
                }
                rmCmd.call();
            }
            logInfo("Ringkasan: " + stagedCount + " staged, " + rmCount + " dihapus, " + skippedCount + " di-skip.");
            ui.post(this::refreshTrackPanel);
        } catch (Exception e) {
            logErr("ERROR stage: " + e.getMessage());
        }
    }

    private void showCommitDialog() {
        if (activeRepoDir == null || !activeRepoDir.isDirectory()) {
            logWarn("Pilih, INIT, atau CLONE repo terlebih dahulu.");
            return;
        }
        EditText etMsg = new EditText(this);
        etMsg.setHint("Pesan commit (contoh: init project)");
        etMsg.setSingleLine(true);
        etMsg.setPadding(48, 28, 48, 28);

        new AlertDialog.Builder(this)
                .setTitle("Commit Perubahan")
                .setView(etMsg)
                .setPositiveButton("COMMIT", (d, w) -> {
                    String msg = etMsg.getText().toString().trim();
                    if (msg.isEmpty()) {
                        Toast.makeText(this, "Pesan commit tidak boleh kosong", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    runCommit(msg);
                })
                .setNegativeButton("BATAL", null)
                .show();
    }

    private void runCommit(String message) {
        logCmd("git commit -m \"" + message + "\"");
        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                Status st = git.status().call();
                if (st.getAdded().isEmpty() && st.getChanged().isEmpty() && st.getRemoved().isEmpty()) {
                    logWarn("Belum ada file yang di-stage. Tap ADD (GUARD) dulu.");
                    return;
                }

                String name = prefs.getString(KEY_NAME, "").trim();
                String email = prefs.getString(KEY_EMAIL, "").trim();
                if (name.isEmpty()) name = prefs.getString(KEY_USER, "KirimGit User").trim();
                if (name.isEmpty()) name = "KirimGit User";
                if (email.isEmpty()) email = "user@kirimgit.local";

                String branch = git.getRepository().getBranch();
                long t0Commit = System.currentTimeMillis();
                    RevCommit commit = git.commit()
                        .setAuthor(name, email)
                        .setCommitter(name, email)
                        .setMessage(message)
                        .call();
                    double commitSec = (System.currentTimeMillis() - t0Commit) / 1000.0;

                String shortHash = commit.getName().substring(0, 7);
                logOk("[" + branch + " " + shortHash + "] " + message);
                logInfo("Author: " + name + " <" + email + ">");
            } catch (Exception e) {
                logErr("ERROR commit: " + e.getMessage());
            }
        });
    }

    private UsernamePasswordCredentialsProvider getCredentials() {
        String token = prefs.getString(KEY_TOKEN, "").trim();
        if (token.isEmpty()) return null;
        String user = prefs.getString(KEY_USER, "").trim();
        return new UsernamePasswordCredentialsProvider(user.isEmpty() ? "git" : user, token);
    }

    private String getOriginUrl(Git git) {
        return git.getRepository().getConfig().getString("remote", "origin", "url");
    }

    private void showSetOriginDialog(boolean pushAfter) {
        EditText etUrl = new EditText(this);
        etUrl.setHint("https://github.com/user/repo.git");
        etUrl.setSingleLine(true);
        etUrl.setPadding(48, 28, 48, 28);

        new AlertDialog.Builder(this)
                .setTitle("Tambahkan Remote origin")
                .setMessage("Repo lokal ini belum terhubung ke remote Git.")
                .setView(etUrl)
                .setPositiveButton("SIMPAN", (d, w) -> {
                    String url = etUrl.getText().toString().trim();
                    if (!url.startsWith("http")) {
                        Toast.makeText(this, "Masukkan URL HTTPS yang valid", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    executor.execute(() -> {
                        try (Git git = Git.open(activeRepoDir)) {
                            git.remoteAdd()
                                    .setName("origin")
                                    .setUri(new URIish(url))
                                    .call();
                            logOk("Remote origin disetel -> " + url);
                            if (pushAfter) {
                                ui.post(this::runPush);
                            }
                        } catch (Exception e) {
                            logErr("ERROR set remote: " + e.getMessage());
                        }
                    });
                })
                .setNegativeButton("BATAL", null)
                .show();
    }

    private void runPull() {
        if (activeRepoDir == null || !activeRepoDir.isDirectory()) {
            logWarn("Pilih, INIT, atau CLONE repo terlebih dahulu.");
            return;
        }
        logCmd("git pull origin");
        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                String origin = getOriginUrl(git);
                if (origin == null || origin.trim().isEmpty()) {
                    ui.post(() -> showSetOriginDialog(false));
                    return;
                }
                UsernamePasswordCredentialsProvider creds = getCredentials();
                PullResult res = (creds != null)
                        ? git.pull().setCredentialsProvider(creds).call()
                        : git.pull().call();

                if (res.isSuccessful()) {
                    String status = res.getMergeResult() != null
                            ? res.getMergeResult().getMergeStatus().toString()
                            : "OK";
                    logOk("Pull berhasil: " + status);
                } else {
                    logWarn("Pull selesai dengan catatan: " + res.toString());
                }
            } catch (Exception e) {
                logErr("Pull gagal: " + e.getMessage());
            }
        });
    }

    private void runPush() {
        if (activeRepoDir == null || !activeRepoDir.isDirectory()) {
            logWarn("Pilih, INIT, atau CLONE repo terlebih dahulu.");
            return;
        }
        logCmd("git push origin");
        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                String origin = getOriginUrl(git);
                if (origin == null || origin.trim().isEmpty()) {
                    ui.post(() -> showSetOriginDialog(true));
                    return;
                }
                String branch = git.getRepository().getBranch();
                UsernamePasswordCredentialsProvider creds = getCredentials();
                if (creds == null) {
                    logWarn("Token HTTPS kosong. Isi di tombol AUTH jika repo privat / untuk GitHub.");
                }
                Iterable<PushResult> results = (creds != null)
                        ? git.push().setRemote("origin").setCredentialsProvider(creds).call()
                        : git.push().setRemote("origin").call();

                boolean anyErr = false;
                boolean anyUpdate = false;
                for (PushResult pr : results) {
                    for (RemoteRefUpdate upd : pr.getRemoteUpdates()) {
                        anyUpdate = true;
                        RemoteRefUpdate.Status st = upd.getStatus();
                        if (st == RemoteRefUpdate.Status.OK) {
                            logOk(" PUSH OK: " + upd.getRemoteName() + " (" + branch + ")");
                        } else if (st == RemoteRefUpdate.Status.UP_TO_DATE) {
                            logInfo(" Everything up-to-date (" + upd.getRemoteName() + ")");
                        } else {
                            anyErr = true;
                            logErr(" REJECTED: " + upd.getRemoteName() + " -> " + st + (upd.getMessage() != null ? " " + upd.getMessage() : ""));
                        }
                    }
                }
                if (!anyUpdate) {
                    logInfo("Push selesai (tidak ada ref baru).");
                } else if (!anyErr) {
                    logOk("Push berhasil -> " + origin);
                }
            } catch (Exception e) {
                logErr("Push gagal: " + e.getMessage());
            }
        });
    }

    private void runLog() {
        if (activeRepoDir == null || !activeRepoDir.isDirectory()) {
            logWarn("Pilih, INIT, atau CLONE repo terlebih dahulu.");
            return;
        }
        logCmd("git log -n 15 --oneline");
        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                Iterable<RevCommit> commits = git.log().setMaxCount(15).call();
                SimpleDateFormat df = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
                int count = 0;
                for (RevCommit c : commits) {
                    String h = c.getName().substring(0, 7);
                    String dt = df.format(new Date(c.getCommitTime() * 1000L));
                    String au = c.getAuthorIdent().getName();
                    logOk(h + " · " + dt + " · " + au);
                    logInfo(" " + c.getShortMessage());
                    count++;
                }
                if (count == 0) {
                    logInfo("Belum ada commit.");
                }
            } catch (Exception e) {
                logWarn("Belum ada commit di repo ini (" + e.getMessage() + ")");
            }
        });
    }

    private void showImportDialog() {
        if (activeRepoDir == null || !activeRepoDir.isDirectory()) {
            logWarn("Pilih atau INIT repo tujuan terlebih dahulu.");
            return;
        }
        String[] opts = {"Pilih File (bisa banyak)", "Pilih Folder Proyek"};
        new AlertDialog.Builder(this)
                .setTitle("Import ke Repo: " + activeRepoDir.getName())
                .setItems(opts, (d, which) -> {
                    if (which == 0) {
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("*/*");
                        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        startActivityForResult(i, REQ_IMPORT_FILE);
                    } else {
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                        startActivityForResult(i, REQ_IMPORT_TREE);
                    }
                })
                .setNegativeButton("BATAL", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || activeRepoDir == null) return;

        if (requestCode == REQ_IMPORT_FILE) {
            List<Uri> uris = new ArrayList<>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    uris.add(clip.getItemAt(i).getUri());
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (uris.isEmpty()) return;

            logCmd("import " + uris.size() + " file -> " + activeRepoDir.getName() + "/");
            executor.execute(() -> {
                int ok = 0;
                for (Uri u : uris) {
                    String name = queryDisplayName(u);
                    if (name == null || name.trim().isEmpty()) name = "file_" + System.currentTimeMillis();
                    File dest = new File(activeRepoDir, name);
                    if (copyUriToFile(u, dest)) {
                        logOk(" IMPORT: " + name);
                        ok++;
                    } else {
                        logErr(" GAGAL: " + name);
                    }
                }
                logInfo("Selesai import " + ok + " file. Tap STATUS atau ADD (GUARD).");
            });
        } else if (requestCode == REQ_IMPORT_TREE && data.getData() != null) {
            Uri treeUri = data.getData();
            String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
            logCmd("import folder -> " + activeRepoDir.getName() + "/");
            executor.execute(() -> {
                int[] counts = new int[]{0, 0}; // [ok, fail]
                copyTreeRecursive(treeUri, rootDocId, activeRepoDir, counts);
                logInfo("Selesai import folder: " + counts[0] + " file berhasil, " + counts[1] + " gagal.");
                logInfo("Tap STATUS atau ADD (GUARD).");
            });
        }
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private boolean copyUriToFile(Uri uri, File dest) {
        try {
            File parent = dest.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (InputStream in = getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(dest)) {
                if (in == null) return false;
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                return true;
            }
        } catch (Exception e) {
            logErr(" ERR copy " + dest.getName() + ": " + e.getMessage());
            return false;
        }
    }

    private void copyTreeRecursive(Uri treeUri, String parentDocId, File destDir, int[] counts) {
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        try (Cursor c = getContentResolver().query(childrenUri, projection, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                String docId = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (name == null || ".git".equals(name)) continue;

                File target = new File(destDir, name);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    if (!target.exists()) target.mkdirs();
                    copyTreeRecursive(treeUri, docId, target, counts);
                } else {
                    Uri fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                    if (copyUriToFile(fileUri, target)) {
                        counts[0]++;
                    } else {
                        counts[1]++;
                    }
                }
            }
        } catch (Exception e) {
            logErr("ERR baca folder: " + e.getMessage());
        }
    }

    private boolean hasAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return true;
    }

    private File resolveReposRoot() {
        if (hasAllFilesAccess()) {
            File pub = new File(Environment.getExternalStorageDirectory(), "KirimGit/repos");
            if (pub.exists() || pub.mkdirs()) {
                return pub;
            }
        }
        return new File(getExternalFilesDir(null), "repos");
    }

    private void ensureStoragePermissionPrompt() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            new AlertDialog.Builder(this)
                    .setTitle("Izin Akses Folder")
                    .setMessage("Agar repository disimpan di folder publik (Internal Storage/KirimGit/repos) dan mudah dibuka dari File Manager, aktifkan izin 'Akses semua file' untuk KirimGit.")
                    .setPositiveButton("IZINKAN", (d, w) -> {
                        try {
                            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                            i.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        } catch (Exception e) {
                            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                        }
                    })
                    .setNegativeButton("NANTI", null)
                    .show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        File newRoot = resolveReposRoot();
        if (reposRoot == null || !newRoot.getAbsolutePath().equals(reposRoot.getAbsolutePath())) {
            reposRoot = newRoot;
            if (!reposRoot.exists()) reposRoot.mkdirs();
            String savedRepo = prefs.getString(KEY_ACTIVE_REPO, "");
            File cand = !savedRepo.isEmpty() ? new File(reposRoot, savedRepo) : null;
            activeRepoDir = (cand != null && cand.isDirectory()) ? cand : null;
            refreshRepoLabel();
            logOk("Workspace aktif: " + reposRoot.getAbsolutePath());
        }
        String token = prefs.getString(KEY_TOKEN, "").trim();
        if (!token.isEmpty()) {
            checkLoginGate();
            return;
        }
        String savedDevCode = prefs.getString(KEY_DEV_CODE, "").trim();
        String savedUserCode = prefs.getString(KEY_USER_CODE, "").trim();
        int savedInterval = Math.max(5, prefs.getInt(KEY_DEV_INTERVAL, 5));
        if (!savedDevCode.isEmpty()) {
            pendingUserCode = savedUserCode;
            if (boxDeviceCode != null) boxDeviceCode.setVisibility(View.VISIBLE);
            if (tvDeviceCode != null && !savedUserCode.isEmpty()) tvDeviceCode.setText(savedUserCode);
            if (btnOpenVerifyUrl != null) btnOpenVerifyUrl.setVisibility(View.VISIBLE);
            if (tvLoginStatus != null) tvLoginStatus.setText("Mengecek persetujuan GitHub...");
            if (!pollingAuth) {
                pollingAuth = true;
                executor.execute(() -> pollAccessToken(savedDevCode, savedInterval, true));
            }
        }
    }

    private void switchMainTab(boolean showTrack) {
        switchMainTabIndex(showTrack ? 1 : 0);
    }

    private void switchMainTabIndex(int index) {
        activeTabIndex = index;
        isTrackTabActive = (index == 1);
        if (panelTerminal == null || panelTrack == null || panelHistory == null) return;

        panelTerminal.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        panelTrack.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        panelHistory.setVisibility(index == 2 ? View.VISIBLE : View.GONE);

        applyTabColors();

        if (index == 1) {
            refreshTrackPanel();
        } else if (index == 2) {
            refreshHistoryPanel();
        }
    }

    private void refreshTrackPanel() {
        if (listTrackFiles == null || tvCurrentBranch == null) return;
        if (activeRepoDir == null || !activeRepoDir.isDirectory() || !new File(activeRepoDir, ".git").isDirectory()) {
            tvCurrentBranch.setText("Branch: -");
            listTrackFiles.removeAllViews();
            TextView tv = new TextView(this);
            tv.setText("Pilih atau INIT repo terlebih dahulu.");
            tv.setTextColor(getColor(R.color.text_secondary));
            tv.setTextSize(12f);
            tv.setPadding(8, 24, 8, 24);
            listTrackFiles.addView(tv);
            return;
        }

        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                String branch = git.getRepository().getBranch();
                Status st = git.status().call();

                List<String[]> items = new ArrayList<>(); // [path, badge, colorHex, action, info]
                for (String f : st.getAdded()) items.add(new String[]{f, "STAGED", "#16A34A", "unstage", ""});
                for (String f : st.getChanged()) items.add(new String[]{f, "STAGED", "#16A34A", "unstage", ""});
                for (String f : st.getRemoved()) items.add(new String[]{f, "STAGED RM", "#16A34A", "unstage", ""});

                for (String f : st.getModified()) {
                    String reason = checkGitHubGuard(activeRepoDir, f);
                    if (reason != null) items.add(new String[]{f, "GUARD", "#DC2626", "blocked", reason});
                    else items.add(new String[]{f, "MODIFIED", "#D97706", "stage", ""});
                }
                for (String f : st.getMissing()) {
                    items.add(new String[]{f, "DELETED", "#DC2626", "rm", ""});
                }
                for (String f : st.getUntracked()) {
                    String reason = checkGitHubGuard(activeRepoDir, f);
                    if (reason != null) items.add(new String[]{f, "GUARD", "#DC2626", "blocked", reason});
                    else items.add(new String[]{f, "UNTRACKED", "#0F766E", "stage", ""});
                }

                ui.post(() -> {
                    tvCurrentBranch.setText("Branch: " + branch);
                    listTrackFiles.removeAllViews();
                    if (items.isEmpty()) {
                        TextView tv = new TextView(this);
                        tv.setText("Working tree bersih. Tidak ada perubahan file.");
                        tv.setTextColor(getColor(R.color.text_secondary));
                        tv.setTextSize(12f);
                        tv.setPadding(8, 24, 8, 24);
                        listTrackFiles.addView(tv);
                        return;
                    }
                    for (String[] it : items) {
                        addTrackRow(it[0], it[1], it[2], it[3], it[4]);
                    }
                });
            } catch (Exception e) {
                ui.post(() -> tvCurrentBranch.setText("Branch: error"));
                logErr("ERROR track: " + e.getMessage());
            }
        });
    }

    private void addTrackRow(String path, String badge, String colorHex, String action, String info) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(16, 18, 16, 18);
        row.setBackground(makeBox(isDarkMode ? "#0D1117" : "#F8FAFC", isDarkMode ? "#30363D" : "#E4E4E7", 2, 6f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, 0, 0, 8);
        row.setLayoutParams(rlp);

        TextView tvPath = new TextView(this);
        tvPath.setText(path);
        tvPath.setFontFeatureSettings("tnum");
        tvPath.setTextSize(12f);
        tvPath.setTextColor(Color.parseColor(isDarkMode ? "#E6EDF3" : "#18181B"));
        tvPath.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvPath);

        TextView tvBadge = new TextView(this);
        tvBadge.setText(badge);
        tvBadge.setTextSize(10f);
        tvBadge.setTypeface(null, android.graphics.Typeface.BOLD);
        tvBadge.setTextColor(Color.parseColor(colorHex));
        tvBadge.setPadding(14, 0, 0, 0);
        row.addView(tvBadge);

        row.setOnClickListener(v -> {
            if ("blocked".equals(action)) {
                Toast.makeText(this, "Ditolak GitHub Guard: " + info, Toast.LENGTH_LONG).show();
                logWarn("SKIP " + path + " -> " + info);
                return;
            }
            executor.execute(() -> {
                try (Git git = Git.open(activeRepoDir)) {
                    if ("stage".equals(action)) {
                        git.add().addFilepattern(path).call();
                        logOk("ADD: " + path);
                    } else if ("rm".equals(action)) {
                        git.rm().addFilepattern(path).call();
                        logWarn("RM: " + path);
                    } else if ("unstage".equals(action)) {
                        git.reset().addPath(path).call();
                        logInfo("UNSTAGE: " + path);
                    }
                    ui.post(this::refreshTrackPanel);
                } catch (Exception e) {
                    logErr("ERROR " + action + " " + path + ": " + e.getMessage());
                }
            });
        });

        listTrackFiles.addView(row);
    }

    private void showBranchDialog() {
        if (activeRepoDir == null || !activeRepoDir.isDirectory() || !new File(activeRepoDir, ".git").isDirectory()) {
            logWarn("Pilih atau INIT repo terlebih dahulu.");
            return;
        }
        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                String current = git.getRepository().getBranch();
                List<Ref> refs = git.branchList().call();
                List<String> names = new ArrayList<>();
                for (Ref r : refs) {
                    String n = r.getName().replace("refs/heads/", "");
                    names.add(n.equals(current) ? n + " (aktif)" : n);
                }
                names.add("+ Buat Branch Baru...");
                String[] arr = names.toArray(new String[0]);

                ui.post(() -> new AlertDialog.Builder(this)
                        .setTitle("Pilih / Ganti Branch")
                        .setItems(arr, (d, which) -> {
                            if (which == arr.length - 1) {
                                showCreateBranchDialog();
                            } else {
                                String target = arr[which].replace(" (aktif)", "");
                                if (!target.equals(current)) {
                                    runCheckoutBranch(target, false);
                                }
                            }
                        })
                        .setNegativeButton("TUTUP", null)
                        .show());
            } catch (Exception e) {
                logErr("ERROR baca branch: " + e.getMessage());
            }
        });
    }

    private void showCreateBranchDialog() {
        EditText et = new EditText(this);
        et.setHint("Nama branch baru (contoh: fitur-ui)");
        et.setSingleLine(true);
        et.setPadding(48, 28, 48, 28);

        new AlertDialog.Builder(this)
                .setTitle("Buat Branch Baru")
                .setView(et)
                .setPositiveButton("BUAT & PINDAH", (d, w) -> {
                    String b = et.getText().toString().trim().replaceAll("[^A-Za-z0-9._/-]", "-");
                    if (b.isEmpty()) {
                        Toast.makeText(this, "Nama branch tidak boleh kosong", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    runCheckoutBranch(b, true);
                })
                .setNegativeButton("BATAL", null)
                .show();
    }

    private void runCheckoutBranch(String branchName, boolean createNew) {
        logCmd(createNew ? ("git checkout -b " + branchName) : ("git checkout " + branchName));
        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                git.checkout()
                        .setCreateBranch(createNew)
                        .setName(branchName)
                        .call();
                logOk("Switched to " + (createNew ? "a new " : "") + "branch '" + branchName + "'");
                ui.post(this::refreshTrackPanel);
            } catch (Exception e) {
                logErr("ERROR checkout: " + e.getMessage());
            }
        });
    }

    private void showAboutDialog() {
        String msg = "Panduan Singkat KirimGit:\n\n"
                + "1. Login dengan akun GitHub (otomatis & sekali saja).\n"
                + "2. Pilih folder di /sdcard/KirimGit/repos/ lewat tombol PILIH, atau buat baru dengan INIT / CLONE.\n"
                + "3. Taruh atau IMPORT file proyek ke repo aktif.\n"
                + "4. Buka tab TRACK & BRANCH untuk tap file yang ingin di-stage, atau ganti/buat branch.\n"
                + "5. Tap COMMIT untuk menyimpan perubahan lokal.\n"
                + "6. Tap PUSH untuk kirim ke GitHub (jika belum ada remote, bisa buat repo otomatis).\n\n"
                + "Author: Danang Kusuma\n"
                + "GitHub: https://github.com/danangkusuma";

        new AlertDialog.Builder(this)
                .setTitle("KirimGit v1.0 — Panduan")
                .setMessage(msg)
                .setPositiveButton("BUKA GITHUB", (d, w) -> {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/danangkusuma")));
                })
                .setNeutralButton("CEK UPDATE", (d, w) -> checkAppUpdate(true))
                .setNegativeButton("TUTUP", null)
                .show();
    }

    private GradientDrawable makeBox(String fillHex, String strokeHex, int strokePx, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        if (strokeHex != null && strokePx > 0) {
            gd.setStroke(strokePx, Color.parseColor(strokeHex));
        }
        float density = getResources().getDisplayMetrics().density;
        gd.setCornerRadius(radiusDp * density);
        return gd;
    }

    private void applyTabColors() {
        String accent = isDarkMode ? "#238636" : "#0F766E";
        String surface = isDarkMode ? "#161B22" : "#FFFFFF";
        String border = isDarkMode ? "#30363D" : "#D4D4D8";
        String textPri = isDarkMode ? "#E6EDF3" : "#18181B";

        Button[] tabs = {tabTerminal, tabTrack, tabHistory};
        for (int i = 0; i < tabs.length; i++) {
            if (tabs[i] == null) continue;
            boolean active = (activeTabIndex == i);
            tabs[i].setBackground(active ? makeBox(accent, null, 0, 6f) : makeBox(surface, border, 2, 6f));
            tabs[i].setTextColor(Color.parseColor(active ? "#FFFFFF" : textPri));
        }
    }

    private void applyTheme() {
        // Palet Dark (GitHub Graphite) vs Light (Warm Stone Paper)
        String bg = isDarkMode ? "#0D1117" : "#F5F5F4";
        String surface = isDarkMode ? "#161B22" : "#FFFFFF";
        String border = isDarkMode ? "#30363D" : "#E4E4E7";
        String textPri = isDarkMode ? "#E6EDF3" : "#18181B";
        String textSec = isDarkMode ? "#8B949E" : "#52525B";
        String accent = isDarkMode ? "#238636" : "#0F766E";
        String termBg = isDarkMode ? "#010409" : "#0D1117";
        String termBorder = isDarkMode ? "#30363D" : "#27272A";

        View rootFrame = findViewById(R.id.rootFrame);
        if (rootFrame != null) rootFrame.setBackgroundColor(Color.parseColor(bg));

        View loginGate = findViewById(R.id.layoutLoginGate);
        if (loginGate != null) loginGate.setBackgroundColor(Color.parseColor(bg));

        TextView tvTitle = findViewById(R.id.tvAppTitle);
        if (tvTitle != null) tvTitle.setTextColor(Color.parseColor(textPri));

        TextView btnTheme = findViewById(R.id.btnTheme);
        if (btnTheme != null) {
            btnTheme.setText(isDarkMode ? "TERANG" : "GELAP");
            btnTheme.setTextColor(Color.parseColor(textSec));
            btnTheme.setBackground(makeBox(surface, border, 2, 6f));
        }

        if (btnAuth != null) {
            btnAuth.setBackground(makeBox(surface, border, 2, 6f));
            String tok = prefs.getString(KEY_TOKEN, "").trim();
            btnAuth.setTextColor(Color.parseColor(tok.isEmpty() ? textSec : (isDarkMode ? "#3FB950" : accent)));
        }

        TextView btnVer = findViewById(R.id.btnVersion);
        if (btnVer != null) {
            btnVer.setBackground(makeBox(surface, border, 2, 6f));
            btnVer.setTextColor(Color.parseColor(textSec));
        }

        View barRepo = findViewById(R.id.barRepo);
        if (barRepo != null) barRepo.setBackground(makeBox(surface, border, 2, 6f));

        TextView tvRepoLabel = findViewById(R.id.tvRepoLabel);
        if (tvRepoLabel != null) tvRepoLabel.setTextColor(Color.parseColor(textSec));
        if (tvActiveRepo != null) tvActiveRepo.setTextColor(Color.parseColor(textPri));

        TextView btnNewGh = findViewById(R.id.btnNewRemoteRepo);
        if (btnNewGh != null) btnNewGh.setBackground(makeBox(accent, null, 0, 6f));

        TextView btnPick = findViewById(R.id.btnPickRepoText);
        if (btnPick != null) btnPick.setTextColor(Color.parseColor(isDarkMode ? "#3FB950" : accent));

        // Tombol aksi utama (flat hairline)
        int[] accentBtns = {R.id.btnInit, R.id.btnCommit, R.id.btnPush, R.id.btnGithubLogin};
        for (int id : accentBtns) {
            View v = findViewById(id);
            if (v instanceof Button) {
                v.setBackground(makeBox(accent, null, 0, 6f));
                ((Button) v).setTextColor(Color.WHITE);
            }
        }
        int[] ghostBtns = {R.id.btnClone, R.id.btnStatus, R.id.btnClear, R.id.btnAdd, R.id.btnPull, R.id.btnLog, R.id.btnImport, R.id.btnOpenVerifyUrl};
        for (int id : ghostBtns) {
            View v = findViewById(id);
            if (v instanceof Button) {
                v.setBackground(makeBox(surface, border, 2, 6f));
                int c = (id == R.id.btnClear) ? Color.parseColor(textSec)
                        : (id == R.id.btnImport ? Color.parseColor(isDarkMode ? "#3FB950" : accent) : Color.parseColor(textPri));
                ((Button) v).setTextColor(c);
            }
        }

        if (panelTrack != null) panelTrack.setBackground(makeBox(surface, border, 2, 6f));
        if (panelHistory != null) panelHistory.setBackground(makeBox(surface, border, 2, 6f));
        TextView tvHistTitle = findViewById(R.id.tvHistoryTitle);
        if (tvHistTitle != null) tvHistTitle.setTextColor(Color.parseColor(textPri));
        TextView tvHistHint = findViewById(R.id.tvHistoryHint);
        if (tvHistHint != null) tvHistHint.setTextColor(Color.parseColor(textSec));
        TextView btnRefHist = findViewById(R.id.btnRefreshHistory);
        if (btnRefHist != null) {
            btnRefHist.setBackground(makeBox(bg, border, 2, 6f));
            btnRefHist.setTextColor(Color.parseColor(textSec));
        }
        if (tvCurrentBranch != null) tvCurrentBranch.setTextColor(Color.parseColor(textPri));
        TextView tvHint = findViewById(R.id.tvTrackHint);
        if (tvHint != null) tvHint.setTextColor(Color.parseColor(textSec));

        TextView btnScan = findViewById(R.id.btnScanGuard);
        if (btnScan != null) {
            btnScan.setBackground(makeBox(bg, border, 2, 6f));
            btnScan.setTextColor(Color.parseColor(isDarkMode ? "#3FB950" : accent));
        }
        TextView btnRef = findViewById(R.id.btnRefreshTrack);
        if (btnRef != null) {
            btnRef.setBackground(makeBox(bg, border, 2, 6f));
            btnRef.setTextColor(Color.parseColor(textSec));
        }
        TextView btnSw = findViewById(R.id.btnSwitchBranch);
        if (btnSw != null) {
            btnSw.setBackground(makeBox(accent, null, 0, 6f));
            btnSw.setTextColor(Color.WHITE);
        }

        if (panelTerminal != null) panelTerminal.setBackground(makeBox(termBg, termBorder, 2, 6f));
        TextView tvTermHdr = findViewById(R.id.tvTermHeader);
        if (tvTermHdr != null) tvTermHdr.setTextColor(Color.parseColor("#8B949E"));

        View boxDev = findViewById(R.id.boxDeviceCode);
        if (boxDev != null) boxDev.setBackground(makeBox(surface, border, 2, 6f));
        if (tvDeviceCode != null) tvDeviceCode.setTextColor(Color.parseColor(isDarkMode ? "#3FB950" : accent));
        if (tvLoginStatus != null) tvLoginStatus.setTextColor(Color.parseColor(textSec));

        if (bannerWebDeploy != null) {
            bannerWebDeploy.setBackground(makeBox(surface, border, 2, 6f));
        }
        TextView tvWebHint = findViewById(R.id.tvWebDeployHint);
        if (tvWebHint != null) {
            tvWebHint.setTextColor(Color.parseColor(textSec));
        }
        TextView btnPub = findViewById(R.id.btnPublishWeb);
        if (btnPub != null) {
            btnPub.setBackground(makeBox(accent, null, 0, 6f));
            btnPub.setTextColor(Color.WHITE);
        }
        updateWebDeployBanner();
        applyTabColors();
        if (activeTabIndex == 1) refreshTrackPanel();
        if (activeTabIndex == 2) refreshHistoryPanel();
    }

    private void updateWebDeployBanner() {
        if (bannerWebDeploy == null) return;
        boolean show = activeRepoDir != null
                && activeRepoDir.isDirectory()
                && new File(activeRepoDir, "index.html").isFile();
        bannerWebDeploy.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private String[] parseGithubOwnerRepo(String remoteUrl) {
        if (remoteUrl == null) return null;
        String u = remoteUrl.trim();
        if (u.endsWith(".git")) u = u.substring(0, u.length() - 4);
        int idx = u.indexOf("github.com/");
        if (idx == -1) return null;
        String tail = u.substring(idx + "github.com/".length());
        String[] parts = tail.split("/");
        if (parts.length < 2 || parts[0].isEmpty() || parts[1].isEmpty()) return null;
        return new String[]{parts[0], parts[1]};
    }

    private void startPublishWebFlow() {
        if (activeRepoDir == null || !new File(activeRepoDir, "index.html").isFile()) {
            logWarn("File index.html tidak ditemukan di repo aktif.");
            return;
        }
        String token = prefs.getString(KEY_TOKEN, "").trim();
        if (token.isEmpty()) {
            checkLoginGate();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Publish ke GitHub Pages?")
                .setMessage("KirimGit akan memastikan file aman sudah di-commit, push ke GitHub, lalu mengaktifkan website publik dari file index.html.\n\nFile sensitif seperti.env akan otomatis dilewati demi keamanan.")
                .setPositiveButton("PUBLISH SEKARANG", (d, w) -> runPublishWeb(token))
                .setNegativeButton("BATAL", null)
                .show();
    }

    private void runPublishWeb(String token) {
        logCmd("kirimgit publish-web --github-pages");
        executor.execute(() -> {
            try {
                // Pastikan sudah git init
                if (!new File(activeRepoDir, ".git").isDirectory()) {
                    Git.init().setDirectory(activeRepoDir).call().close();
                    logInfo("Inisialisasi repo Git lokal otomatis.");
                }

                try (Git git = Git.open(activeRepoDir)) {
                    // 1. Cek perubahan & auto-commit aman (lewati hard-block & file sensitif)
                    Status st = git.status().call();
                    Set<String> cands = new LinkedHashSet<>();
                    cands.addAll(st.getUntracked());
                    cands.addAll(st.getModified());

                    AddCommand addCmd = git.add();
                    int staged = 0;
                    int skipped = 0;
                    for (String path : cands) {
                        if (checkHardBlock(activeRepoDir, path) != null || checkSensitiveReason(activeRepoDir, path) != null) {
                            logWarn(" SKIP (aman): " + path);
                            skipped++;
                            continue;
                        }
                        addCmd.addFilepattern(path);
                        staged++;
                    }
                    if (staged > 0) {
                        addCmd.call();
                        logOk("Auto-stage " + staged + " file aman" + (skipped > 0 ? " (" + skipped + " sensitif di-skip)." : "."));
                    }

                    boolean hasHead = git.getRepository().resolve("HEAD") != null;
                    Status stAfter = git.status().call();
                    boolean hasStaged = !stAfter.getAdded().isEmpty()
                            || !stAfter.getChanged().isEmpty()
                            || !stAfter.getRemoved().isEmpty();

                    if (!hasHead || hasStaged) {
                        String name = prefs.getString(KEY_NAME, prefs.getString(KEY_USER, "KirimGit User"));
                        String email = prefs.getString(KEY_EMAIL, "user@users.noreply.github.com");
                        git.commit()
                                .setAuthor(name, email)
                                .setCommitter(name, email)
                                .setMessage("Deploy web via KirimGit")
                                .call();
                        logOk("Auto-commit: Deploy web via KirimGit");
                    }

                    // 2. Pastikan remote origin ada & mengarah ke GitHub
                    String origin = getOriginUrl(git);
                    if (origin == null || origin.trim().isEmpty()) {
                        String repoName = activeRepoDir.getName();
                        logInfo("Membuat repo publik GitHub: " + repoName + "...");
                        origin = createPublicGithubRepoSync(token, repoName);
                        git.remoteAdd().setName("origin").setUri(new URIish(origin)).call();
                        logOk("Origin terhubung -> " + origin);
                    }

                    String[] ownerRepo = parseGithubOwnerRepo(origin);
                    if (ownerRepo == null) {
                        throw new Exception("Remote origin bukan URL GitHub: " + origin);
                    }
                    String owner = ownerRepo[0];
                    String repo = ownerRepo[1];
                    String branch = git.getRepository().getBranch();

                    // 3. Push branch aktif
                    UsernamePasswordCredentialsProvider creds = getCredentials();
                    Iterable<PushResult> pushResults = git.push()
                            .setRemote("origin")
                            .setCredentialsProvider(creds)
                            .call();
                    for (PushResult pr : pushResults) {
                        for (RemoteRefUpdate upd : pr.getRemoteUpdates()) {
                            RemoteRefUpdate.Status pStatus = upd.getStatus();
                            if (pStatus != RemoteRefUpdate.Status.OK && pStatus != RemoteRefUpdate.Status.UP_TO_DATE) {
                                throw new Exception("Push ditolak: " + pStatus + (upd.getMessage() != null ? " " + upd.getMessage() : ""));
                            }
                        }
                    }
                    logOk("Push berhasil ke branch '" + branch + "'.");

                    // 4. Aktifkan GitHub Pages via REST API
                    String liveUrl = enableOrGetGithubPages(token, owner, repo, branch);
                    logOk("GitHub Pages aktif -> " + liveUrl);
                    logInfo("Catatan: build pertama GitHub Pages biasanya butuh 1-2 menit.");

                    ui.post(() -> showLiveWebDialog(liveUrl));
                }
            } catch (Exception e) {
                logErr("Publish Web gagal: " + e.getMessage());
            }
        });
    }

    private String createPublicGithubRepoSync(String token, String repoName) throws Exception {
        JSONObject payload = new JSONObject()
                .put("name", repoName)
                .put("private", false)
                .put("auto_init", false);
        URL url = new URL("https://api.github.com/user/repos");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Authorization", "Bearer " + token);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.getOutputStream().write(payload.toString().getBytes(StandardCharsets.UTF_8));
        int code = conn.getResponseCode();
        String resp = readHttp(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
        if (code < 200 || code >= 300) {
            throw new Exception("Gagal buat repo GitHub (HTTP " + code + "): " + resp);
        }
        return new JSONObject(resp).getString("clone_url");
    }

    private String enableOrGetGithubPages(String token, String owner, String repo, String branch) throws Exception {
        String apiUrl = "https://api.github.com/repos/" + owner + "/" + repo + "/pages";
        JSONObject payload = new JSONObject()
                .put("source", new JSONObject()
                        .put("branch", branch)
                        .put("path", "/"));

        URL url = new URL(apiUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Authorization", "Bearer " + token);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.getOutputStream().write(payload.toString().getBytes(StandardCharsets.UTF_8));

        int code = conn.getResponseCode();
        String resp = readHttp(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());

        if (code == 201 || code == 200) {
            JSONObject obj = new JSONObject(resp);
            return obj.optString("html_url", "https://" + owner + ".github.io/" + repo + "/");
        } else if (code == 409) {
            // Pages sudah aktif sebelumnya -> ambil URL-nya
            String getResp = httpGetGithub(apiUrl, token);
            JSONObject obj = new JSONObject(getResp);
            return obj.optString("html_url", "https://" + owner + ".github.io/" + repo + "/");
        } else {
            throw new Exception("HTTP " + code + " aktifkan Pages: " + resp);
        }
    }

    private void showLiveWebDialog(String liveUrl) {
        new AlertDialog.Builder(this)
                .setTitle("Website Dipublish")
                .setMessage("Link GitHub Pages kamu:\n\n" + liveUrl + "\n\nCatatan: Untuk publish pertama kali, tunggu sekitar 1-2 menit jika halaman masih 404.")
                .setPositiveButton("BUKA WEBSITE", (d, w) ->
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(liveUrl))))
                .setNeutralButton("SALIN LINK", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("GitHub Pages URL", liveUrl));
                    }
                    Toast.makeText(this, "Link disalin!", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("TUTUP", null)
                .show();
    }

    private String formatRelativeTimeId(long commitTimeMillis) {
        long diffSec = Math.max(0, (System.currentTimeMillis() - commitTimeMillis) / 1000L);
        if (diffSec < 60) return "baru saja";
        long min = diffSec / 60L;
        if (min < 60) return min + " menit lalu";
        long hour = min / 60L;
        if (hour < 24) return hour + " jam lalu";
        long day = hour / 24L;
        if (day < 30) return day + " hari lalu";
        SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());
        return sdf.format(new Date(commitTimeMillis));
    }

    private void refreshHistoryPanel() {
        if (listHistoryCommits == null) return;
        if (activeRepoDir == null || !activeRepoDir.isDirectory() || !new File(activeRepoDir, ".git").isDirectory()) {
            listHistoryCommits.removeAllViews();
            addHistoryMessage("Pilih atau INIT repo terlebih dahulu.");
            return;
        }

        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                if (git.getRepository().resolve("HEAD") == null) {
                    ui.post(() -> {
                        listHistoryCommits.removeAllViews();
                        addHistoryMessage("Belum ada riwayat commit. Tap ADD (GUARD) lalu COMMIT untuk membuat versi pertama.");
                    });
                    return;
                }

                List<RevCommit> commits = new ArrayList<>();
                for (RevCommit c : git.log().setMaxCount(40).call()) {
                    commits.add(c);
                }

                ui.post(() -> {
                    listHistoryCommits.removeAllViews();
                    if (commits.isEmpty()) {
                        addHistoryMessage("Belum ada riwayat versi.");
                        return;
                    }
                    for (int i = 0; i < commits.size(); i++) {
                        addHistoryCard(commits.get(i), i == 0);
                    }
                });
            } catch (Exception e) {
                ui.post(() -> {
                    listHistoryCommits.removeAllViews();
                    addHistoryMessage("Gagal membaca riwayat: " + e.getMessage());
                });
            }
        });
    }

    private void addHistoryMessage(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTextColor(Color.parseColor(isDarkMode ? "#8B949E" : "#52525B"));
        tv.setPadding(8, 24, 8, 24);
        listHistoryCommits.addView(tv);
    }

    private void addHistoryCard(RevCommit commit, boolean isLatest) {
        String shortMsg = commit.getShortMessage().trim();
        if (shortMsg.isEmpty()) shortMsg = "(Tanpa catatan perubahan)";
        String author = commit.getAuthorIdent() != null ? commit.getAuthorIdent().getName() : "User";
        long timeMs = commit.getCommitTime() * 1000L;
        String relTime = formatRelativeTimeId(timeMs);
        String shortHash = commit.getName().substring(0, 7);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(18, 16, 18, 16);
        card.setBackground(makeBox(isDarkMode ? "#0D1117" : "#F8FAFC", isDarkMode ? "#30363D" : "#E4E4E7", 2, 6f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 10);
        card.setLayoutParams(lp);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvMsg = new TextView(this);
        tvMsg.setText(shortMsg);
        tvMsg.setTextSize(13f);
        tvMsg.setTypeface(null, android.graphics.Typeface.BOLD);
        tvMsg.setTextColor(Color.parseColor(isDarkMode ? "#E6EDF3" : "#18181B"));
        tvMsg.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        topRow.addView(tvMsg);

        TextView tvBadge = new TextView(this);
        tvBadge.setText(isLatest ? "TERBARU" : shortHash);
        tvBadge.setTextSize(10f);
        tvBadge.setTypeface(null, android.graphics.Typeface.BOLD);
        tvBadge.setTextColor(Color.parseColor(isLatest ? (isDarkMode ? "#3FB950" : "#0F766E") : (isDarkMode ? "#8B949E" : "#52525B")));
        tvBadge.setPadding(12, 0, 0, 0);
        topRow.addView(tvBadge);

        TextView tvMeta = new TextView(this);
        tvMeta.setText("Oleh " + author + " · " + relTime);
        tvMeta.setTextSize(11f);
        tvMeta.setTextColor(Color.parseColor(isDarkMode ? "#8B949E" : "#52525B"));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mlp.setMargins(0, 6, 0, 0);
        tvMeta.setLayoutParams(mlp);

        card.addView(topRow);
        card.addView(tvMeta);
        card.setOnClickListener(v -> showCommitDetailDialog(commit, isLatest));

        listHistoryCommits.addView(card);
    }

    private void showCommitDetailDialog(RevCommit commit, boolean isLatest) {
        executor.execute(() -> {
            List<String> changedFiles = new ArrayList<>();
            try (Git git = Git.open(activeRepoDir);
                 DiffFormatter df = new DiffFormatter(DisabledOutputStream.INSTANCE)) {
                df.setRepository(git.getRepository());
                RevCommit parent = commit.getParentCount() > 0 ? commit.getParent(0) : null;
                List<DiffEntry> diffs = df.scan(parent != null ? parent.getTree() : null, commit.getTree());
                for (DiffEntry de : diffs) {
                    String typeLabel = "Ubah";
                    if (de.getChangeType() == DiffEntry.ChangeType.ADD) typeLabel = "Tambah";
                    else if (de.getChangeType() == DiffEntry.ChangeType.DELETE) typeLabel = "Hapus";
                    String path = de.getChangeType() == DiffEntry.ChangeType.DELETE ? de.getOldPath() : de.getNewPath();
                    changedFiles.add(typeLabel + ": " + path);
                }
            } catch (Exception ignored) {}

            SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());
            String fullDate = sdf.format(new Date(commit.getCommitTime() * 1000L));
            String author = commit.getAuthorIdent() != null ? commit.getAuthorIdent().getName() : "User";
            String shortHash = commit.getName().substring(0, 7);

            StringBuilder msg = new StringBuilder();
            msg.append("Catatan: ").append(commit.getFullMessage().trim()).append("\n");
            msg.append("Waktu: ").append(fullDate).append("\n");
            msg.append("Oleh: ").append(author).append("\n");
            msg.append("Kode versi: ").append(shortHash).append("\n\n");

            if (changedFiles.isEmpty()) {
                msg.append("File berubah: (tidak ada daftar diff)");
            } else {
                msg.append("File yang berubah (").append(changedFiles.size()).append("):\n");
                for (int i = 0; i < Math.min(changedFiles.size(), 10); i++) {
                    msg.append("• ").append(changedFiles.get(i)).append("\n");
                }
                if (changedFiles.size() > 10) {
                    msg.append("•...dan ").append(changedFiles.size() - 10).append(" file lainnya.\n");
                }
            }

            ui.post(() -> {
                AlertDialog.Builder b = new AlertDialog.Builder(this)
                        .setTitle(isLatest ? "Versi Terbaru" : "Detail Versi Lama")
                        .setMessage(msg.toString())
                        .setNegativeButton("TUTUP", null);

                if (!isLatest) {
                    b.setPositiveButton("KEMBALIKAN KE VERSI INI", (d, w) -> confirmSafeRollback(commit, shortHash));
                }
                b.show();
            });
        });
    }

    private void confirmSafeRollback(RevCommit commit, String shortHash) {
        new AlertDialog.Builder(this)
                .setTitle("Kembalikan File Secara Aman?")
                .setMessage("Isi file proyek akan dikembalikan ke versi \"" + commit.getShortMessage().trim() + "\" (" + shortHash + ").\n\nRiwayat commit lama TIDAK akan dihapus, jadi kamu tetap bisa menyimpan versi baru dengan COMMIT dan PUSH.")
                .setPositiveButton("YA, KEMBALIKAN", (d, w) -> runSafeRollback(commit, shortHash))
                .setNegativeButton("BATAL", null)
                .show();
    }

    private void runSafeRollback(RevCommit commit, String shortHash) {
        logCmd("git checkout " + shortHash + " --. (rollback aman)");
        executor.execute(() -> {
            try (Git git = Git.open(activeRepoDir)) {
                git.checkout()
                        .setStartPoint(commit)
                        .setAllPaths(true)
                        .call();
                logOk("File berhasil dikembalikan ke kondisi versi '" + commit.getShortMessage().trim() + "'.");
                logInfo("Riwayat lama tetap aman. Tap COMMIT jika ingin menyimpan hasil rollback ini sebagai versi baru.");
                ui.post(() -> {
                    Toast.makeText(this, "File dikembalikan ke versi " + shortHash, Toast.LENGTH_SHORT).show();
                    refreshTrackPanel();
                    refreshHistoryPanel();
                });
            } catch (Exception e) {
                logErr("Rollback gagal: " + e.getMessage());
            }
        });
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            if (caps == null) return false;
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isNewerVersion(String remoteTag, String localVer) {
        String r = remoteTag.trim().toLowerCase(Locale.ROOT).replaceFirst("^v", "");
        String l = localVer.trim().toLowerCase(Locale.ROOT).replaceFirst("^v", "");
        String[] rp = r.split("\\.");
        String[] lp = l.split("\\.");
        int len = Math.max(rp.length, lp.length);
        for (int i = 0; i < len; i++) {
            int rv = 0, lv = 0;
            try { if (i < rp.length) rv = Integer.parseInt(rp[i].replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
            try { if (i < lp.length) lv = Integer.parseInt(lp[i].replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
            if (rv != lv) return rv > lv;
        }
        return false;
    }

    private void checkAppUpdate(boolean manual) {
        if (!manual) {
            long last = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L);
            if (System.currentTimeMillis() - last < 24L * 60L * 60L * 1000L) {
                return;
            }
        }
        if (!isOnline()) {
            if (manual) {
                logWarn("Tidak ada koneksi internet. Cek update membutuhkan jaringan.");
                Toast.makeText(this, "Offline — tidak bisa cek update sekarang.", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (manual) {
            logCmd("kirimgit check-update");
        }
        executor.execute(() -> {
            try {
                URL url = new URL(RELEASES_API_URL);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "KirimGit-Android");

                int code = conn.getResponseCode();
                if (code == 404) {
                    if (manual) {
                        logInfo("Belum ada rilis publik di GitHub (v" + APP_VERSION + ").");
                        ui.post(() -> Toast.makeText(this, "Belum ada rilis baru.", Toast.LENGTH_SHORT).show());
                    }
                    return;
                }
                if (code < 200 || code >= 300) {
                    if (manual) {
                        logWarn("Cek update gagal sementara (HTTP " + code + ").");
                    }
                    return;
                }
                String resp = readHttp(conn.getInputStream());
                prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, System.currentTimeMillis()).apply();

                JSONObject obj = new JSONObject(resp);
                String tag = obj.optString("tag_name", "").trim();
                String htmlUrl = obj.optString("html_url", "https://github.com/danangkusuma/KirimGit/releases");
                String notes = obj.optString("body", "").trim();

                if (!tag.isEmpty() && isNewerVersion(tag, APP_VERSION)) {
                    logOk("Update tersedia: " + tag + " (saat ini v" + APP_VERSION + ")");
                    ui.post(() -> {
                        String msg = "Versi baru " + tag + " tersedia (kamu memakai v" + APP_VERSION + ").";
                        if (!notes.isEmpty()) {
                            String shortNotes = notes.length() > 300 ? notes.substring(0, 300) + "..." : notes;
                            msg += "\n\nPerubahan:\n" + shortNotes;
                        }
                        new AlertDialog.Builder(this)
                                .setTitle("Update KirimGit Tersedia")
                                .setMessage(msg)
                                .setPositiveButton("UNDUH RILIS", (d, w) ->
                                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(htmlUrl))))
                                .setNegativeButton("NANTI", null)
                                .show();
                    });
                } else if (manual) {
                    logOk("KirimGit sudah versi terbaru (v" + APP_VERSION + ").");
                    ui.post(() -> Toast.makeText(this, "Sudah versi terbaru (v" + APP_VERSION + ")", Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                if (manual) {
                    logWarn("Jaringan lambat atau tidak stabil: gagal cek update.");
                    ui.post(() -> Toast.makeText(this, "Gagal cek update (jaringan bermasalah).", Toast.LENGTH_SHORT).show());
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
