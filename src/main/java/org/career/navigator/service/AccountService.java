package org.career.navigator.service;

import org.career.navigator.repository.UserRepository;
import org.career.navigator.security.JWTService;
import org.career.navigator.model.User;
import org.career.navigator.dto.RegisterRequest;
import org.career.navigator.dto.LoginRequest;
import org.mindrot.jbcrypt.BCrypt;
import java.util.Locale;

public class AccountService {
    private final UserRepository users;
    private final JWTService tokens;

    public AccountService(UserRepository users, JWTService tokens) {
        this.users = users;
        this.tokens = tokens;
    }

    public synchronized boolean register(RegisterRequest data) {
        String email = normalize(data.email);
        if (users.findByEmail(email) != null) {
            return false;
        }
        String hash = BCrypt.hashpw(data.password, BCrypt.gensalt());
        users.save(new User(data.name, email, hash));
        return true;
    }

    public String login(LoginRequest data) {
        String email = normalize(data.email);
        User user = users.findByEmail(email);
        if (user == null || !BCrypt.checkpw(data.password, user.passwordHash)) {
            return null;
        }
        return tokens.createToken(email);
    }

    private String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public String tokenEmail(String token) {
        return tokens.getEmail(token);
    }

    public User profile(String email) {
        return users.findByEmail(email);
    }

    public synchronized boolean updateProfile(String email, String grade, String targetRole) {
        User user = profile(email);
        if (user == null) {
            return false;
        }
        User updated = new User(user.name, user.email, user.passwordHash);
        updated.grade = grade == null ? user.grade : grade;
        updated.targetRole = targetRole == null ? user.targetRole : targetRole;
        users.save(updated);
        return true;
    }
}
