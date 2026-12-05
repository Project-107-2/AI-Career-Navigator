package org.career.navigator.repository;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public class AccountRepository {
    public boolean create(String name, String email, String hash, boolean termsAccepted) throws SQLException {
        return Jdbc.update("""
                INSERT INTO users(name, email, password_hash, terms_accepted_at)
                VALUES (?, ?, ?, CASE WHEN ? THEN now() END) ON CONFLICT (email) DO NOTHING
                """, name, email, hash, termsAccepted) == 1;
    }

    public String hash(String email) throws SQLException {
        var rows = Jdbc.rows("SELECT password_hash FROM users WHERE email = ?", email);
        return rows.isEmpty() ? null : (String) rows.getFirst().get("password_hash");
    }

    public Map<String,Object> profile(String email) throws SQLException {
        var rows = Jdbc.rows("""
                SELECT u.name, u.email, u.grade, r.id AS "targetRoleId",
                       r.name AS "targetRoleName", r.name AS "targetRole"
                FROM users u LEFT JOIN roles r ON u.target_role_id = r.id WHERE u.email = ?
                """, email);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public boolean updateProfile(String email, String name, String grade, boolean changeRole,
                                 Integer role) throws SQLException {
        return Jdbc.update("""
                UPDATE users SET name = coalesce(?, name), grade = coalesce(?, grade),
                  target_role_id = CASE WHEN ? THEN ?::integer ELSE target_role_id END
                WHERE email = ?
                """, name, grade, changeRole, role, email) == 1;
    }

    public List<Map<String,Object>> assessments(String email) throws SQLException {
        return Jdbc.rows("""
                SELECT s.id AS "skillId", s.name AS skill, a.level FROM user_skill_assessments a
                JOIN users u ON u.id = a.user_id JOIN skills s ON s.id = a.skill_id
                WHERE u.email = ? ORDER BY s.id
                """, email);
    }

    public boolean saveAssessment(String email, int skill, int level) throws SQLException {
        return Jdbc.update("""
                INSERT INTO user_skill_assessments(user_id, skill_id, level)
                SELECT u.id, s.id, ?::integer FROM users u CROSS JOIN skills s
                WHERE u.email = ? AND s.id = ?
                ON CONFLICT (user_id, skill_id) DO UPDATE SET level = excluded.level, updated_at = now()
                """, level, email, skill) == 1;
    }
}
