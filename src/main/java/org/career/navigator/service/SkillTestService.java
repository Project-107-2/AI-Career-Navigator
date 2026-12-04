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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SkillTestService {

    public static final int QUESTION_COUNT = 6;
    public static final double MAX_SCORE = 10.0;
    private static final String MIXED = "mixed";

    private final OllamaClient ollamaClient;
    private final Map<String, TestSession> sessions = new ConcurrentHashMap<>();
    // Same storage model as before: sessions and best levels live in this JVM.
    private final Map<String, Map<Long, Integer>> bestLevelsByUser = new ConcurrentHashMap<>();

    public SkillTestService(OllamaClient ollamaClient) {
        this.ollamaClient = Objects.requireNonNull(ollamaClient);
    }

    public GeneratedTestResponse createTest(String userKey, Skill skill)
        throws IOException, InterruptedException {
        if (userKey == null || userKey.isBlank()) {
            throw new IllegalArgumentException("User is required");
        }
        Objects.requireNonNull(skill, "Skill is required");

        List<TestQuestion> generated = ollamaClient.generateMixedQuestions(skill.getName());
        if (generated == null || generated.size() != QUESTION_COUNT
            || generated.stream().anyMatch(Objects::isNull)) {
            throw new IOException("Ollama must return exactly six questions");
        }
        List<TestQuestion> questions = List.copyOf(generated);
        var seen = new HashSet<String>();
        for (TestQuestion question : questions) {
            String normalized = question.question().replaceAll("\\s+", " ")
                .trim().toLowerCase(Locale.ROOT);
            if (!seen.add(normalized)) throw new IOException("Duplicate generated question");
        }
        for (String difficulty : List.of("easy", "medium", "hard")) {
            if (questions.stream().filter(q -> difficulty.equals(q.difficulty())).count() != 2) {
                throw new IOException("A mixed test requires two questions of each difficulty");
            }
        }

        String testId = UUID.randomUUID().toString();
        sessions.put(testId, new TestSession(testId, userKey, skill.getId(), skill.getName(), questions));

        List<GeneratedTestResponse.PublicQuestion> publicQuestions = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            TestQuestion question = questions.get(i);
            publicQuestions.add(new GeneratedTestResponse.PublicQuestion(
                i, question.question(), question.options(), question.difficulty(), question.points()));
        }
        return new GeneratedTestResponse(
            testId, skill.getId(), skill.getName(), MIXED, publicQuestions, MAX_SCORE);
    }

    /** Old callers remain source-compatible; count and overall difficulty are now ignored. */
    public GeneratedTestResponse createTest(
        String userKey, Skill skill, String difficulty, int questionCount)
        throws IOException, InterruptedException {
        return createTest(userKey, skill);
    }

    public TestSubmitResult submitAnswers(String userKey, String testId, List<Integer> answers) {
        TestSession session = sessions.get(testId);
        if (session == null || !Objects.equals(userKey, session.userKey())) return null;

        if (answers == null || answers.size() != QUESTION_COUNT) {
            throw new IllegalArgumentException("Submit exactly six answers; use null for an unanswered question");
        }
        // Snapshot before consuming the attempt. A malformed request can be corrected and resubmitted.
        List<Integer> chosenAnswers = new ArrayList<>(answers);
        for (Integer answer : chosenAnswers) {
            if (answer != null && (answer < 0 || answer > 3)) {
                throw new IllegalArgumentException("Each answer must be null or an integer from 0 to 3");
            }
        }
        // Consume an owned attempt once, including simultaneous submissions.
        if (!sessions.remove(testId, session)) return null;

        int correct = 0;
        int earnedHalfPoints = 0;
        for (int i = 0; i < QUESTION_COUNT; i++) {
            Integer chosen = chosenAnswers.get(i);
            TestQuestion question = session.questions().get(i);
            if (chosen != null && chosen == question.correctIndex()) {
                correct++;
                earnedHalfPoints += question.halfPointUnits();
            }
        }

        // Integer half-points avoid rounding when summing 1, 1.5 and 2.5.
        double score = earnedHalfPoints / 2.0;
        double percentage = earnedHalfPoints * 5.0;
        // 0..1.5 -> 0; 2..3.5 -> 1; 4..5.5 -> 2;
        // 6..7.5 -> 3; 8..9.5 -> 4; 10 -> 5. No separate 70% gate.
        int confirmedLevel = earnedHalfPoints / 4;
        boolean passed = confirmedLevel > 0;

        Map<Long, Integer> userLevels =
            bestLevelsByUser.computeIfAbsent(userKey, key -> new ConcurrentHashMap<>());
        int bestLevel = passed
            ? userLevels.merge(session.skillId(), confirmedLevel, Integer::max)
            : userLevels.getOrDefault(session.skillId(), 0);

        return new TestSubmitResult(session.testId(), session.skillId(), session.skillName(), MIXED,
            QUESTION_COUNT, correct, passed, confirmedLevel, bestLevel, score, MAX_SCORE, percentage);
    }

    public Map<Long, Integer> getBestLevels(String userKey) {
        Map<Long, Integer> levels = bestLevelsByUser.get(userKey);
        return levels == null ? Collections.emptyMap() : new HashMap<>(levels);
    }

    private record TestSession(
        String testId,
        String userKey,
        Long skillId,
        String skillName,
        List<TestQuestion> questions
    ) {}
}
