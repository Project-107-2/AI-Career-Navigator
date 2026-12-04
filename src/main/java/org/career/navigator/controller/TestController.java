package org.career.navigator.controller;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.career.navigator.dto.TestSubmitResult;
import org.career.navigator.integration.OllamaClient;
import org.career.navigator.model.Skill;
import org.career.navigator.repository.SkillCatalog;
import org.career.navigator.security.JWTService;
import org.career.navigator.service.SkillTestService;
import spark.Request;
import spark.Service;
import spark.Spark;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class TestController {

    private static final String JSON_UTF8 = "application/json; charset=UTF-8";

    private final Gson gson;
    private final JWTService jwtService;
    private final SkillCatalog skillCatalog;
    private final SkillTestService testService;

    public TestController(Gson gson, JWTService jwtService) {
        this(gson, jwtService, initCatalog(), new SkillTestService(new OllamaClient(gson)));
    }

    public TestController(Gson gson, JWTService jwtService,
                          SkillCatalog skillCatalog, SkillTestService testService) {
        this.gson = gson;
        this.jwtService = jwtService;
        this.skillCatalog = skillCatalog;
        this.testService = testService;
    }

    private static SkillCatalog initCatalog() {
        try {
            return SkillCatalog.fromDatabase();
        } catch (Exception e) {
            return new SkillCatalog();
        }
    }

    public void registerRoutes(Service http) {
        // Body: {"skillId": 1} or {"skillName": "Java"}.
        // Legacy difficulty/questionCount fields are accepted but ignored.
        http.post("/ai/tests/generate", (request, response) -> {
            response.type(JSON_UTF8);
            String userKey = resolveUserKey(request);
            JsonObject body = body(request);
            if (!body.has("skillId") && !body.has("skillName")) {
                throw new IllegalArgumentException("Field 'skillId' or 'skillName' is required");
            }

            Optional<Skill> skill;
            if (body.has("skillId")) {
                long skillId = integer(body.get("skillId"), "skillId");
                skill = skillCatalog.findById(skillId);
            } else {
                skill = skillCatalog.normalize(text(body.get("skillName"), "skillName"));
            }
            if (skill.isEmpty()) {
                response.status(404);
                return gson.toJson(Map.of("message", "Skill not found"));
            }

            try {
                return gson.toJson(testService.createTest(userKey, skill.get()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                response.status(503);
                return gson.toJson(Map.of("message", "Test generation was interrupted"));
            } catch (IOException e) {
                response.status(502);
                return gson.toJson(Map.of("message", "Failed to generate test via Ollama: " + e.getMessage()));
            }
        });

        // Exactly six entries, in the order received; null means unanswered.
        // Body: {"answers": [0, 2, null, 3, 0, 1]}.
        http.post("/ai/tests/:testId/submit", (request, response) -> {
            response.type(JSON_UTF8);
            String userKey = resolveUserKey(request);
            JsonObject body = body(request);
            JsonElement input = body.get("answers");
            if (input == null || !input.isJsonArray()) {
                throw new IllegalArgumentException("Array field 'answers' is required");
            }
            List<Integer> answers = new ArrayList<>();
            for (JsonElement value : input.getAsJsonArray()) {
                answers.add(value.isJsonNull() ? null : integer(value, "answer"));
            }

            TestSubmitResult result = testService.submitAnswers(
                userKey, request.params(":testId"), answers);
            if (result == null) {
                response.status(404);
                return gson.toJson(Map.of("message", "Test session not found or already submitted"));
            }
            return gson.toJson(result);
        });

        http.get("/ai/tests/results", (request, response) -> {
            response.type(JSON_UTF8);
            return gson.toJson(Map.of("levels", testService.getBestLevels(resolveUserKey(request))));
        });
    }

    private String resolveUserKey(Request request) {
        String email = request.attribute("email");
        if (email != null && !email.isBlank()) return email;

        String header = request.headers("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                email = jwtService.getEmail(header.substring(7));
            } catch (RuntimeException e) {
                email = null;
            }
            if (email != null && !email.isBlank()) return email;
        }
        throw Spark.halt(401, gson.toJson(Map.of("message", "Unauthorized")));
    }

    private JsonObject body(Request request) {
        JsonElement value = gson.fromJson(request.body(), JsonElement.class);
        if (value == null || !value.isJsonObject()) {
            throw new IllegalArgumentException("Expected a JSON object");
        }
        return value.getAsJsonObject();
    }

    private static String text(JsonElement value, String name) {
        if (value == null || !value.isJsonPrimitive()
            || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank()) {
            throw new IllegalArgumentException("Expected non-empty string: " + name);
        }
        return value.getAsString().trim();
    }

    private static int integer(JsonElement value, String name) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected integer: " + name);
        }
        try {
            return value.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException("Expected integer: " + name);
        }
    }
}
