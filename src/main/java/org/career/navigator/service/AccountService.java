package org.career.navigator.service;

import org.career.navigator.Database;
import org.career.navigator.repository.*;
import org.career.navigator.security.JWTService;
import org.mindrot.jbcrypt.BCrypt;
import java.sql.SQLException;
import java.util.*;

public class AccountService {
    private final AccountRepository users;
    private final ProfileCatalogRepository roles;
    private final JWTService tokens;
    private final String pepper = Database.required("PASSWORD_PEPPER");

    public AccountService(AccountRepository users, ProfileCatalogRepository roles, JWTService tokens) {
        this.users = users;
        this.roles = roles;
        this.tokens = tokens;
    }

    private String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public boolean register(String name, String email, String password, String confirmation,
                            boolean termsAccepted) throws SQLException {
        if (name.isBlank() || name.trim().length() > 120 || email.isBlank() || email.trim().length() > 255
                || password.length() < 8 || !password.equals(confirmation) || !termsAccepted)
            throw new IllegalArgumentException("Invalid registration data");
        return users.create(name.trim(), normalize(email), hashPassword(password));
    }

    public String login(String email, String password) throws SQLException {
        if (email.isBlank() || password.isBlank()) throw new IllegalArgumentException("Invalid login data");
        String normalized = normalize(email);
        String hash = users.hash(normalized);
        return hash != null && checkPassword(password, hash) ? tokens.createToken(normalized) : null;
    }

    public String hashPassword(String password) { return BCrypt.hashpw(password + pepper, BCrypt.gensalt()); }

    public boolean checkPassword(String password, String hash) { return BCrypt.checkpw(password + pepper, hash); }

    public String tokenEmail(String token) { return tokens.getEmail(token); }

    public Map<String,Object> profile(String email) throws SQLException { return users.profile(email); }

    public boolean update(String email, String name, String grade, boolean changeRole,
                          Integer roleId, String roleName) throws SQLException {
        if (name == null && grade == null && !changeRole) throw new IllegalArgumentException("Empty profile update");
        if (name != null && (name.isBlank() || name.trim().length() > 120)) throw new IllegalArgumentException("Invalid name");
        if (grade != null) {
            grade = switch (grade.toLowerCase(Locale.ROOT)) {
                case "student", "студент" -> "Student";
                case "junior" -> "Junior";
                case "middle" -> "Middle";
                case "senior" -> "Senior";
                case "" -> "";
                default -> throw new IllegalArgumentException("Invalid grade");
            };
        }
        if (roleName != null && !roleName.isBlank()) {
            roleId = roles.idByName(roleName.trim());
            if (roleId == null) throw new IllegalArgumentException("Unknown role");
        }
        if (roleId != null && roles.findById(roleId) == null) throw new IllegalArgumentException("Unknown role");
        return users.updateProfile(email, name == null ? null : name.trim(), grade, changeRole, roleId);
    }

    public List<Map<String,Object>> assessments(String email) throws SQLException { return users.assessments(email); }

    public Map<String,Object> careerProfile(String email) throws SQLException {
        var data=new CareerDataRepository().find(email);
        if(data==null) throw new NoSuchElementException("Career profile not found");
        return data;
    }

    public void saveCareerProfile(String email,org.career.navigator.dto.CareerData data) throws SQLException {
        if(!new CareerDataRepository().save(email,data)) throw new NoSuchElementException("Account not found");
    }

    public boolean assess(String email, int skill, int level) throws SQLException {
        if (level < 1 || level > 5) throw new IllegalArgumentException("Level must be between 1 and 5");
        return users.saveAssessment(email, skill, level);
    }
}
