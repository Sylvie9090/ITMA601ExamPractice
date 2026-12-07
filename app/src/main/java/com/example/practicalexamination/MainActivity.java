package com.example.practicalexamination;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Patterns;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final String OLD_EMULATOR_API_URL = "http://10.0.2.2/PracticalExamination/api/index.php";
    private static final int MAX_PDF_BYTES = 15 * 1024 * 1024;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ArrayList<PrintRequest> requests = new ArrayList<>();
    private LinearLayout content;
    private String token;
    private JSONObject signedInUser;
    private boolean showingHistory;
    private Uri selectedPdf;
    private TextView selectedPdfLabel;
    private ActivityResultLauncher<String[]> pdfPicker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        content = findViewById(R.id.content);
        pdfPicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null) {
                selectedPdf = uri;
                if (selectedPdfLabel != null) {
                    selectedPdfLabel.setText(displayName(uri));
                }
            }
        });
        renderWelcome();
    }

    @Override
    protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private void renderWelcome() {
        content.removeAllViews();
        content.setGravity(Gravity.CENTER_HORIZONTAL);

        View spacer = new View(this);
        content.addView(spacer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(70)));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_print_logo);
        logo.setAdjustViewBounds(true);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(120), dp(120));
        logoParams.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(logo, logoParams);

        TextView title = new TextView(this);
        title.setText("Campus Print");
        title.setTextSize(30);
        title.setTextColor(0xFF172033);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(18), 0, dp(8));
        content.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView subtitle = new TextView(this);
        subtitle.setText("Submit and track print requests");
        subtitle.setTextSize(16);
        subtitle.setTextColor(0xFF667085);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(dp(20), dp(4), dp(20), dp(34));
        content.addView(subtitle, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Button getStarted = new Button(this);
        getStarted.setText("Get Started");
        getStarted.setAllCaps(false);
        getStarted.setTextSize(17);
        getStarted.setTextColor(0xFFFFFFFF);
        getStarted.setOnClickListener(view -> renderLogin());
        GradientDrawable buttonBackground = new GradientDrawable();
        buttonBackground.setColor(0xFF2F68D8);
        buttonBackground.setCornerRadius(dp(14));
        getStarted.setBackground(buttonBackground);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                dp(260), dp(56));
        buttonParams.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(getStarted, buttonParams);
    }

    private void renderLogin() {
        renderLogin("");
    }

    private void renderLogin(String usernamePrefill) {
        content.removeAllViews();
        content.setGravity(Gravity.CENTER_HORIZONTAL);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_print_logo);
        logo.setAdjustViewBounds(true);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(78), dp(78));
        logoParams.topMargin = dp(42);
        logoParams.bottomMargin = dp(8);
        content.addView(logo, logoParams);

        addHeading("Sign in");
        addSecondaryText("Welcome back");
        EditText username = addField("Username", InputType.TYPE_CLASS_TEXT);
        username.setText(usernamePrefill);
        EditText password = addField("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addButton("Sign in", () -> {
            JSONObject body = new JSONObject();
            try {
                body.put("username", username.getText().toString().trim());
                body.put("password", password.getText().toString());
            } catch (JSONException exception) {
                showMessage("Unable to sign in");
                return;
            }
            runApi(() -> postJson("login", body), response -> {
                token = response.optString("token");
                signedInUser = response.optJSONObject("user");
                if (token.isEmpty() || signedInUser == null) {
                    showMessage("Unable to sign in");
                    return;
                }
                showingHistory = false;
                renderDashboard();
                loadRequests();
            });
        });
        addSecondaryAction("Create account", this::showSignUpForm);
    }

    private String getConfiguredApiUrl() {
        String savedUrl = getSharedPreferences("settings", MODE_PRIVATE).getString("api_url", null);
        if (savedUrl == null || OLD_EMULATOR_API_URL.equals(savedUrl)) {
            savedUrl = BuildConfig.API_URL;
            getSharedPreferences("settings", MODE_PRIVATE).edit()
                    .putString("api_url", savedUrl)
                    .apply();
        }
        return savedUrl;
    }

    private void showSignUpForm() {
        content.removeAllViews();
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        addHeading("Create account");
        addSecondaryText("Enter your details");

        EditText name = addField("Full name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText email = addField("Email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText phone = addField("Phone", InputType.TYPE_CLASS_PHONE);
        EditText username = addField("Username", InputType.TYPE_CLASS_TEXT);
        EditText password = addField("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Spinner role = addSpinner(new String[]{"Staff requester", "Print operator"});

        addButton("Create account", () -> {
            String nameValue = name.getText().toString().trim();
            String emailValue = email.getText().toString().trim();
            String phoneValue = phone.getText().toString().trim();
            String usernameValue = username.getText().toString().trim();
            String passwordValue = password.getText().toString();
            long digits = phoneValue.chars().filter(Character::isDigit).count();
            if (nameValue.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(emailValue).matches()
                    || !phoneValue.matches("^[+]?[0-9(). -]+$") || digits < 10
                    || usernameValue.length() < 3 || passwordValue.length() < 8) {
                showMessage("Check the name, email, phone, username, and password");
                return;
            }

            JSONObject body = new JSONObject();
            try {
                body.put("full_name", nameValue);
                body.put("email", emailValue);
                body.put("phone", phoneValue);
                body.put("username", usernameValue);
                body.put("password", passwordValue);
                body.put("role", role.getSelectedItemPosition() == 1
                        ? "print_operator" : "staff_requester");
            } catch (JSONException exception) {
                showMessage("Unable to create account");
                return;
            }

            runApi(() -> postJson("signup", body), response -> {
                renderLogin(usernameValue);
                showMessage("Account created. Sign in.");
            });
        });
        addSecondaryAction("Back to sign in", this::renderLogin);
    }

    private void renderDashboard() {
        content.removeAllViews();
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        String role = signedInUser.optString("role");
        addHeading("print_operator".equals(role) ? "Operator dashboard" : "Requester dashboard");
        addText(signedInUser.optString("full_name") + " · " + roleLabel(role));
        addButton("Sign out", this::signOut);

        if ("staff_requester".equals(role)) {
            addButton("New request", () -> showRequestForm(null));
        } else {
            addButton(showingHistory ? "Active jobs" : "Cancelled jobs",
                    () -> {
                        showingHistory = !showingHistory;
                        renderDashboard();
                        loadRequests();
                    });
            addButton("Register staff requester", this::showRegisterForm);
        }

        addHeading("print_operator".equals(role)
                ? (showingHistory ? "Cancelled jobs" : "Active jobs")
                : "My requests");
        addButton("Refresh", this::loadRequests);
        if (requests.isEmpty()) {
            addText("No requests");
        }
        for (PrintRequest request : requests) {
            addRequestCard(request);
        }
    }

    private void showRequestForm(PrintRequest request) {
        selectedPdf = null;
        content.removeAllViews();
        addHeading(request == null ? "New request" : "Edit request");
        EditText title = addField("Document title", InputType.TYPE_CLASS_TEXT);
        EditText pages = addField("Pages", InputType.TYPE_CLASS_NUMBER);
        EditText copies = addField("Copies", InputType.TYPE_CLASS_NUMBER);
        Spinner mode = addSpinner(new String[]{"Black and white", "Colour"});
        if (request != null) {
            title.setText(request.title);
            pages.setText(String.valueOf(request.pages));
            copies.setText(String.valueOf(request.copies));
            mode.setSelection("colour".equals(request.mode) ? 1 : 0);
        }
        selectedPdfLabel = addText(request == null ? "No PDF selected" : "Current PDF kept unless replaced");
        addButton("Choose PDF", () -> pdfPicker.launch(new String[]{"application/pdf"}));
        addButton(request == null ? "Submit" : "Save", () ->
                submitRequest(request, title.getText().toString().trim(), pages.getText().toString().trim(),
                        copies.getText().toString().trim(), mode.getSelectedItemPosition() == 1 ? "colour" : "black_and_white"));
        addButton("Back", () -> {
            renderDashboard();
            loadRequests();
        });
    }

    private void submitRequest(PrintRequest request, String title, String pages, String copies, String mode) {
        int pageCount;
        int copyCount;
        try {
            pageCount = Integer.parseInt(pages);
            copyCount = Integer.parseInt(copies);
        } catch (NumberFormatException exception) {
            showMessage("Enter valid page and copy counts");
            return;
        }
        if (title.isEmpty() || pageCount < 1 || copyCount < 1) {
            showMessage("Check the title, pages, and copies");
            return;
        }
        if (request == null && selectedPdf == null) {
            showMessage("Choose a PDF");
            return;
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("document_title", title);
        fields.put("page_count", String.valueOf(pageCount));
        fields.put("copies", String.valueOf(copyCount));
        fields.put("print_mode", mode);
        runApi(() -> upload(request == null ? "requests" : "requests/" + request.id + "/update", fields, selectedPdf),
                response -> {
                    selectedPdf = null;
                    showingHistory = false;
                    renderDashboard();
                    loadRequests();
                    showMessage(request == null ? "Submitted" : "Saved");
                });
    }

    private void showRegisterForm() {
        content.removeAllViews();
        addHeading("Register staff requester");
        EditText name = addField("Full name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText email = addField("Email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText phone = addField("Phone", InputType.TYPE_CLASS_PHONE);
        EditText username = addField("Username", InputType.TYPE_CLASS_TEXT);
        EditText password = addField("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addButton("Register", () -> {
            String emailValue = email.getText().toString().trim();
            String phoneValue = phone.getText().toString().trim();
            long digits = phoneValue.chars().filter(Character::isDigit).count();
            if (name.getText().toString().trim().isEmpty()
                    || !Patterns.EMAIL_ADDRESS.matcher(emailValue).matches()
                    || !phoneValue.matches("^[+]?[0-9(). -]+$") || digits < 10
                    || username.getText().toString().trim().length() < 3
                    || password.getText().toString().length() < 8) {
                showMessage("Check the name, email, phone, username, and password");
                return;
            }
            JSONObject body = new JSONObject();
            try {
                body.put("full_name", name.getText().toString().trim());
                body.put("email", emailValue);
                body.put("phone", phoneValue);
                body.put("username", username.getText().toString().trim());
                body.put("password", password.getText().toString());
            } catch (JSONException exception) {
                showMessage("Unable to register");
                return;
            }
            runApi(() -> postJson("register", body), response -> {
                renderDashboard();
                loadRequests();
                showMessage("Registered");
            });
        });
        addButton("Back", () -> renderDashboard());
    }

    private void addRequestCard(PrintRequest request) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable cardBackground = new GradientDrawable();
        cardBackground.setColor(0xFFFFFFFF);
        cardBackground.setStroke(dp(1), 0xFFE6EAF0);
        cardBackground.setCornerRadius(dp(16));
        card.setBackground(cardBackground);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(0, dp(6), 0, dp(6));
        content.addView(card, cardParams);

        TextView title = new TextView(this);
        title.setText(request.title);
        title.setTextSize(18);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(title);
        addCardText(card, "Status: " + request.status.replace('_', ' '));
        addCardText(card, request.pages + " pages · " + request.copies + " copies · " + modeLabel(request.mode));
        if ("print_operator".equals(signedInUser.optString("role"))) {
            addCardText(card, "Requester: " + request.requesterName);
        }
        addCardText(card, request.createdAt);
        addCardButton(card, "Open PDF", () -> openPdf(request));
        if ("staff_requester".equals(signedInUser.optString("role"))) {
            if ("pending".equals(request.status)) {
                addCardButton(card, "Edit", () -> showRequestForm(request));
            }
            if ("pending".equals(request.status) || "in_progress".equals(request.status)) {
                addCardButton(card, "Cancel request", () -> confirmCancel(request));
            }
        } else if ("print_operator".equals(signedInUser.optString("role")) && !showingHistory) {
            if ("pending".equals(request.status)) {
                addCardButton(card, "Start", () -> changeStatus(request, "in_progress"));
            } else if ("in_progress".equals(request.status)) {
                addCardButton(card, "Ready", () -> changeStatus(request, "ready"));
            }
        }
    }

    private void confirmCancel(PrintRequest request) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setMessage("Cancel this request?")
                .setNegativeButton("No", null)
                .setPositiveButton("Yes", (dialog, which) -> runApi(
                        () -> postJson("requests/" + request.id + "/cancel", new JSONObject()),
                        response -> {
                            loadRequests();
                            showMessage("Cancelled");
                        }))
                .show();
    }

    private void changeStatus(PrintRequest request, String status) {
        JSONObject body = new JSONObject();
        try {
            body.put("status", status);
        } catch (JSONException exception) {
            showMessage("Unable to update");
            return;
        }
        runApi(() -> postJson("requests/" + request.id + "/status", body), response -> {
            loadRequests();
            showMessage("Updated");
        });
    }

    private void loadRequests() {
        if (token == null) {
            return;
        }
        String path = showingHistory ? "requests?history=1" : "requests";
        runApi(() -> getJson(path), response -> {
            requests.clear();
            JSONArray items = response.optJSONArray("requests");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.optJSONObject(i);
                    if (item != null) {
                        requests.add(new PrintRequest(item));
                    }
                }
            }
            renderDashboard();
        });
    }

    private void openPdf(PrintRequest request) {
        runApi(() -> downloadPdf(request), file -> {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/pdf");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException exception) {
                showMessage("No PDF viewer installed");
            }
        });
    }

    private void signOut() {
        String oldToken = token;
        token = null;
        signedInUser = null;
        requests.clear();
        renderLogin();
        executor.execute(() -> {
            try {
                requestJson("POST", "logout", new JSONObject(), oldToken);
            } catch (Exception exception) {
                runOnUiThread(() -> showMessage("Sign out failed on server"));
            }
        });
    }

    private <T> void runApi(ApiCall<T> call, ApiSuccess<T> success) {
        executor.execute(() -> {
            try {
                T result = call.run();
                runOnUiThread(() -> success.accept(result));
            } catch (Exception exception) {
                String message;
                if (exception instanceof UnknownHostException || exception instanceof ConnectException) {
                    message = "Cannot reach server. Check XAMPP is running and USB forwarding is active.";
                } else {
                    message = exception.getMessage() == null ? "Request failed" : exception.getMessage();
                }
                runOnUiThread(() -> showMessage(message));
            }
        });
    }

    private JSONObject getJson(String path) throws Exception {
        return requestJson("GET", path, null, token);
    }

    private JSONObject postJson(String path, JSONObject body) throws Exception {
        return requestJson("POST", path, body, token);
    }

    private JSONObject requestJson(String method, String path, JSONObject body, String authToken) throws Exception {
        HttpURLConnection connection = openConnection(method, path, authToken);
        if (body != null) {
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setDoOutput(true);
            connection.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        return readJsonResponse(connection);
    }

    private JSONObject upload(String path, Map<String, String> fields, Uri pdf) throws Exception {
        byte[] pdfBytes = null;
        if (pdf != null) {
            try (InputStream input = getContentResolver().openInputStream(pdf)) {
                if (input == null) {
                    throw new IOException("Unable to read PDF");
                }
                pdfBytes = readLimited(input, MAX_PDF_BYTES);
            }
            if (pdfBytes.length < 5 || !new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
                throw new IOException("Choose a valid PDF");
            }
        }

        String boundary = "----PrintRequest" + System.currentTimeMillis();
        HttpURLConnection connection = openConnection("POST", path, token);
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        connection.setDoOutput(true);
        try (java.io.OutputStream output = connection.getOutputStream()) {
            for (Map.Entry<String, String> entry : fields.entrySet()) {
                write(output, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + entry.getKey()
                        + "\"\r\n\r\n" + entry.getValue() + "\r\n");
            }
            if (pdfBytes != null) {
                write(output, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"document.pdf\""
                        + "\r\nContent-Type: application/pdf\r\n\r\n");
                output.write(pdfBytes);
                write(output, "\r\n");
            }
            write(output, "--" + boundary + "--\r\n");
        }
        return readJsonResponse(connection);
    }

    private File downloadPdf(PrintRequest request) throws Exception {
        HttpURLConnection connection = openConnection("GET", "requests/" + request.id + "/file", token);
        int status = connection.getResponseCode();
        if (status < 200 || status >= 300) {
            throw new IOException(errorMessage(connection));
        }
        File file = new File(getCacheDir(), "request-" + request.id + ".pdf");
        try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(file)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
        }
        connection.disconnect();
        return file;
    }

    private HttpURLConnection openConnection(String method, String path, String authToken) throws Exception {
        String route = path;
        String query = "";
        int queryAt = path.indexOf('?');
        if (queryAt >= 0) {
            route = path.substring(0, queryAt);
            query = "&" + path.substring(queryAt + 1);
        }
        String baseUrl = getConfiguredApiUrl();
        String endpoint = baseUrl + "?path=" + URLEncoder.encode(route, "UTF-8") + query;
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        if (authToken != null) {
            connection.setRequestProperty("Authorization", "Bearer " + authToken);
        }
        return connection;
    }

    private JSONObject readJsonResponse(HttpURLConnection connection) throws Exception {
        int status = connection.getResponseCode();
        InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
        byte[] bytes;
        try (InputStream input = stream) {
            bytes = input == null ? new byte[0] : readLimited(input, 1024 * 1024);
        }
        connection.disconnect();
        JSONObject response = bytes.length == 0 ? new JSONObject() : new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        if (status < 200 || status >= 300) {
            throw new IOException(response.optString("error", "Request failed (" + status + ")"));
        }
        return response;
    }

    private String errorMessage(HttpURLConnection connection) throws IOException {
        InputStream stream = connection.getErrorStream();
        if (stream == null) {
            return "Request failed (" + connection.getResponseCode() + ")";
        }
        try (InputStream input = stream) {
            JSONObject response = new JSONObject(new String(readLimited(input, 1024 * 1024), StandardCharsets.UTF_8));
            return response.optString("error", "Request failed");
        } catch (JSONException exception) {
            return "Request failed (" + connection.getResponseCode() + ")";
        }
    }

    private static byte[] readLimited(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > limit) {
                throw new IOException("PDF must be no larger than 15 MB");
            }
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    private static void write(java.io.OutputStream output, String text) throws IOException {
        output.write(text.getBytes(StandardCharsets.UTF_8));
    }

    private void addHeading(String value) {
        TextView heading = addText(value);
        heading.setTextSize(26);
        heading.setTextColor(0xFF172033);
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(0, dp(4), 0, dp(4));
    }

    private void addSecondaryText(String value) {
        TextView view = addText(value);
        view.setTextSize(15);
        view.setTextColor(0xFF667085);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, 0, 0, dp(16));
    }

    private void addSecondaryAction(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(0xFF2F68D8);
        button.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        button.setOnClickListener(view -> action.run());
        content.addView(button, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
    }

    private TextView addText(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(16);
        view.setPadding(0, dp(4), 0, dp(4));
        content.addView(view, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return view;
    }

    private void addCardText(LinearLayout card, String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(14);
        view.setPadding(0, dp(3), 0, dp(3));
        card.addView(view);
    }

    private EditText addField(String hint, int inputType) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setInputType(inputType);
        field.setTextSize(16);
        field.setTextColor(0xFF172033);
        field.setHintTextColor(0xFF667085);
        field.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xFFFFFFFF);
        background.setStroke(dp(1), 0xFFDDE3EC);
        background.setCornerRadius(dp(12));
        field.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        params.setMargins(0, dp(5), 0, dp(10));
        content.addView(field, params);
        return field;
    }

    private Spinner addSpinner(String[] values) {
        Spinner spinner = new Spinner(this);
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, values));
        content.addView(spinner, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
        return spinner;
    }

    private void addButton(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTextColor(0xFFFFFFFF);
        button.setOnClickListener(view -> action.run());
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xFF2F68D8);
        background.setCornerRadius(dp(12));
        button.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        params.setMargins(0, dp(5), 0, dp(8));
        content.addView(button, params);
    }

    private void addCardButton(LinearLayout card, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(view -> action.run());
        card.addView(button, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private String displayName(Uri uri) {
        String name = null;
        try (android.database.Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0);
            }
        }
        return name == null ? "PDF selected" : name;
    }

    private void showMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private String roleLabel(String role) {
        return "print_operator".equals(role) ? "Print operator" : "Staff requester";
    }

    private String modeLabel(String mode) {
        return "colour".equals(mode) ? "Colour" : "Black and white";
    }

    private interface ApiCall<T> {
        T run() throws Exception;
    }

    private interface ApiSuccess<T> {
        void accept(T value);
    }

    private static final class PrintRequest {
        final int id;
        final String title;
        final int pages;
        final int copies;
        final String mode;
        final String status;
        final String requesterName;
        final String createdAt;

        PrintRequest(JSONObject data) {
            id = data.optInt("request_id");
            title = data.optString("document_title");
            pages = data.optInt("page_count");
            copies = data.optInt("copies");
            mode = data.optString("print_mode");
            status = data.optString("status");
            requesterName = data.optString("requester_name");
            createdAt = data.optString("created_at");
        }
    }
}
