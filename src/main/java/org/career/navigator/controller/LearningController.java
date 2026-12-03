package org.career.navigator.controller;

import org.career.navigator.integration.LearningAssistant;
import org.career.navigator.repository.*;
import org.career.navigator.service.*;
import com.google.gson.*;
import spark.*;
import java.util.*;

public class LearningController {
    private final Gson gson;
    private final LearningRepository data;
    private final LearningService learning;
    private final SkillCatalog skills;
    private final QuizRepository attempts;
    private final QuizService quizzes;
    private final LearningAssistant assistant;
    public LearningController(Gson gson, SkillCatalog skills, LearningAssistant assistant) {
        this.gson=gson; this.skills=skills; this.assistant=assistant;
        data=new LearningRepository();
        learning=new LearningService(data,new AccountRepository());
        attempts=new QuizRepository();
        quizzes=new QuizService(skills,attempts,assistant);
    }

    public void registerRoutes(Service http) {
        http.get("/materials",(r,s)->gson.toJson(Map.of("materials",data.materials(
            r.queryParams("skillId")==null ? null : Integer.valueOf(r.queryParams("skillId")),
            Objects.toString(r.queryParams("q"),""),r.queryParams("format")))));
        var graph=new SkillGraphService(skills,data);
        http.get("/skills/graph",(r,s)->gson.toJson(graph.graph()));
        http.get("/learning/skills/:id",(r,s)->{
            int id=Integer.parseInt(r.params(":id"));
            var skill=skills.findById((long)id).orElseThrow(()->new NoSuchElementException("Skill not found"));
            return gson.toJson(learning.card(r.attribute("email"),skill));
        });
        http.get("/plan",(r,s)->gson.toJson(learning.plan(r.attribute("email"))));
        http.get("/market/compare",(r,s)->gson.toJson(Map.of("roles",learning.compare(r.attribute("email")))));
        http.get("/dashboard",(r,s)->gson.toJson(learning.dashboard(r.attribute("email"))));
        http.get("/recommendation",(r,s)->gson.toJson(Map.of("advice",
            assistant.advice(learning.nextSkills(r.attribute("email"))))));
        http.post("/tests",(r,s)->start(r,s,false));
        http.post("/tests/generate",(r,s)->start(r,s,true));
        http.post("/tests/:id/submit",(r,s)->{
            var body=object(r);
            if(!body.has("answers") || !body.get("answers").isJsonArray()) throw new IllegalArgumentException("Expected answers");
            var answers=new ArrayList<Integer>();
            for(var value:body.getAsJsonArray("answers")) answers.add(integer(value));
            var result=attempts.submit(r.attribute("email"),UUID.fromString(r.params(":id")),answers);
            if(result==null) throw new NoSuchElementException("Attempt not found");
            return gson.toJson(result);
        });
    }

    private String start(Request r,Response s,boolean generate) throws Exception {
        var body=object(r);
        var difficulty=body.get("difficulty");
        if(difficulty!=null && (!difficulty.isJsonPrimitive() || !difficulty.getAsJsonPrimitive().isString()))
            throw new IllegalArgumentException("Invalid difficulty");
        var result=quizzes.start(r.attribute("email"),integer(body.get("skillId")),difficulty==null ? "easy" : difficulty.getAsString(),generate);
        s.status(201);
        return gson.toJson(result);
    }

    private static JsonObject object(Request r) {
        var value=JsonParser.parseString(r.body());
        if(!value.isJsonObject()) throw new IllegalArgumentException("Expected JSON object");
        return value.getAsJsonObject();
    }

    private static int integer(JsonElement value) {
        if(value==null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Expected an integer");
        try { return value.getAsBigDecimal().intValueExact(); }
        catch(ArithmeticException e) { throw new IllegalArgumentException("Expected an integer"); }
    }
}
