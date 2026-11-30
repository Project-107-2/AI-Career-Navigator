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

class AccountApiTest {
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
                assertEquals("Java-разработчик", text);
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
        String data = "{\"name\":\"Ada\",\"email\":\" ADA@example.org \",\"password\":\"password1\"}";
        json(request("POST", "/auth/register", data, null), 201);
        json(request("POST", "/auth/register", data, null), 409);
        var login = json(request("POST", "/auth/login", data, null), 200);
        String token = login.get("token").getAsString();
        var initial = json(request("GET", "/profile", "", token), 200);
        assertEquals("ada@example.org", initial.get("email").getAsString());
        assertEquals("Ada", initial.get("name").getAsString());
        assertFalse(initial.has("passwordHash"));
        json(request("PUT", "/profile", "{\"grade\":\"junior\",\"targetRole\":\"Java\"}", token), 200);
        json(request("PUT", "/profile", "{\"grade\":\"middle\"}", token), 200);
        var profile = json(request("GET", "/profile", "", token), 200);
        assertEquals("middle", profile.get("grade").getAsString());
        assertEquals("Java", profile.get("targetRole").getAsString());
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
        json(request("PUT", "/profile", "{}", missing), 404);
        var options = request("OPTIONS", "/profile", "", null);
        assertEquals(200, options.statusCode());
        assertEquals("*", options.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());
    }

    @Test
    void listsSkillsAndCachesRoleStatistics() throws Exception {
        var skills = json(request("GET", "/skills", "", null), 200).getAsJsonArray("skills");
        assertEquals(4, skills.size());
        assertEquals("Java", skills.get(0).getAsString());
        json(request("GET", "/roles/no/stats", "", null), 400);
        json(request("GET", "/roles/999/stats", "", null), 404);
        var stats = json(request("GET", "/roles/1/stats", "", null), 200);
        assertEquals(1, stats.get("roleId").getAsLong());
        assertEquals(0, stats.get("vacancyCount").getAsInt());
        assertEquals(stats, json(request("GET", "/roles/1/stats", "", null), 200));
        assertEquals(1, searches.get());
    }
}
