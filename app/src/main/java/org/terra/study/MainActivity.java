package org.terra.study;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.view.View;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final int PAPER = 0xfff8f6f1, INK = 0xff172822, GREEN = 0xff285f4b;
    private LinearLayout messages;
    private ScrollView scroll;
    private EditText prompt;
    private TextView attachment;
    private Button send, chats;
    private Uri selected;
    private String selectedName;
    private JSONArray history;
    private JSONObject conversations;
    private String chatId;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(PAPER);
        getWindow().setNavigationBarColor(PAPER);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        try {
            conversations = new JSONObject(getPreferences(0).getString("chats", "{}"));
        } catch (JSONException e) { conversations = new JSONObject(); }

        LinearLayout root = column();
        root.setPadding(dp(18), dp(12), dp(18), dp(12));
        root.setBackgroundColor(PAPER);
        LinearLayout header = new LinearLayout(this);
        TextView title = label("Terra Study", 25);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        chats = new Button(this);
        chats.setText("Чаты");
        chats.setOnClickListener(v -> showChats());
        header.addView(chats);
        root.addView(header);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        messages = column();
        scroll.addView(messages);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        attachment = label("", 13);
        attachment.setVisibility(View.GONE);
        attachment.setOnClickListener(v -> clearAttachment());
        root.addView(attachment);
        LinearLayout composer = new LinearLayout(this);
        composer.setGravity(android.view.Gravity.CENTER_VERTICAL);
        composer.setBackground(round(Color.WHITE, 24));
        Button attach = new Button(this);
        attach.setText("+");
        attach.setContentDescription("Прикрепить файл");
        attach.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, 1);
        });
        composer.addView(attach, new LinearLayout.LayoutParams(dp(54), -2));
        prompt = new EditText(this);
        prompt.setHint("Спроси или пришли задание");
        prompt.setTextColor(INK);
        prompt.setTextSize(15);
        prompt.setMaxLines(5);
        prompt.setBackgroundColor(Color.TRANSPARENT);
        composer.addView(prompt, new LinearLayout.LayoutParams(0, -2, 1));
        send = new Button(this);
        send.setText("↑");
        send.setContentDescription("Отправить");
        send.setOnClickListener(v -> submit());
        composer.addView(send, new LinearLayout.LayoutParams(dp(54), -2));
        root.addView(composer);
        setContentView(root);
        openChat(getPreferences(0).getString("active", ""));
    }

    private void openChat(String id) {
        chatId = id.isEmpty() ? Long.toString(System.currentTimeMillis()) : id;
        history = conversations.optJSONArray(chatId);
        if (history == null) history = new JSONArray();
        messages.removeAllViews();
        clearAttachment();
        if (history.length() == 0) bubble("Что разбираем сегодня?", false);
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            bubble(item.optString("display", item.optString("content")), "user".equals(item.optString("role")));
        }
    }

    private void showChats() {
        java.util.ArrayList<String> ids = new java.util.ArrayList<>();
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        names.add("+ Новый чат");
        conversations.keys().forEachRemaining(ids::add);
        ids.sort(java.util.Collections.reverseOrder());
        for (String id : ids) {
            JSONObject item = conversations.optJSONArray(id).optJSONObject(0);
            String name = item.optString("display", "Чат");
            names.add(name.length() > 44 ? name.substring(0, 44) + "…" : name);
        }
        new AlertDialog.Builder(this).setTitle("Чаты")
            .setItems(names.toArray(new String[0]), (d, i) -> openChat(i == 0 ? "" : ids.get(i - 1))).show();
    }

    private void clearAttachment() {
        selected = null;
        selectedName = null;
        attachment.setVisibility(View.GONE);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 1 || result != RESULT_OK || data == null || data.getData() == null) return;
        selected = data.getData();
        selectedName = "Вложение";
        try (android.database.Cursor cursor = getContentResolver().query(selected, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) selectedName = cursor.getString(0);
        }
        attachment.setText(selectedName + "  ×");
        attachment.setVisibility(View.VISIBLE);
    }

    private void submit() {
        String question = prompt.getText().toString().trim();
        if (question.isEmpty() && selected == null) return;
        if (BuildConfig.ANYMODEL_API_KEY.isEmpty()) {
            Toast.makeText(this, "В этой сборке не настроен ключ Anymodel", Toast.LENGTH_LONG).show();
            return;
        }
        Uri file = selected;
        String filename = selectedName;
        String query = question.isEmpty() ? "Разбери вложение и помоги решить задание." : question;
        String display = filename == null ? query : query + "\n📎 " + filename;
        prompt.setText("");
        clearAttachment();
        if (history.length() == 0) messages.removeAllViews();
        bubble(display, true);
        TextView waiting = bubble("Разбираю задачу…", false);
        send.setEnabled(false);
        chats.setEnabled(false);
        new Thread(() -> {
            try {
                Object content = file == null ? query : attachmentContent(query, file, filename);
                String answer = request(content);
                runOnUiThread(() -> {
                    messages.removeView(waiting);
                    addHistory("user", content, display);
                    addHistory("assistant", answer, answer);
                    bubble(answer, false);
                    saveHistory();
                    send.setEnabled(true);
                    chats.setEnabled(true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    waiting.setText("Не удалось получить ответ. " + e.getMessage());
                    prompt.setText(question);
                    if (file != null) {
                        selected = file;
                        selectedName = filename;
                        attachment.setText(filename + "  ×");
                        attachment.setVisibility(View.VISIBLE);
                    }
                    send.setEnabled(true);
                    chats.setEnabled(true);
                });
            }
        }).start();
    }

    private void addHistory(String role, Object content, String display) {
        try {
            history.put(new JSONObject().put("role", role).put("content", content).put("display", display));
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private void saveHistory() {
        try {
            JSONArray saved = new JSONArray();
            for (int i = 0; i < history.length(); i++) {
                JSONObject item = history.getJSONObject(i);
                saved.put(new JSONObject().put("role", item.getString("role"))
                    .put("content", item.optString("display")).put("display", item.optString("display")));
            }
            conversations.put(chatId, saved);
            getPreferences(0).edit().putString("chats", conversations.toString()).putString("active", chatId).apply();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private Object attachmentContent(String query, Uri file, String filename) throws Exception {
        String mime = getContentResolver().getType(file);
        if (mime == null) mime = "application/octet-stream";
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (InputStream input = getContentResolver().openInputStream(file)) {
            if (input == null) throw new IOException("Файл недоступен.");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (data.size() + count > 10 * 1024 * 1024) throw new IOException("Максимальный размер файла — 10 МБ.");
                data.write(buffer, 0, count);
            }
        }
        if (mime.startsWith("text/")) return query + "\n\n" + new String(data.toByteArray(), StandardCharsets.UTF_8);
        String url = "data:" + mime + ";base64," + Base64.encodeToString(data.toByteArray(), Base64.NO_WRAP);
        JSONObject part = mime.startsWith("image/")
            ? new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", url))
            : new JSONObject().put("type", "file").put("file", new JSONObject().put("filename", filename).put("file_data", url));
        return new JSONArray().put(new JSONObject().put("type", "text").put("text", query)).put(part);
    }

    private String request(Object content) throws Exception {
        JSONArray context = new JSONArray();
        context.put(new JSONObject().put("role", "system").put("content",
            "Помогай с учёбой на языке пользователя. Объясняй ход решения, проверяй результат и уточняй нечитаемые фрагменты вложений."));
        for (int i = Math.max(0, history.length() - 12); i < history.length(); i++) {
            JSONObject item = history.getJSONObject(i);
            context.put(new JSONObject().put("role", item.getString("role")).put("content", item.get("content")));
        }
        context.put(new JSONObject().put("role", "user").put("content", content));
        JSONObject payload = new JSONObject().put("model", "cx/gpt-6.1-terra").put("messages", context);
        HttpURLConnection conn = (HttpURLConnection) new URL("https://anymodel.org/v1/chat/completions").openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(90000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Authorization", "Bearer " + BuildConfig.ANYMODEL_API_KEY);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("Anymodel вернул HTTP " + status + ".");
            try (InputStream input = conn.getInputStream(); ByteArrayOutputStream response = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) response.write(buffer, 0, count);
                String answer = new JSONObject(new String(response.toByteArray(), StandardCharsets.UTF_8))
                    .getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
                if (answer.trim().isEmpty()) throw new IOException("Модель вернула пустой ответ.");
                return answer;
            }
        } finally { conn.disconnect(); }
    }

    private TextView bubble(String text, boolean user) {
        TextView item = label(text, 16);
        item.setPadding(dp(15), dp(12), dp(15), dp(12));
        item.setTextColor(user ? Color.WHITE : INK);
        item.setBackground(round(user ? GREEN : Color.WHITE, 18));
        item.setTextIsSelectable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(user ? dp(34) : 0, dp(7), user ? 0 : dp(20), dp(7));
        messages.addView(item, params);
        item.setAlpha(0f);
        item.setTranslationY(dp(8));
        item.animate().alpha(1).translationY(0).setDuration(180).start();
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        return item;
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(INK);
        return view;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
