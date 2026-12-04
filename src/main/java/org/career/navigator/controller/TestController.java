package org.career.navigator.controller;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.career.navigator.dto.GeneratedTestResponse;
import org.career.navigator.dto.TestSubmitResult;
import org.career.navigator.integration.OllamaClient;
import org.career.navigator.model.Skill;
import org.career.navigator.repository.SkillCatalog;
import org.career.navigator.security.JWTService;
import org.career.navigator.service.SkillTestService;
import spark.Request;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import spark.Service;

public class TestController {

    private static final String JSON_UTF8 = "application/json; charset=UTF-8";

    private final Gson gson;
    private final JWTService jwtService;
    private final SkillCatalog skillCatalog;
    private final SkillTestService testService;

    public TestController(Gson gson, JWTService jwtService) {
        this.gson = gson;
        this.jwtService = jwtService;
        this.skillCatalog = initCatalog();
        this.testService = new SkillTestService(new OllamaClient(gson));
    }

    private static SkillCatalog initCatalog() {
        try {
            return SkillCatalog.fromDatabase();
        } catch (Exception e) {
            return new SkillCatalog();
        }
    }

    public void registerRoutes(Service http) {
        // POST /tests/generate  body: {"skillId": 1, "difficulty": "medium", "questionCount": 5}
        http.post("/ai/tests/generate", (request, response) -> {
            response.type(JSON_UTF8);
            JsonObject body = gson.fromJson(request.body(), JsonObject.class);
            if (body == null || (!body.has("skillId") && !body.has("skillName"))) {
                response.status(400);
                return gson.toJson(Map.of("message", "Field 'skillId' or 'skillName' is required"));
            }

            Optional<Skill> skillOpt = Optional.empty();
            if (body.has("skillId")) {
                skillOpt = skillCatalog.findById(body.get("skillId").getAsLong());
            } else if (body.has("skillName")) {
                skillOpt = skillCatalog.normalize(body.get("skillName").getAsString());
            }

            if (skillOpt.isEmpty()) {
                response.status(404);
                return gson.toJson(Map.of("message", "Skill not found"));
            }

            String difficulty = body.has("difficulty") ? body.get("difficulty").getAsString() : "medium";
            int count = body.has("questionCount") ? body.get("questionCount").getAsInt() : 5;

            try {
                GeneratedTestResponse generated =
                    testService.createTest(resolveUserKey(request), skillOpt.get(), difficulty, count);
                return gson.toJson(generated);
            } catch (Exception e) {
                response.status(502);
                return gson.toJson(Map.of("message", "Failed to generate test via Ollama: " + e.getMessage()));
            }
        });

        // POST /tests/:testId/submit  body: {"answers": [0, 2, 1, 3, 0]}
        http.post("/ai/tests/:testId/submit", (request, response) -> {
            response.type(JSON_UTF8);
            String testId = request.params(":testId");
            JsonObject body = gson.fromJson(request.body(), JsonObject.class);
            if (body == null || !body.has("answers") || !body.get("answers").isJsonArray()) {
                response.status(400);
                return gson.toJson(Map.of("message", "Array field 'answers' is required"));
            }

            List<Integer> answers = new ArrayList<>();
            JsonArray arr = body.getAsJsonArray("answers");
            for (JsonElement el : arr) {
                answers.add(el.isJsonNull() ? null : el.getAsInt());
            }

            TestSubmitResult result = testService.submitAnswers(resolveUserKey(request), testId, answers);
            if (result == null) {
                response.status(404);
                return gson.toJson(Map.of("message", "Test session not found or already submitted"));
            }
            return gson.toJson(result);
        });

        // GET /tests/results — лучшие подтверждённые уровни пользователя по навыкам
        http.get("/ai/tests/results", (request, response) -> {
            response.type(JSON_UTF8);
            return gson.toJson(Map.of("levels", testService.getBestLevels(resolveUserKey(request))));
        });
    }

    private String resolveUserKey(Request request) {
        String authHeader = request.headers("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String email = jwtService.getEmail(authHeader.substring(7));
            if (email != null && !email.isBlank()) {
                return email;
            }
        }
        return "guest";
    }
}
