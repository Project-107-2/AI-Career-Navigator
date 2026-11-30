package org.career.navigator.controller;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.career.navigator.dto.LoginRequest;
import org.career.navigator.dto.RegisterRequest;
import org.career.navigator.model.User;
import org.career.navigator.service.AccountService;
import spark.*;
import java.util.Map;

public class AccountController {
    private final AccountService accounts;
    private final Gson gson;

    public AccountController(AccountService accounts, Gson gson) {
        this.accounts = accounts;
        this.gson = gson;
    }

    public void registerRoutes(Service http) {
        http.post("/auth/register", this::register);
        http.post("/auth/login", this::login);
        http.before("/profile", this::authorize);
        http.get("/profile", this::profile);
        http.put("/profile", this::update);
    }

    private String message(Response res, int status, String text) {
        res.status(status);
        return gson.toJson(Map.of("message", text));
    }

    private String register(Request req, Response res) {
        RegisterRequest data = gson.fromJson(req.body(), RegisterRequest.class);
        if (data == null || data.name == null || data.name.isBlank() || data.email == null
                || data.email.isBlank() || data.password == null || data.password.length() < 8) {
            return message(res, 400, "Invalid registration data");
        }
        if (!accounts.register(data)) {
            return message(res, 409, "User already exists");
        }
        return message(res, 201, "Registration successful");
    }

    private String login(Request req, Response res) {
        LoginRequest data = gson.fromJson(req.body(), LoginRequest.class);
        if (data == null || data.email == null || data.email.isBlank()
                || data.password == null || data.password.isBlank()) {
            return message(res, 400, "Invalid login data");
        }
        String token = accounts.login(data);
        if (token == null) {
            return message(res, 401, "Invalid email or password");
        }
        return gson.toJson(Map.of("message", "Login successful", "token", token));
    }

    private void authorize(Request req, Response res) {
        if ("OPTIONS".equals(req.requestMethod())) {
            return;
        }
        String header = req.headers("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw Spark.halt(401, gson.toJson(Map.of("message", "Unauthorized")));
        }
        String email = accounts.tokenEmail(header.substring(7));
        if (email == null) {
            throw Spark.halt(401, gson.toJson(Map.of("message", "Invalid token")));
        }
        req.attribute("email", email);
    }

    private String profile(Request req, Response res) {
        User user = accounts.profile(req.attribute("email"));
        if (user == null) {
            return message(res, 404, "User not found");
        }
        return gson.toJson(Map.of("name", user.name, "email", user.email,
                "grade", user.grade, "targetRole", user.targetRole));
    }

    private String update(Request req, Response res) {
        JsonObject data = gson.fromJson(req.body(), JsonObject.class);
        String grade = field(data, "grade");
        String role = field(data, "targetRole");
        if (!accounts.updateProfile(req.attribute("email"), grade, role)) {
            return message(res, 404, "User not found");
        }
        return message(res, 200, "Profile updated");
    }

    private String field(JsonObject data, String key) {
        return data != null && data.has(key) ? data.get(key).getAsString() : null;
    }
}
