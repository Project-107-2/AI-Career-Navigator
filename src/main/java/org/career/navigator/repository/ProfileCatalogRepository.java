package org.career.navigator.repository;

import org.career.navigator.model.*;
import java.sql.SQLException;
import java.util.*;

public class ProfileCatalogRepository {
    public List<Map<String,Object>> roles() throws SQLException {
        return Jdbc.rows("SELECT id, name, description, category, grade FROM roles ORDER BY id");
    }

    public List<Map<String,Object>> skills() throws SQLException {
        return Jdbc.rows("SELECT id, name, description FROM skills ORDER BY id");
    }

    public Map<String,Object> detail(long id) throws SQLException {
        var rows = Jdbc.rows("SELECT id, name, description, category, grade FROM roles WHERE id = ?", id);
        if (rows.isEmpty()) return null;
        var role = rows.getFirst();
        role.put("skills", Jdbc.rows("""
                SELECT s.id, s.name, rs.required_level AS "requiredLevel"
                FROM role_skills rs JOIN skills s ON rs.skill_id = s.id WHERE rs.role_id = ? ORDER BY s.id
                """, id));
        return role;
    }

    public Role findById(long id) throws SQLException {
        var rows = Jdbc.rows("SELECT name, description FROM roles WHERE id = ?", id);
        if (rows.isEmpty()) return null;
        var row = rows.getFirst();
        return new Role(id, (String) row.get("name"), (String) row.get("description"));
    }

    public Integer idByName(String name) throws SQLException {
        var rows = Jdbc.rows("SELECT id FROM roles WHERE lower(name) = lower(?)", name);
        return rows.isEmpty() ? null : (Integer) rows.getFirst().get("id");
    }

    public List<Map<String,Object>> progress(String email, long role) throws SQLException {
        return Jdbc.rows("""
                SELECT u.id AS user_id, s.id, s.name, rs.required_level, a.level,
                    (SELECT max(t.confirmed_level) FROM skill_test_results t
                     WHERE t.user_id = u.id AND t.skill_id = s.id AND t.passed) AS confirmed
                FROM role_skills rs JOIN skills s ON s.id = rs.skill_id
                JOIN users u ON u.email = ?
                LEFT JOIN user_skill_assessments a ON a.user_id = u.id AND a.skill_id = s.id
                WHERE rs.role_id = ? ORDER BY s.id
                """, email, role);
    }
}
