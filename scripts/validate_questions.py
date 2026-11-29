#!/usr/bin/env python3
"""Проверяет исходный банк вопросов без Android SDK и сторонних библиотек."""

import json
from collections import Counter
from pathlib import Path


PATH = Path(__file__).resolve().parents[1] / "app/src/main/assets/questions.json"
CATEGORIES = {
    "Логика", "Закономерности", "Анализ данных", "Вероятности", "Оценка решений"
}


def main():
    questions = json.loads(PATH.read_text(encoding="utf-8"))
    assert isinstance(questions, list) and len(questions) == 30, "Нужно ровно 30 вопросов"
    counts = Counter()
    seen = set()
    for n, q in enumerate(questions, 1):
        assert set(q) == {"category", "question", "options", "correctIndex", "explanation"}, n
        assert isinstance(q["category"], str) and q["category"] in CATEGORIES, n
        assert isinstance(q["question"], str) and len(q["question"]) > 15, n
        assert q["question"] not in seen, f"Повтор вопроса {n}"
        seen.add(q["question"])
        assert isinstance(q["options"], list) and len(q["options"]) == 4, n
        assert len(set(q["options"])) == 4 and all(isinstance(v, str) and v for v in q["options"]), n
        assert type(q["correctIndex"]) is int and 0 <= q["correctIndex"] < 4, n
        assert isinstance(q["explanation"], str) and len(q["explanation"]) >= 12, n
        counts[q["category"]] += 1
    assert set(counts) == CATEGORIES and all(count == 6 for count in counts.values())
    print("PASS: 30 unique questions, 4 choices each, 5 categories × 6 questions, valid answers.")


if __name__ == "__main__":
    main()

