package org.career.navigator;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.career.navigator.integration.TrudvsemClient;
import org.career.navigator.model.Vacancy;
import org.career.navigator.repository.SkillCatalog;
import org.career.navigator.security.JWTService;
import org.junit.jupiter.api.*;
import spark.Service;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public class AccountApiTest {
    public static void initDatabase(java.sql.Connection connection) throws Exception {
        for (String file : List.of("01-schema.sql", "02-seed.sql", "04-consent.sql")) {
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
}
