package com.dpsmpx.analyticaltest;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

final class Question {
    final String category;
    final String text;
    final String[] options;
    final int correctIndex;
    final String explanation;

    private Question(String category, String text, String[] options, int correctIndex,
                     String explanation) {
        this.category = category;
        this.text = text;
        this.options = options;
        this.correctIndex = correctIndex;
        this.explanation = explanation;
    }

    static List<Question> load(Context context) throws IOException, JSONException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (InputStream input = context.getAssets().open("questions.json")) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
        }
        JSONArray array = new JSONArray(output.toString(StandardCharsets.UTF_8.name()));
        List<Question> result = new ArrayList<>();
        HashSet<String> unique = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            String category = item.getString("category");
            String text = item.getString("question");
            JSONArray choices = item.getJSONArray("options");
            if (choices.length() != 4 || !unique.add(text)) {
                throw new JSONException("Некорректное число вариантов или повтор вопроса: " + i);
            }
            String[] options = new String[4];
            for (int j = 0; j < 4; j++) {
                options[j] = choices.getString(j);
            }
            int correct = item.getInt("correctIndex");
            if (correct < 0 || correct >= options.length) {
                throw new JSONException("Некорректный ответ в вопросе " + i);
            }
            result.add(new Question(category, text, options, correct,
                    item.getString("explanation")));
        }
        if (result.size() != 30) {
            throw new JSONException("Ожидалось 30 вопросов, получено " + result.size());
        }
        return result;
    }
}
