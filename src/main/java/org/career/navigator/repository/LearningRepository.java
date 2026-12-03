package org.career.navigator.repository;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public class LearningRepository {
    public List<Map<String,Object>> materials(Integer skill, String query, String format) throws SQLException {
        return Jdbc.rows("""
            SELECT m.id, s.id AS "skillId", s.name AS skill, m.title,m.url,m.format,m.minutes
            FROM skill_materials m JOIN skills s ON s.id=m.skill_id
            WHERE (?::integer IS NULL OR s.id=?) AND (?::text IS NULL OR m.format=?)
              AND (concat_ws(' ',m.title,s.name) ILIKE ? OR EXISTS
                (SELECT 1 FROM skill_topics t WHERE t.skill_id=s.id AND t.title ILIKE ?))
            ORDER BY s.name,m.title
            """, skill,skill,format,format,"%"+query+"%","%"+query+"%");
    }

    public List<Map<String,Object>> steps(String email, int role) throws SQLException {
        return Jdbc.rows("""
            SELECT skill_id AS "skillId",name,description,required_level AS "requiredLevel",
                   current_level AS "currentLevel",self_level AS "selfLevel",confirmed_level AS "confirmedLevel",demand
            FROM user_role_skills WHERE email=? AND role_id=?
            ORDER BY greatest(required_level-current_level,0)*(1+demand) DESC,skill_id
            """, email,role);
    }

    public List<Map<String,Object>> categories(int skill) throws SQLException {
        return Jdbc.rows("SELECT DISTINCT r.category FROM roles r JOIN role_skills rs ON r.id=rs.role_id WHERE rs.skill_id=? ORDER BY r.category",skill);
    }

    public List<Map<String,Object>> topics(int skill) throws SQLException {
        return Jdbc.rows("SELECT title FROM skill_topics WHERE skill_id=? ORDER BY title",skill);
    }

    public List<Map<String,Object>> graphEdges() throws SQLException {
        return Jdbc.rows("SELECT prerequisite_skill_id AS from,skill_id AS to FROM skill_dependencies ORDER BY 1,2");
    }

    public List<Map<String,Object>> market() throws SQLException {
        return Jdbc.rows("""
            SELECT r.id,r.name,m.snapshot_date::text AS "snapshotDate",m.vacancy_count AS "vacancyCount",
                   m.salary_median AS "salaryMedian",m.salary_growth AS "salaryGrowth",m.vacancy_growth AS "vacancyGrowth"
            FROM roles r JOIN role_market m ON m.role_id=r.id ORDER BY r.id
            """);
    }

    public List<Map<String,Object>> trends(int role) throws SQLException {
        return Jdbc.rows("""
            SELECT s.id,s.name,v.share,v.vacancy_count AS count FROM role_market m
            JOIN role_stats_snapshot_skills v ON v.snapshot_id=m.snapshot_id JOIN skills s ON s.id=v.skill_id
            WHERE m.role_id=? ORDER BY v.share DESC,s.id
            """,role);
    }
}
