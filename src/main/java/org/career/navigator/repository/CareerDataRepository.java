package org.career.navigator.repository;

import org.career.navigator.dto.CareerData;
import java.sql.SQLException;
import java.util.Map;

public class CareerDataRepository {
    public Map<String,Object> find(String email) throws SQLException {
        var rows=Jdbc.rows("""
            SELECT c.resume,c.job_title AS "currentRole",c.experience_years AS "experienceYears",
                   c.skills,c.desired_salary AS "desiredSalary",r.name AS "targetRole"
            FROM career_profiles c JOIN users u ON u.id=c.user_id
            LEFT JOIN roles r ON r.id=u.target_role_id WHERE u.email=?
            """,email);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public boolean save(String email,CareerData data) throws SQLException {
        return Jdbc.update("""
            INSERT INTO career_profiles(user_id,resume,job_title,experience_years,skills,desired_salary)
            SELECT id,?,?,?,?,? FROM users WHERE email=?
            ON CONFLICT (user_id) DO UPDATE SET resume=excluded.resume,job_title=excluded.job_title,
                experience_years=excluded.experience_years,skills=excluded.skills,desired_salary=excluded.desired_salary
            """,data.resume(),data.currentRole(),data.experienceYears(),data.skills(),data.desiredSalary(),email)==1;
    }
}
