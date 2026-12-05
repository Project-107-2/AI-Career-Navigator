package org.career.navigator.controller;

import com.google.gson.*;
import org.career.navigator.service.AccountService;
import spark.*;
import java.sql.SQLException;
import java.util.Map;

public class AccountController {
    private final AccountService accounts;
    private final Gson gson;

    public AccountController(AccountService accounts, Gson gson) {
        this.accounts = accounts;
        this.gson = gson;
    }

    public void registerRoutes(Service http) {
        http.before((req, res) -> {
            String path = req.pathInfo();
            if (!req.requestMethod().equals("OPTIONS") && !path.equals("/auth/register")
                    && !path.equals("/auth/login") && !path.equals("/health")) authorize(req);
        });
        http.post("/auth/register", (req, res) -> {
            JsonObject data = body(req);
            var terms = data.get("termsAccepted");
            boolean accepted = terms != null && terms.isJsonPrimitive()
                    && terms.getAsJsonPrimitive().isBoolean() && terms.getAsBoolean();
            if (terms != null && !accepted) {
                throw new IllegalArgumentException("Invalid registration data");
            }
            boolean created = accounts.register(text(data, "name"), text(data, "email"), text(data, "password"),
                    text(data, "passwordConfirmation"), accepted);
            res.status(created ? 201 : 409);
            return message(created ? "Registration successful" : "User already exists");
        });
        http.post("/auth/login", (req, res) -> {
            JsonObject data = body(req);
            String token = accounts.login(text(data, "email"), text(data, "password"));
            if (token == null) throw Spark.halt(401, message("Invalid email or password"));
            return gson.toJson(Map.of("message", "Login successful", "token", token));
        });
        http.get("/profile", (req, res) -> {
            var profile = accounts.profile(req.attribute("email"));
            if (profile == null) throw Spark.halt(404, message("User not found"));
            return gson.toJson(profile);
        });
        http.get("/profile/career",(req,res)->gson.toJson(accounts.careerProfile(req.attribute("email"))));
        http.put("/profile/career",(req,res)->{
            var input=body(req);
            var career=new org.career.navigator.dto.CareerData(text(input,"resume"),text(input,"currentRole"),
                integer(input,"experienceYears"),text(input,"skills"),integer(input,"desiredSalary"));
            accounts.saveCareerProfile(req.attribute("email"),career);
            return message("Career profile saved");
        });
        http.put("/profile", this::update);
        http.get("/skills/assessment", (req, res) -> gson.toJson(Map.of("assessments",
                accounts.assessments(req.attribute("email")))));
        http.put("/skills/assessment", (req, res) -> {
            JsonObject data = body(req);
            if (!accounts.assess(req.attribute("email"), integer(data, "skillId"), integer(data, "level")))
                throw Spark.halt(404, message("User or skill not found"));
            return message("Skill assessment saved");
        });
    }

    private String update(Request req, Response res) throws SQLException {
        JsonObject data = body(req);
        boolean byId = data.has("targetRoleId");
        if (byId && data.has("targetRole")) throw new IllegalArgumentException("Choose one role field");
        Integer role = byId && !data.get("targetRoleId").isJsonNull() ? integer(data, "targetRoleId") : null;
        if (!accounts.update(req.attribute("email"), optional(data,"name"), optional(data,"grade"),
                byId || data.has("targetRole"), role, optional(data,"targetRole")))
            throw Spark.halt(404, message("User not found"));
        return message("Profile updated");
    }

    private void authorize(Request req) {
        String header = req.headers("Authorization");
        if (header == null || !header.startsWith("Bearer ")) throw Spark.halt(401, message("Unauthorized"));
        String email = accounts.tokenEmail(header.substring(7));
        if (email == null) throw Spark.halt(401, message("Invalid token"));
        req.attribute("email", email);
    }

    private JsonObject body(Request req) {
        JsonElement data = JsonParser.parseString(req.body());
        if (!data.isJsonObject()) throw new IllegalArgumentException("Expected a JSON object");
        return data.getAsJsonObject();
    }

    private String optional(JsonObject data, String key) {
        return data.has(key) ? text(data,key) : null;
    }

    private String text(JsonObject data, String key) {
        var value = data.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Expected string: " + key);
        return value.getAsString();
    }

    private int integer(JsonObject data, String key) {
        var value = data.get(key);
        if (value == null || !value.isJsonPrimitive()) throw new IllegalArgumentException("Expected integer: " + key);
        try {
            return Integer.parseInt(value.getAsString());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected integer: " + key);
        }
    }

    private String message(String text) { return gson.toJson(Map.of("message", text)); }
}
