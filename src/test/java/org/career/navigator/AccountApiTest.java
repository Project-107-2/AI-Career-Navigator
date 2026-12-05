package org.career.navigator;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.career.navigator.dto.TestQuestion;
import org.career.navigator.integration.OllamaClient;
import org.career.navigator.integration.TrudvsemClient;
import org.career.navigator.service.SkillTestService;
import org.career.navigator.model.Vacancy;
import org.career.navigator.repository.SkillCatalog;
import org.career.navigator.security.JWTService;
import org.junit.jupiter.api.*;
import spark.Service;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public class AccountApiTest {
    public static void initDatabase(java.sql.Connection connection) throws Exception {
        for (String file : List.of("01-schema.sql", "02-seed.sql", "04-consent.sql","05-learning-schema.sql","06-learning-seed.sql")) {
            try (var statement = connection.createStatement()) {
                statement.execute(java.nio.file.Files.readString(java.nio.file.Path.of("sql", file)));
            }
        }
    }
    private static Service server;
    private static String address;
    private static final HttpClient client = HttpClient.newHttpClient();
    private static final AtomicInteger searches = new AtomicInteger();

    @BeforeAll
    static void start() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        address = "http://127.0.0.1:" + port;
        server = Service.ignite().ipAddress("127.0.0.1").port(port);
        Main.start(server, new TrudvsemClient(new SkillCatalog()) {
            @Override
            public List<Vacancy> search(String text, int limit) {
                assertEquals("Java Developer", text);
                assertEquals(100, limit);
                searches.incrementAndGet();
                return List.of();
            }
        }, new org.career.navigator.integration.LearningAssistant() {
            public List<org.career.navigator.dto.QuizQuestion> questions(String skill,String difficulty) {
                throw new AssertionError("Legacy question generation must not be used");
            }
            public String advice(List<String> nextSkills) { return "Изучи Java"; }
        }, deterministicTests());
    }

    /** Fixed questions exercise the real API/scoring without requiring Ollama or Tuna. */
    private static SkillTestService deterministicTests() {
        var gson = new Gson();
        return new SkillTestService(new OllamaClient("http://127.0.0.1:1", "test-fixture", gson) {
            @Override
            public List<TestQuestion> generateMixedQuestions(String skillName) {
                List<String> levels = List.of("easy", "easy", "medium", "medium", "hard", "hard");
                List<TestQuestion> questions = new ArrayList<>();
                for (int i = 0; i < levels.size(); i++) {
                    questions.add(new TestQuestion(
                        "Контрольный вопрос " + i + " по навыку " + skillName,
                        List.of("A", "B", "C", "D"), 1, levels.get(i)));
                }
                return List.copyOf(questions);
            }
        });
    }

    @AfterAll
    static void stop() {
        server.stop();
        server.awaitStop();
    }

    private HttpResponse<String> request(String method, String path, String body, String token) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(address + path));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return client.send(builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonObject json(HttpResponse<String> result, int status) {
        assertEquals(status, result.statusCode(), result.body());
        return JsonParser.parseString(result.body()).getAsJsonObject();
    }

    @Test
    void registerLoginAndUpdateProfile() throws Exception {
        String data = signup(" ADA@example.org ");
        json(request("POST", "/auth/register", data, null), 201);
        json(request("POST", "/auth/register", data, null), 409);
        var login = json(request("POST", "/auth/login", data, null), 200);
        String token = login.get("token").getAsString();
        var initial = json(request("GET", "/profile", "", token), 200);
        assertEquals("ada@example.org", initial.get("email").getAsString());
        assertEquals("Ada", initial.get("name").getAsString());
        assertFalse(initial.has("passwordHash"));
        json(request("PUT", "/profile", "{\"grade\":\"junior\",\"targetRole\":\"Java Developer\"}", token), 200);
        json(request("PUT", "/profile", "{\"grade\":\"middle\"}", token), 200);
        var profile = json(request("GET", "/profile", "", token), 200);
        assertEquals("Middle", profile.get("grade").getAsString());
        assertEquals("Java Developer", profile.get("targetRole").getAsString());
        json(request("POST", "/auth/login", data.replace("password1", "wrong"), null), 401);
    }

    @Test
    void rejectsInvalidRequests() throws Exception {
        json(request("POST", "/auth/register", "{}", null), 400);
        json(request("POST", "/auth/login", "{}", null), 400);
        json(request("POST", "/auth/login", "{\"email\":\"unknown\",\"password\":\"abc\"}", null), 401);
        assertEquals("Unauthorized", json(request("GET", "/profile", "", null), 401).get("message").getAsString());
        assertEquals("Invalid token", json(request("GET", "/profile", "", "bad"), 401).get("message").getAsString());
        String missing = new JWTService().createToken("missing");
        json(request("GET", "/profile", "", missing), 404);
        json(request("PUT", "/profile", "{\"name\":\"Missing\"}", missing), 404);
        var options = request("OPTIONS", "/profile", "", null);
        assertEquals(200, options.statusCode());
        assertEquals("*", options.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());
    }

    @Test
    void listsSkillsAndCachesRoleStatistics() throws Exception {
        String token = register("catalog@example.org");
        var skills = json(request("GET", "/skills", "", token), 200).getAsJsonArray("skills");
        assertEquals(51, skills.size());
        assertEquals("Java", skills.get(0).getAsJsonObject().get("name").getAsString());
        json(request("GET", "/roles/no/stats", "", token), 400);
        json(request("GET", "/roles/999/stats", "", token), 404);
        var stats = json(request("GET", "/roles/1/stats", "", token), 200);
        assertEquals(1, stats.get("roleId").getAsLong());
        assertEquals(0, stats.get("vacancyCount").getAsInt());
        assertEquals(stats, json(request("GET", "/roles/1/stats", "", token), 200));
        assertEquals(1, searches.get());
    }

    private String signup(String email) {
        JsonObject data = new JsonObject();
        data.addProperty("name", "Ada");
        data.addProperty("email", email);
        data.addProperty("password", "password1");
        data.addProperty("passwordConfirmation", "password1");
        data.addProperty("termsAccepted", true);
        return data.toString();
    }

    private String register(String email) throws Exception {
        String data = signup(email);
        json(request("POST", "/auth/register", data, null), 201);
        return json(request("POST", "/auth/login", data, null), 200).get("token").getAsString();
    }

    @Test
    void registersWithoutRecordingConsent() throws Exception {
        JsonObject data = JsonParser.parseString(signup("without-consent@example.org")).getAsJsonObject();
        data.remove("termsAccepted");
        json(request("POST", "/auth/register", data.toString(), null), 201);
        json(request("POST", "/auth/login", data.toString(), null), 200);
        try (var db = Database.connect(); var statement = db.createStatement();
             var row = statement.executeQuery("""
                 SELECT terms_accepted_at FROM users WHERE email = 'without-consent@example.org'
                 """)) {
            assertTrue(row.next());
            assertNull(row.getObject("terms_accepted_at"));
        }
    }

    @Test
    void listsOnlyTheLatestVacanciesUsedForRoleStatistics() throws Exception {
        String token = register("vacancy-list@example.org");
        json(request("GET", "/roles/23/vacancies", "", null), 401);
        json(request("GET", "/roles/no/vacancies", "", token), 400);
        json(request("GET", "/roles/99999/vacancies", "", token), 404);
        assertTrue(json(request("GET", "/roles/22/vacancies", "", token), 200)
            .getAsJsonArray("vacancies").isEmpty());
        try (var db = Database.connect(); var statement = db.createStatement()) {
            statement.executeUpdate("""
                WITH rows AS (
                    INSERT INTO vacancies(role_id, external_id, source, title, salary_from, url, fetched_at)
                    VALUES (23, 'old', 'fixture', 'Старая вакансия', 90000, NULL, now() - interval '1 day'),
                           (23, 'new', 'fixture', 'Текущая вакансия', 100000, 'https://example.test/jobs/new', now()),
                           (23, 'unmatched', 'fixture', 'Без совпадений по навыкам', NULL, NULL, now())
                    RETURNING id, external_id
                )
                INSERT INTO vacancy_skills(vacancy_id, skill_id)
                SELECT id, 1 FROM rows WHERE external_id IN ('old', 'new')
                """);
        }
        var vacancies = json(request("GET", "/roles/23/vacancies", "", token), 200)
            .getAsJsonArray("vacancies");
        assertEquals(1, vacancies.size());
        var vacancy = vacancies.get(0).getAsJsonObject();
        assertEquals("Текущая вакансия", vacancy.get("title").getAsString());
        assertEquals(100000, vacancy.get("salaryFrom").getAsInt());
        assertTrue(vacancy.get("salaryTo").isJsonNull());
        assertEquals("https://example.test/jobs/new", vacancy.get("url").getAsString());
    }

    @Test
    void validatesConsentAndProfileAtomically() throws Exception {
        String data = signup("consent@example.org");
        json(request("POST", "/auth/register", data.replace("true", "false"), null), 400);
        json(request("POST", "/auth/register", data.replace("passwordConfirmation\":\"password1", "passwordConfirmation\":\"mismatch"), null), 400);
        json(request("POST", "/auth/login", "{", null), 400);
        String token = register("consent@example.org");
        for (String body : List.of("null", "{}", "{\"grade\":\"unknown\"}", "{\"name\":\" \"}",
                "{\"grade\":null}", "{\"name\":\"wrong\",\"targetRoleId\":-1}",
                "{\"targetRole\":\"unknown\"}", "{\"targetRoleId\":2,\"targetRole\":\"ambiguous\"}",
                "{\"targetRoleId\":1.5}")) {
            json(request("PUT", "/profile", body, token), 400);
        }
        assertEquals("Ada", json(request("GET", "/profile", "", token), 200).get("name").getAsString());
        for (String grade : List.of("Student","Junior","Middle","Senior","")) {
            json(request("PUT", "/profile", "{\"grade\":\"" + grade + "\"}", token), 200);
            assertEquals(grade, json(request("GET", "/profile", "", token), 200).get("grade").getAsString());
        }
    }

    @Test
    void assessmentsAndConfirmedSkillsSurviveRoleChangeAndServerRestart() throws Exception {
        String token = register("progress@example.org");
        String other = register("other@example.org");
        json(request("PUT", "/profile", "{\"name\":\"Anna\",\"targetRoleId\":1}", token), 200);
        assertEquals(23, json(request("GET","/roles","",token),200).getAsJsonArray("roles").size());
        var required = json(request("GET","/roles/1","",token),200).getAsJsonArray("skills");
        int sum = 0;
        for (var skill : required) sum += skill.getAsJsonObject().get("requiredLevel").getAsInt();
        json(request("PUT","/skills/assessment","{\"skillId\":1,\"level\":2}",token),200);
        json(request("PUT","/skills/assessment","{\"skillId\":1,\"level\":5}",token),200);
        json(request("PUT","/skills/assessment","{\"skillId\":1,\"level\":6}",token),400);
        json(request("PUT","/skills/assessment","{\"level\":2}",token),400);
        json(request("PUT","/skills/assessment","{\"skillId\":99999,\"level\":2}",token),404);
        try (var db = Database.connect(); var statement = db.createStatement()) {
            statement.executeUpdate("""
                INSERT INTO skill_test_results(user_id,skill_id,score,confirmed_level,passed)
                SELECT u.id,1,t.score,t.level,t.passed FROM users u
                CROSS JOIN (VALUES (70,1,true),(90,2,true),(20,5,false)) t(score,level,passed)
                WHERE u.email='progress@example.org'
                """);
        }
        json(request("PUT","/profile","{\"targetRoleId\":2}",token),200);
        stop();
        start();
        var profile = json(request("GET","/profile","",token),200);
        assertEquals("Anna",profile.get("name").getAsString());
        assertEquals(2,profile.get("targetRoleId").getAsInt());
        var saved = json(request("GET","/skills/assessment","",token),200).getAsJsonArray("assessments");
        assertEquals(1,saved.size());
        assertEquals(5,saved.get(0).getAsJsonObject().get("level").getAsInt());
        assertTrue(json(request("GET","/skills/assessment","",other),200).getAsJsonArray("assessments").isEmpty());
        var match = json(request("GET","/match?roleId=1","",token),200);
        assertEquals(200.0/sum, match.get("matchPercentage").getAsDouble(), 0.00001);
        assertEquals(0.0, json(request("GET","/match?roleId=1","",other),200).get("matchPercentage").getAsDouble());
        json(request("GET","/match?roleId=99999","",token),404);
        json(request("PUT","/profile","{\"targetRoleId\":null}",token),200);
        assertTrue(json(request("GET","/profile","",token),200).get("targetRoleId").isJsonNull());
    }
    @Test
    void learningJourneyThroughHttp() throws Exception {
        String token=register("learning@example.org");
        String other=register("private@example.org");
        json(request("GET","/plan","",token),400);
        json(request("PUT","/profile","{\"targetRoleId\":1}",token),200);
        var plan=json(request("GET","/plan","",token),200);
        assertEquals(0.0,plan.get("readiness").getAsDouble());
        assertTrue(plan.get("remainingSteps").getAsInt()>0);
        assertFalse(json(request("GET","/materials?skillId=3&q=JOIN&format=documentation","",token),200)
            .getAsJsonArray("materials").isEmpty());
        assertTrue(json(request("GET","/materials?q=zzzzz","",token),200).getAsJsonArray("materials").isEmpty());
        assertFalse(json(request("GET","/skills/graph","",token),200).getAsJsonArray("edges").isEmpty());
        assertTrue(json(request("GET","/learning/skills/3","",token),200).get("progress").isJsonObject());
        json(request("GET","/learning/skills/9999","",token),404);
        json(request("GET","/dashboard","",token),200);
        assertEquals("Изучи Java",json(request("GET","/recommendation","",token),200).get("advice").getAsString());
        json(request("GET","/profile/career","",token),404);
        var career=new JsonObject(); career.addProperty("resume","Backend developer");
        career.addProperty("currentRole","Junior"); career.addProperty("experienceYears",1);
        career.addProperty("skills","Java, SQL"); career.addProperty("desiredSalary",100000);
        json(request("PUT","/profile/career",career.toString(),token),200);
        assertEquals("Java Developer",json(request("GET","/profile/career","",token),200).get("targetRole").getAsString());
        json(request("GET","/profile/career","",other),404);
        // Persisted learning progress is a separate concern from in-memory AI attempts.
        // Seed a completed result directly; the removed /tests routes are no longer used.
        try (var db = Database.connect(); var statement = db.prepareStatement("""
                INSERT INTO skill_test_results(user_id,skill_id,score,confirmed_level,passed)
                SELECT id,1,100,5,true FROM users WHERE email=?
                """)) {
            statement.setString(1, "learning@example.org");
            assertEquals(1, statement.executeUpdate());
        }
        assertTrue(json(request("GET","/plan","",token),200).get("readiness").getAsDouble()>0);
        assertFalse(json(request("GET","/market/compare","",token),200).getAsJsonArray("roles").isEmpty());
    }

    @Test
    void marketAndDictionaryRoutes() throws Exception {
        String token=register("market@example.org");
        for(String path:List.of("/sync/status","/skills/catalog","/roles/1/history","/skills/normalize?q=SQL"))
            json(request("GET",path,"",token),200);
        for(String path:List.of("/skills/normalize","/roles/no/history"))
            json(request("GET",path,"",token),400);
        for(String path:List.of("/skills/normalize?q=unknown-skill","/roles/99999/history"))
            json(request("GET",path,"",token),404);
    }

    @Test
    void ordinaryAndLegacyGeneratedTestRoutesAreRemoved() throws Exception {
        String token = register("removed-tests@example.org");
        for (String path : List.of("/tests", "/tests/generate",
                "/tests/00000000-0000-0000-0000-000000000001/submit")) {
            // Spark's default 404 body may be HTML, so assert the status without JSON parsing.
            assertEquals(404, request("POST", path,
                "{\"skillId\":1,\"answers\":[1,1]}", token).statusCode(), path);
        }
    }

    @Test
    void mixedAiTestsValidateRequestsAndKeepAnswersPrivate() throws Exception {
        String token = register("mixed-api@example.org");
        String other = register("mixed-private@example.org");
        json(request("POST", "/ai/tests/generate", "{\"skillId\":1}", null), 401);
        json(request("POST", "/ai/tests/generate", "{}", token), 400);
        json(request("POST", "/ai/tests/generate", "{\"skillId\":1.5}", token), 400);
        json(request("POST", "/ai/tests/generate", "{\"skillId\":99999}", token), 404);

        var generated = json(request("POST", "/ai/tests/generate",
            "{\"skillId\":1,\"difficulty\":\"easy\",\"questionCount\":2}", token), 200);
        assertEquals("mixed", generated.get("difficulty").getAsString());
        assertEquals(10.0, generated.get("maxScore").getAsDouble());
        var questions = generated.getAsJsonArray("questions");
        assertEquals(6, questions.size());
        int easy = 0, medium = 0, hard = 0;
        double maximum = 0;
        for (int i = 0; i < questions.size(); i++) {
            var question = questions.get(i).getAsJsonObject();
            assertEquals(i, question.get("index").getAsInt());
            assertEquals(4, question.getAsJsonArray("options").size());
            assertFalse(question.has("answer"));
            assertFalse(question.has("correctIndex"));
            double points = question.get("points").getAsDouble();
            switch (question.get("difficulty").getAsString()) {
                case "easy" -> { easy++; assertEquals(1.0, points); }
                case "medium" -> { medium++; assertEquals(1.5, points); }
                case "hard" -> { hard++; assertEquals(2.5, points); }
                default -> fail("Unexpected question difficulty");
            }
            maximum += points;
        }
        assertEquals(2, easy);
        assertEquals(2, medium);
        assertEquals(2, hard);
        assertEquals(10.0, maximum);

        String submit = "/ai/tests/" + generated.get("testId").getAsString() + "/submit";
        String answers = "{\"answers\":[1,1,1,1,1,1]}";
        json(request("POST", submit, answers, other), 404);
        json(request("POST", submit, "{\"answers\":[1]}", token), 400);
        json(request("POST", submit, "{\"answers\":[1,1,1,1,1,1.5]}", token), 400);
        json(request("POST", submit, "{\"answers\":[1,1,1,1,1,4]}", token), 400);
        var result = json(request("POST", submit, answers, token), 200);
        assertEquals(6, result.get("totalQuestions").getAsInt());
        assertEquals(6, result.get("correctAnswers").getAsInt());
        assertEquals(10.0, result.get("score").getAsDouble());
        assertEquals(100.0, result.get("percentage").getAsDouble());
        assertEquals(5, result.get("confirmedLevel").getAsInt());
        assertEquals(5, result.get("bestLevel").getAsInt());
        assertTrue(result.get("passed").getAsBoolean());
        json(request("POST", submit, answers, token), 404);
        assertEquals(5, json(request("GET", "/ai/tests/results", "", token), 200)
            .getAsJsonObject("levels").get("1").getAsInt());
        assertTrue(json(request("GET", "/ai/tests/results", "", other), 200)
            .getAsJsonObject("levels").isEmpty());
    }

    @Test
    void mixedAiTestWeightsAndLevelBoundariesCoverAllAnswerCombinations() throws Exception {
        String token = register("mixed-weights@example.org");
        int[] halfPoints = {2, 2, 3, 3, 5, 5};
        int best = 0;
        for (int mask = 0; mask < 64; mask++) {
            var generated = json(request("POST", "/ai/tests/generate", "{\"skillId\":1}", token), 200);
            JsonArray answers = new JsonArray();
            int earned = 0;
            for (int i = 0; i < 6; i++) {
                boolean correct = (mask & (1 << i)) != 0;
                answers.add(correct ? 1 : 0);
                if (correct) earned += halfPoints[i];
            }
            JsonObject body = new JsonObject();
            body.add("answers", answers);
            // Client-supplied scores and levels must not override server calculations.
            body.addProperty("score", 10);
            body.addProperty("confirmedLevel", 5);
            var result = json(request("POST", "/ai/tests/" + generated.get("testId").getAsString()
                + "/submit", body.toString(), token), 200);
            int level = earned / 4;
            best = Math.max(best, level);
            assertEquals(6, result.get("totalQuestions").getAsInt(), "mask=" + mask);
            assertEquals(Integer.bitCount(mask), result.get("correctAnswers").getAsInt(), "mask=" + mask);
            assertEquals(earned / 2.0, result.get("score").getAsDouble(), "mask=" + mask);
            assertEquals(10.0, result.get("maxScore").getAsDouble(), "mask=" + mask);
            assertEquals(earned * 5.0, result.get("percentage").getAsDouble(), "mask=" + mask);
            assertEquals(level, result.get("confirmedLevel").getAsInt(), "mask=" + mask);
            assertEquals(level > 0, result.get("passed").getAsBoolean(), "mask=" + mask);
            assertEquals(best, result.get("bestLevel").getAsInt(), "mask=" + mask);
        }

        var last = json(request("POST", "/ai/tests/generate", "{\"skillId\":1}", token), 200);
        var skipped = json(request("POST", "/ai/tests/" + last.get("testId").getAsString() + "/submit",
            "{\"answers\":[null,null,null,null,null,null]}", token), 200);
        assertEquals(0.0, skipped.get("score").getAsDouble());
        assertEquals(0, skipped.get("confirmedLevel").getAsInt());
        assertFalse(skipped.get("passed").getAsBoolean());
        assertEquals(5, skipped.get("bestLevel").getAsInt());
    }
}
