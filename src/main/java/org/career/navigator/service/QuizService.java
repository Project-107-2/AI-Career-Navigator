package org.career.navigator.service;

import org.career.navigator.dto.QuizQuestion;
import org.career.navigator.integration.LearningAssistant;
import org.career.navigator.repository.*;
import java.util.*;
import java.sql.SQLException;

public class QuizService {
    private final SkillCatalog skills;
    private final QuizRepository attempts;
    private final LearningAssistant assistant;
    public QuizService(SkillCatalog skills,QuizRepository attempts,LearningAssistant assistant) {
        this.skills=skills;
        this.attempts=attempts;
        this.assistant=assistant;
    }

    public Map<String,Object> start(String email,int skillId,String difficulty,boolean generate) throws SQLException {
        var skill=skills.findById((long)skillId).orElseThrow(()->new NoSuchElementException("Skill not found"));
        if(!Set.of("easy","medium","hard").contains(difficulty))
            throw new IllegalArgumentException("Invalid difficulty");
        List<QuizQuestion> questions;
        if(generate) {
            questions=assistant.questions(skill.getName(),difficulty);
            if (questions==null || questions.isEmpty() || questions.size()>50 || questions.stream().anyMatch(Objects::isNull))
                throw new IllegalStateException("Invalid generated questions");
        } else {
            if(!difficulty.equals("easy")) throw new IllegalArgumentException("Choose easy for the catalog quiz");
            var pool=new ArrayList<>(skills.all());
            pool.removeIf(s->s.getId().equals(skill.getId()) || s.getDescription()==null);
            Collections.shuffle(pool);
            var choices=new ArrayList<>(List.of(skill.getDescription(),pool.get(0).getDescription(),
                pool.get(1).getDescription(),pool.get(2).getDescription()));
            Collections.shuffle(choices);
            var names=new ArrayList<>(List.of(skill.getName(),pool.get(0).getName(),pool.get(1).getName(),pool.get(2).getName()));
            Collections.shuffle(names);
            questions=List.of(new QuizQuestion("Что описывает "+skill.getName()+"?",choices,choices.indexOf(skill.getDescription())),
                new QuizQuestion("Какая технология подходит под описание: "+skill.getDescription()+"?",names,names.indexOf(skill.getName())));
        }
        var id=attempts.start(email,skillId,difficulty,questions);
        if(id==null) throw new NoSuchElementException("User or skill not found");
        return Map.of("attemptId",id,"questions",questions.stream().map(q->Map.of("prompt",q.prompt(),"options",q.options())).toList());
    }
}
