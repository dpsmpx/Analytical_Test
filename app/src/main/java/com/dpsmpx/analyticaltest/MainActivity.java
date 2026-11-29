package com.dpsmpx.analyticaltest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(11, 16, 32);
    private static final int SURFACE = Color.rgb(25, 34, 55);
    private static final int BORDER = Color.rgb(48, 61, 86);
    private static final int WHITE = Color.rgb(239, 244, 255);
    private static final int MUTED = Color.rgb(159, 173, 198);
    private static final int ACCENT = Color.rgb(129, 148, 255);
    private static final int CYAN = Color.rgb(82, 217, 204);
    private static final int GREEN = Color.rgb(95, 216, 168);
    private static final int RED = Color.rgb(255, 132, 146);
    private static final long EXAM_LIMIT_MS = 30L * 60_000;
    private static final String[] CATEGORIES = {
            "Логика", "Закономерности", "Анализ данных", "Вероятности", "Оценка решений"
    };

    private enum Screen { HOME, QUIZ, RESULTS, REVIEW, HISTORY }

    private Screen screen = Screen.HOME;
    private List<Question> questions;
    private int[] questionOrder = new int[0];
    // Индекс исходного варианта; -1 = пропущен, -2 = ещё не отвечен.
    private int[] answers = new int[0];
    private int current;
    private int pendingChoice = -1;
    private long seed;
    private long startedAt;
    private boolean practice;
    private boolean feedbackVisible;
    private boolean resultSaved;
    private boolean timeExpired;
    private boolean reviewAll;
    private long durationSeconds;
    private TextView timerLabel;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timerTick = new Runnable() {
        @Override public void run() {
            if (screen != Screen.QUIZ || practice) return;
            if (remainingMs() <= 0) {
                finishTest(true);
                return;
            }
            updateTimerLabel();
            handler.postDelayed(this, 1000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        try {
            questions = Question.load(this);
        } catch (IOException | JSONException error) {
            showFatalError("Не удалось загрузить вопросы: " + error.getMessage());
            return;
        }
        if (state != null) restoreSession(state);
        renderScreen();
    }

    private void restoreSession(Bundle state) {
        try {
            screen = Screen.valueOf(state.getString("screen", "HOME"));
        } catch (IllegalArgumentException error) {
            screen = Screen.HOME;
        }
        questionOrder = state.getIntArray("order");
        answers = state.getIntArray("answers");
        if (questionOrder == null || answers == null || questionOrder.length != answers.length) {
            screen = Screen.HOME;
            questionOrder = new int[0];
            answers = new int[0];
            return;
        }
        practice = state.getBoolean("practice");
        seed = state.getLong("seed");
        startedAt = state.getLong("start");
        current = state.getInt("current");
        pendingChoice = state.getInt("pending", -1);
        feedbackVisible = state.getBoolean("feedback");
        resultSaved = state.getBoolean("saved");
        timeExpired = state.getBoolean("expired");
        reviewAll = state.getBoolean("reviewAll");
        durationSeconds = state.getLong("duration", 0);
        if (current < 0 || (questionOrder.length > 0 && current >= questionOrder.length)) {
            screen = Screen.HOME;
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("screen", screen.name());
        state.putIntArray("order", questionOrder);
        state.putIntArray("answers", answers);
        state.putBoolean("practice", practice);
        state.putLong("seed", seed);
        state.putLong("start", startedAt);
        state.putInt("current", current);
        state.putInt("pending", pendingChoice);
        state.putBoolean("feedback", feedbackVisible);
        state.putBoolean("saved", resultSaved);
        state.putBoolean("expired", timeExpired);
        state.putBoolean("reviewAll", reviewAll);
        state.putLong("duration", durationSeconds);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(timerTick);
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (screen == Screen.QUIZ) {
            new AlertDialog.Builder(this)
                    .setTitle("Прервать прохождение?")
                    .setMessage("Незавершённый тест не будет сохранён.")
                    .setNegativeButton("Продолжить", null)
                    .setPositiveButton("Выйти", (dialog, which) -> showHome())
                    .show();
        } else if (screen == Screen.REVIEW) {
            showResults();
        } else if (screen == Screen.HISTORY || screen == Screen.RESULTS) {
            showHome();
        } else {
            super.onBackPressed();
        }
    }

    private void renderScreen() {
        if (screen == Screen.QUIZ) {
            if (!practice && remainingMs() <= 0) finishTest(true);
            else showQuestion();
        } else if (screen == Screen.RESULTS) showResults();
        else if (screen == Screen.REVIEW) showReview();
        else if (screen == Screen.HISTORY) showHistory();
        else showHome();
    }

    private void startTest(boolean isPractice) {
        practice = isPractice;
        seed = new Random().nextLong();
        List<Integer> indexes = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) indexes.add(i);
        Collections.shuffle(indexes, new Random(seed));
        int count = practice ? Math.min(10, indexes.size()) : indexes.size();
        questionOrder = new int[count];
        for (int i = 0; i < count; i++) questionOrder[i] = indexes.get(i);
        answers = new int[count];
        Arrays.fill(answers, -2);
        current = 0;
        pendingChoice = -1;
        feedbackVisible = false;
        resultSaved = false;
        timeExpired = false;
        durationSeconds = 0;
        startedAt = SystemClock.elapsedRealtime();
        showQuestion();
    }

    private int[] shuffledChoices(int number) {
        List<Integer> list = new ArrayList<>(Arrays.asList(0, 1, 2, 3));
        Collections.shuffle(list, new Random(seed ^ (0x9E3779B97F4A7C15L * (number + 1L))));
        return new int[]{list.get(0), list.get(1), list.get(2), list.get(3)};
    }

    private long remainingMs() {
        return EXAM_LIMIT_MS - (SystemClock.elapsedRealtime() - startedAt);
    }

    private void updateTimerLabel() {
        if (timerLabel == null) return;
        long seconds = Math.max(0, (remainingMs() + 999) / 1000);
        timerLabel.setText(String.format(Locale.getDefault(), "%02d:%02d", seconds / 60, seconds % 60));
        timerLabel.setTextColor(seconds <= 60 ? RED : WHITE);
    }

    private void commitAnswer(int selected) {
        answers[current] = selected;
        if (current + 1 >= questionOrder.length) {
            finishTest(false);
        } else {
            current++;
            pendingChoice = -1;
            feedbackVisible = false;
            showQuestion();
        }
    }

    private void finishTest(boolean expired) {
        handler.removeCallbacks(timerTick);
        timeExpired = expired;
        if (!resultSaved) {
            durationSeconds = Math.max(0, (SystemClock.elapsedRealtime() - startedAt) / 1000);
            if (!practice) durationSeconds = Math.min(durationSeconds, 1800);
            saveResult();
            resultSaved = true;
        }
        showResults();
    }

    private int score() {
        int correct = 0;
        for (int i = 0; i < questionOrder.length; i++) {
            if (answers[i] == questions.get(questionOrder[i]).correctIndex) correct++;
        }
        return correct;
    }

    private Map<String, int[]> categoryScores() {
        Map<String, int[]> stats = new LinkedHashMap<>();
        for (String category : CATEGORIES) stats.put(category, new int[2]);
        for (int i = 0; i < questionOrder.length; i++) {
            Question q = questions.get(questionOrder[i]);
            int[] counts = stats.get(q.category);
            if (counts == null) continue;
            counts[1]++;
            if (answers[i] == q.correctIndex) counts[0]++;
        }
        return stats;
    }

    private JSONArray readHistory() {
        try {
            return new JSONArray(getPreferences(MODE_PRIVATE).getString("history", "[]"));
        } catch (JSONException error) {
            return new JSONArray();
        }
    }

    private void saveResult() {
        try {
            JSONArray old = readHistory();
            JSONArray records = new JSONArray();
            for (int i = Math.max(0, old.length() - 39); i < old.length(); i++) {
                records.put(old.getJSONObject(i));
            }
            JSONObject entry = new JSONObject();
            entry.put("date", System.currentTimeMillis());
            entry.put("practice", practice);
            entry.put("correct", score());
            entry.put("total", questionOrder.length);
            entry.put("seconds", durationSeconds);
            records.put(entry);
            getPreferences(MODE_PRIVATE).edit().putString("history", records.toString()).apply();
        } catch (JSONException ignored) {
            // Некорректный старый элемент не должен прерывать сам тест.
        }
    }

    private void showFatalError(String error) {
        LinearLayout body = page();
        addText(body, "Ошибка запуска", 28, WHITE, true, 0);
        gap(body, 16);
        addText(body, error, 16, RED, false, 0);
    }

    private void showHome() {
        screen = Screen.HOME;
        timerLabel = null;
        handler.removeCallbacks(timerTick);
        LinearLayout body = page();

        TextView eyebrow = addText(body, "A  /  ANALYTICAL TEST", 14, CYAN, true, 1.6f);
        eyebrow.setContentDescription("Analytical Test");
        gap(body, 31);
        addText(body, "Думай\nточнее.", 39, WHITE, true, 0);
        gap(body, 12);
        addText(body, "Прокачай умение видеть закономерности, оценивать доказательства "
                + "и принимать обоснованные решения.", 16, MUTED, false, 0);
        gap(body, 28);

        LinearLayout examCard = card(body);
        addText(examCard, "01  /  ПРОВЕРКА", 12, CYAN, true, 1.3f);
        gap(examCard, 10);
        addText(examCard, "Полный тест  →", 24, WHITE, true, 0);
        gap(examCard, 5);
        addText(examCard, "30 вопросов  ·  30 минут  ·  результат и разбор", 14, MUTED, false, 0);
        examCard.setOnClickListener(v -> startTest(false));
        examCard.setContentDescription("Начать полный тест, 30 вопросов за 30 минут");
        gap(body, 13);

        LinearLayout practiceCard = card(body);
        addText(practiceCard, "02  /  ТРЕНИРОВКА", 12, CYAN, true, 1.3f);
        gap(practiceCard, 10);
        addText(practiceCard, "Практика  →", 24, WHITE, true, 0);
        gap(practiceCard, 5);
        addText(practiceCard, "10 случайных задач  ·  без таймера  ·  подсказки после ответа", 14, MUTED, false, 0);
        practiceCard.setOnClickListener(v -> startTest(true));
        practiceCard.setContentDescription("Начать тренировку, 10 вопросов без таймера");
        gap(body, 28);

        addText(body, "5 направлений", 19, WHITE, true, 0);
        gap(body, 10);
        for (String category : CATEGORIES) {
            addText(body, "•  " + category, 15, MUTED, false, 0);
            gap(body, 6);
        }
        gap(body, 19);

        JSONArray history = readHistory();
        if (history.length() > 0) {
            JSONObject last = history.optJSONObject(history.length() - 1);
            if (last != null) {
                LinearLayout summary = card(body);
                addText(summary, "ПОСЛЕДНИЙ РЕЗУЛЬТАТ", 12, CYAN, true, 1.1f);
                gap(summary, 8);
                addText(summary, last.optInt("correct") + " / " + last.optInt("total")
                        + "  верных ответов", 21, WHITE, true, 0);
            }
        }
        addButton(body, "История прохождений", false, () -> showHistory());
        gap(body, 25);
        addText(body, "Самостоятельный учебный тренажёр. Не является официальным "
                + "тестом Пентагона или диагностикой интеллекта.", 12, MUTED, false, 0);
    }

    private void showQuestion() {
        screen = Screen.QUIZ;
        handler.removeCallbacks(timerTick);
        LinearLayout body = page();
        Question q = questions.get(questionOrder[current]);
        LinearLayout header = row();
        TextView back = label("‹  Выйти", 15, MUTED, false);
        back.setPadding(0, dp(8), dp(10), dp(8));
        back.setOnClickListener(v -> onBackPressed());
        header.addView(back, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView mode = label(practice ? "ПРАКТИКА" : "ТЕСТ", 13, CYAN, true);
        header.addView(mode);
        body.addView(header);
        gap(body, 22);

        addText(body, "Вопрос " + (current + 1) + " из " + questionOrder.length,
                16, MUTED, false, 0);
        gap(body, 10);
        progress(body, (current + 1f) / questionOrder.length, ACCENT, 6);
        gap(body, 26);
        LinearLayout status = row();
        TextView category = label(q.category, 13, CYAN, true);
        category.setPadding(dp(12), dp(8), dp(12), dp(8));
        category.setBackground(shape(Color.rgb(23, 61, 74), Color.rgb(37, 90, 96), 13));
        status.addView(category);
        View spacer = new View(this);
        status.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        if (!practice) {
            timerLabel = label("30:00", 16, WHITE, true);
            timerLabel.setPadding(dp(10), dp(8), dp(10), dp(8));
            timerLabel.setBackground(shape(SURFACE, BORDER, 13));
            status.addView(timerLabel);
            updateTimerLabel();
            handler.postDelayed(timerTick, 1000);
        } else {
            timerLabel = null;
        }
        body.addView(status);
        gap(body, 26);
        addText(body, q.text, 23, WHITE, true, 0);
        gap(body, 23);

        int[] shuffled = shuffledChoices(current);
        for (int i = 0; i < shuffled.length; i++) {
            final int originalIndex = shuffled[i];
            boolean chosen = pendingChoice == originalIndex;
            boolean correct = feedbackVisible && originalIndex == q.correctIndex;
            boolean incorrect = feedbackVisible && chosen && !correct;
            int stroke = correct ? GREEN : incorrect ? RED : chosen ? ACCENT : BORDER;
            int fill = correct ? Color.rgb(24, 62, 60) : incorrect ? Color.rgb(73, 36, 55)
                    : chosen ? Color.rgb(39, 48, 89) : SURFACE;
            LinearLayout option = row();
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setPadding(dp(17), dp(17), dp(17), dp(17));
            option.setBackground(ripple(fill, stroke, 17));
            TextView letter = label(new String[]{"A", "B", "C", "D"}[i], 15,
                    chosen || correct ? WHITE : ACCENT, true);
            letter.setGravity(Gravity.CENTER);
            letter.setBackground(shape(Color.rgb(38, 49, 77), BORDER, 10));
            option.addView(letter, new LinearLayout.LayoutParams(dp(33), dp(35)));
            TextView answer = label(q.options[originalIndex], 16, WHITE, false);
            LinearLayout.LayoutParams answerParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            answerParams.leftMargin = dp(12);
            option.addView(answer, answerParams);
            if (!feedbackVisible) {
                option.setOnClickListener(v -> {
                    pendingChoice = originalIndex;
                    if (practice) feedbackVisible = true;
                    showQuestion();
                });
            }
            option.setContentDescription("Вариант " + letter.getText() + ": " + q.options[originalIndex]);
            body.addView(option);
            gap(body, 11);
        }

        if (feedbackVisible) {
            gap(body, 8);
            LinearLayout feedback = card(body);
            boolean right = pendingChoice == q.correctIndex;
            addText(feedback, right ? "✓ Верно!" : "✕ Пока неверно", 18,
                    right ? GREEN : RED, true, 0);
            gap(feedback, 10);
            addText(feedback, "Правильный ответ: " + q.options[q.correctIndex], 14, WHITE, true, 0);
            gap(feedback, 7);
            addText(feedback, q.explanation, 14, MUTED, false, 0);
            gap(body, 13);
        }
        gap(body, 12);
        if (!feedbackVisible && pendingChoice == -1) {
            addButton(body, "Пропустить вопрос", false, () -> commitAnswer(-1));
        } else {
            addButton(body, current + 1 == questionOrder.length ? "Завершить тест" : "Далее  →",
                    true, () -> commitAnswer(pendingChoice));
        }
        gap(body, 18);
    }

    private void showResults() {
        screen = Screen.RESULTS;
        timerLabel = null;
        handler.removeCallbacks(timerTick);
        LinearLayout body = page();
        addText(body, "РЕЗУЛЬТАТ", 13, CYAN, true, 1.5f);
        gap(body, 18);
        addText(body, timeExpired ? "Время вышло" : "Тест завершён", 31, WHITE, true, 0);
        gap(body, 9);
        addText(body, practice ? "Тренировочная сессия" : "Полный тест · 30 минут", 16, MUTED, false, 0);
        gap(body, 25);

        int correct = score();
        int percent = Math.round(correct * 100f / questionOrder.length);
        ScoreRing ring = new ScoreRing(percent);
        LinearLayout ringHolder = row();
        ringHolder.setGravity(Gravity.CENTER_HORIZONTAL);
        ringHolder.addView(ring, new LinearLayout.LayoutParams(dp(186), dp(186)));
        body.addView(ringHolder);
        gap(body, 10);
        TextView total = addText(body, correct + " из " + questionOrder.length + " правильных", 20, WHITE, true, 0);
        total.setGravity(Gravity.CENTER);
        gap(body, 9);
        int answered = 0;
        for (int answer : answers) if (answer >= 0) answered++;
        TextView detail = addText(body, "Отвечено " + answered + "/" + questionOrder.length
                + "  ·  " + (durationSeconds / 60) + " мин " + (durationSeconds % 60) + " с",
                14, MUTED, false, 0);
        detail.setGravity(Gravity.CENTER);
        gap(body, 33);

        addText(body, "По направлениям", 20, WHITE, true, 0);
        gap(body, 18);
        for (Map.Entry<String, int[]> entry : categoryScores().entrySet()) {
            int[] score = entry.getValue();
            if (score[1] == 0) continue;
            LinearLayout header = row();
            header.addView(label(entry.getKey(), 15, WHITE, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            header.addView(label(score[0] + "/" + score[1], 15, MUTED, true));
            body.addView(header);
            gap(body, 8);
            progress(body, score[0] / (float) score[1], CYAN, 7);
            gap(body, 18);
        }

        addButton(body, "Разобрать ошибки", true, () -> { reviewAll = false; showReview(); });
        addButton(body, "Посмотреть все решения", false,
                () -> { reviewAll = true; showReview(); });
        addButton(body, "Новый тест", false, () -> startTest(practice));
        addButton(body, "На главную", false, this::showHome);
        gap(body, 12);
        addText(body, "Результат отражает только этот учебный набор заданий, "
                + "а не IQ или профессиональную оценку.", 12, MUTED, false, 0);
    }

    private void showReview() {
        screen = Screen.REVIEW;
        LinearLayout body = page();
        addText(body, "РАЗБОР", 13, CYAN, true, 1.5f);
        gap(body, 12);
        addText(body, reviewAll ? "Все решения" : "Работа над ошибками", 27, WHITE, true, 0);
        gap(body, 20);
        int shown = 0;
        for (int i = 0; i < questionOrder.length; i++) {
            Question question = questions.get(questionOrder[i]);
            int selected = answers[i];
            boolean right = selected == question.correctIndex;
            if (!reviewAll && right) continue;
            shown++;
            LinearLayout reviewCard = card(body);
            addText(reviewCard, "ВОПРОС " + (i + 1) + "  ·  " + question.category,
                    12, CYAN, true, 1f);
            gap(reviewCard, 10);
            addText(reviewCard, question.text, 17, WHITE, true, 0);
            gap(reviewCard, 14);
            addText(reviewCard, "Ваш ответ: " + (selected == -1 ? "Пропущено"
                    : selected == -2 ? "Нет ответа" : question.options[selected]),
                    14, right ? GREEN : RED, false, 0);
            gap(reviewCard, 6);
            addText(reviewCard, "Правильный: " + question.options[question.correctIndex],
                    14, GREEN, true, 0);
            gap(reviewCard, 10);
            addText(reviewCard, question.explanation, 14, MUTED, false, 0);
            gap(body, 13);
        }
        if (shown == 0) {
            addText(body, "Все ответы верны — ошибок нет!", 18, GREEN, true, 0);
        }
        gap(body, 12);
        addButton(body, "←  К результатам", true, this::showResults);
    }

    private void showHistory() {
        screen = Screen.HISTORY;
        LinearLayout body = page();
        addText(body, "ПРОГРЕСС", 13, CYAN, true, 1.5f);
        gap(body, 12);
        addText(body, "История тестов", 30, WHITE, true, 0);
        gap(body, 8);
        addText(body, "Результаты сохраняются только на устройстве.", 14, MUTED, false, 0);
        gap(body, 22);
        JSONArray history = readHistory();
        if (history.length() == 0) {
            addText(body, "Пока нет прохождений. Самое время начать!", 17, MUTED, false, 0);
        }
        DateFormat dateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT,
                Locale.getDefault());
        for (int i = history.length() - 1; i >= 0; i--) {
            JSONObject item = history.optJSONObject(i);
            if (item == null) continue;
            LinearLayout historyCard = card(body);
            addText(historyCard, item.optBoolean("practice") ? "ТРЕНИРОВКА" : "ПОЛНЫЙ ТЕСТ",
                    12, CYAN, true, 1f);
            gap(historyCard, 8);
            addText(historyCard, item.optInt("correct") + " / " + item.optInt("total")
                    + " правильных", 21, WHITE, true, 0);
            gap(historyCard, 7);
            addText(historyCard, dateFormat.format(new java.util.Date(item.optLong("date")))
                    + "  ·  " + (item.optLong("seconds") / 60) + " мин", 13, MUTED, false, 0);
            gap(body, 12);
        }
        gap(body, 13);
        addButton(body, "←  На главную", true, this::showHome);
    }

    private LinearLayout page() {
        FrameLayout root = new FrameLayout(this);
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{BG, Color.rgb(14, 24, 46), BG});
        root.setBackground(background);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(22), dp(28), dp(22), dp(28));
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll);
        setContentView(root);
        // Android 15 принудительно включает edge-to-edge для targetSdk 35.
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int top;
            int bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                top = bars.top;
                bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(0, top, 0, bottom);
            return insets;
        });
        root.requestApplyInsets();
        return body;
    }

    private LinearLayout row() {
        LinearLayout result = new LinearLayout(this);
        result.setGravity(Gravity.CENTER_VERTICAL);
        result.setOrientation(LinearLayout.HORIZONTAL);
        return result;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(19), dp(21), dp(19), dp(21));
        content.setBackground(ripple(SURFACE, BORDER, 20));
        parent.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return content;
    }

    private TextView label(String content, float sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(content);
        view.setTextColor(color);
        view.setTextSize(sp);
        view.setIncludeFontPadding(false);
        view.setLineSpacing(dp(3), 1f);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private TextView addText(LinearLayout parent, String content, float sp, int color,
                             boolean bold, float letterSpacing) {
        TextView view = label(content, sp, color, bold);
        if (letterSpacing != 0) view.setLetterSpacing(letterSpacing / 10f);
        parent.addView(view);
        return view;
    }

    private void gap(LinearLayout parent, int dp) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(dp)));
    }

    private void addButton(LinearLayout parent, String title, boolean primary, Runnable action) {
        TextView button = label(title, 16, primary ? BG : WHITE, true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(53));
        button.setPadding(dp(15), dp(13), dp(15), dp(13));
        button.setBackground(ripple(primary ? ACCENT : SURFACE, primary ? ACCENT : BORDER, 15));
        button.setOnClickListener(v -> action.run());
        parent.addView(button, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        gap(parent, 11);
    }

    private void progress(LinearLayout parent, float amount, int color, int height) {
        LinearLayout track = row();
        track.setBackground(shape(BORDER, BORDER, height / 2));
        track.setClipToOutline(true);
        View fill = new View(this);
        fill.setBackgroundColor(color);
        track.addView(fill, new LinearLayout.LayoutParams(0, dp(height), Math.max(0.001f, amount)));
        track.addView(new View(this), new LinearLayout.LayoutParams(
                0, dp(height), Math.max(0.001f, 1f - amount)));
        parent.addView(track, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(height)));
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private RippleDrawable ripple(int fill, int stroke, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(55, 200, 210, 255)),
                shape(fill, stroke, radius), null);
    }

    private int dp(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private final class ScoreRing extends View {
        private final int percent;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ScoreRing(int percent) {
            super(MainActivity.this);
            this.percent = percent;
            setContentDescription(percent + " процентов правильных ответов");
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = Math.min(cx, cy) - dp(15);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(dp(12));
            paint.setColor(BORDER);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setColor(CYAN);
            canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius,
                    -90, percent * 3.6f, false, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            paint.setTextSize(dp(42));
            canvas.drawText(percent + "%", cx, cy + dp(12), paint);
        }
    }
}
