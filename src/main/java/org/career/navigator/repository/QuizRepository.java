package org.career.navigator.repository;

import org.career.navigator.Database;
import org.career.navigator.dto.QuizQuestion;
import com.google.gson.Gson;
import java.sql.*;
import java.util.*;

public class QuizRepository {
    private final Gson gson=new Gson();

    public UUID start(String email,int skill,String difficulty,List<QuizQuestion> questions) throws SQLException {
        UUID id=UUID.randomUUID();
        int count=Jdbc.update("""
            INSERT INTO quiz_attempts(id,user_id,skill_id,difficulty,questions)
            SELECT ?,u.id,s.id,?,?::jsonb FROM users u CROSS JOIN skills s WHERE u.email=? AND s.id=?
            """,id,difficulty,gson.toJson(questions),email,skill);
        return count==1 ? id : null;
    }

    public Map<String,Object> submit(String email, UUID id,List<Integer> answers) throws SQLException {
        try (Connection db=Database.connect()) {
            db.setAutoCommit(false);
            try (var select=db.prepareStatement("""
                SELECT a.*,r.passed,r.confirmed_level FROM quiz_attempts a JOIN users u ON u.id=a.user_id
                LEFT JOIN skill_test_results r ON r.id=a.result_id WHERE a.id=? AND u.email=? FOR UPDATE OF a
                """)) {
                select.setObject(1,id);
                select.setString(2,email);
                try(var rs=select.executeQuery()) {
                    if(!rs.next()) return null;
                    var questions=gson.fromJson(rs.getString("questions"),QuizQuestion[].class);
                    if(rs.getObject("result_id")!=null)
                        return result(rs.getInt("correct_count"),questions.length,rs.getInt("confirmed_level"));
                    if(answers==null || answers.size()!=questions.length || answers.stream().anyMatch(a->a==null || a<0 || a>3))
                        throw new IllegalArgumentException("Submit one option (0-3) per question");
                    int correct=0;
                    for(int i=0;i<questions.length;i++) if(answers.get(i)==questions[i].answer()) correct++;
                    int score=100*correct/questions.length;
                    int level=score<70 ? 0 : switch(rs.getString("difficulty")) {
                        case "easy" -> 2; case "medium" -> 3; default -> 5;
                    };
                    try(var insert=db.prepareStatement("""
                            INSERT INTO skill_test_results(user_id,skill_id,score,confirmed_level,passed)
                            VALUES (?,?,?,nullif(?,0),?) RETURNING id
                            """); var update=db.prepareStatement("UPDATE quiz_attempts SET result_id=?,correct_count=? WHERE id=?")) {
                        insert.setInt(1,rs.getInt("user_id")); insert.setInt(2,rs.getInt("skill_id"));
                        insert.setInt(3,score); insert.setInt(4,level); insert.setBoolean(5,level>0);
                        try(var saved=insert.executeQuery()) {
                            saved.next(); update.setInt(1,saved.getInt(1));
                            update.setInt(2,correct); update.setObject(3,id); update.executeUpdate();
                        }
                    }
                    db.commit();
                    return result(correct,questions.length,level);
                }
            } catch (SQLException | RuntimeException e) {
                db.rollback(); throw e;
            }
        }
    }

    private static Map<String,Object> result(int correct,int total,int level) {
        return Map.of("correct",correct,"total",total,"passed",level>0,"confirmedLevel",level);
    }
}
