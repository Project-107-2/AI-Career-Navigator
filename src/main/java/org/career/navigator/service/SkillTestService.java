package org.career.navigator.service;

import org.career.navigator.dto.GeneratedTestResponse;
import org.career.navigator.dto.TestQuestion;
import org.career.navigator.dto.TestSubmitResult;
import org.career.navigator.integration.OllamaClient;
import org.career.navigator.model.Skill;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SkillTestService {

    private static final double PASS_THRESHOLD = 0.7;

    private final OllamaClient ollamaClient;
    private final Map<String, TestSession> sessions = new ConcurrentHashMap<>();
    // userEmail -> (skillId -> best confirmed level 1..5)
    private final Map<String, Map<Long, Integer>> bestLevelsByUser = new ConcurrentHashMap<>();

    public SkillTestService(OllamaClient ollamaClient) {
        this.ollamaClient = ollamaClient;
    }

    public GeneratedTestResponse createTest(
        String userKey, Skill skill, String difficulty, int questionCount)
        throws IOException, InterruptedException {
        String normalizedDifficulty = normalizeDifficulty(difficulty);
        int safeCount = Math.max(1, Math.min(questionCount, 15));

        List<TestQuestion> questions =
            ollamaClient.generateQuestions(skill.getName(), normalizedDifficulty, safeCount);

        String testId = UUID.randomUUID().toString();
        sessions.put(
            testId,
            new TestSession(testId, userKey, skill.getId(), skill.getName(), normalizedDifficulty, questions));

        List<GeneratedTestResponse.PublicQuestion> publicQuestions = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            TestQuestion q = questions.get(i);
            publicQuestions.add(new GeneratedTestResponse.PublicQuestion(i, q.question(), q.options()));
        }

        return new GeneratedTestResponse(
            testId, skill.getId(), skill.getName(), normalizedDifficulty, publicQuestions);
    }

    public TestSubmitResult submitAnswers(String userKey, String testId, List<Integer> answers) {
        TestSession session = sessions.get(testId);
        if (session == null || !Objects.equals(userKey, session.userKey())) {
            return null;
        }
        // Consume an owned attempt exactly once, including concurrent submissions.
        if (!sessions.remove(testId, session)) {
            return null;
        }

        int total = session.questions().size();
        int correct = 0;
        for (int i = 0; i < total; i++) {
            if (answers != null && i < answers.size()) {
                Integer chosen = answers.get(i);
                if (chosen != null && chosen == session.questions().get(i).correctIndex()) {
                    correct++;
                }
            }
        }

        boolean passed = total > 0 && ((double) correct / total) >= PASS_THRESHOLD;
        int confirmedLevel = passed ? targetLevelFor(session.difficulty()) : 0;

        Map<Long, Integer> userLevels =
            bestLevelsByUser.computeIfAbsent(userKey, k -> new ConcurrentHashMap<>());
        int bestLevel = confirmedLevel > 0
            ? userLevels.merge(session.skillId(), confirmedLevel, Integer::max)
            : userLevels.getOrDefault(session.skillId(), 0);

        return new TestSubmitResult(
            session.testId(),
            session.skillId(),
            session.skillName(),
            session.difficulty(),
            total,
            correct,
            passed,
            confirmedLevel,
            bestLevel);
    }

    public Map<Long, Integer> getBestLevels(String userKey) {
        Map<Long, Integer> map = bestLevelsByUser.get(userKey);
        return map == null ? Collections.emptyMap() : new HashMap<>(map);
    }

    private static String normalizeDifficulty(String raw) {
        if (raw == null || raw.isBlank()) {
            return "medium";
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "easy", "лёгкая", "легкая" -> "easy";
            case "hard", "сложная" -> "hard";
            default -> "medium";
        };
    }

    private static int targetLevelFor(String difficulty) {
        return switch (difficulty) {
            case "easy" -> 2;
            case "hard" -> 5;
            default -> 3;
        };
    }

    private record TestSession(
        String testId,
        String userKey,
        Long skillId,
        String skillName,
        String difficulty,
        List<TestQuestion> questions
    ) {}
}
