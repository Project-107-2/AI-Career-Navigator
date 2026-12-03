ALTER TABLE skill_materials ADD COLUMN IF NOT EXISTS format TEXT NOT NULL DEFAULT 'documentation'
    CHECK (format IN ('documentation','course','article','book','video','practice'));
ALTER TABLE skill_materials ADD COLUMN IF NOT EXISTS minutes INTEGER NOT NULL DEFAULT 30 CHECK (minutes > 0);

CREATE TABLE IF NOT EXISTS skill_topics (
    skill_id INTEGER NOT NULL REFERENCES skills ON DELETE CASCADE,
    title TEXT NOT NULL,
    PRIMARY KEY (skill_id, title)
);

CREATE TABLE IF NOT EXISTS quiz_attempts (
    id UUID PRIMARY KEY,
    user_id INTEGER NOT NULL REFERENCES users ON DELETE CASCADE,
    skill_id INTEGER NOT NULL REFERENCES skills,
    difficulty TEXT NOT NULL CHECK (difficulty IN ('easy','medium','hard')),
    questions JSONB NOT NULL CHECK (jsonb_typeof(questions) = 'array' AND jsonb_array_length(questions) > 0),
    correct_count INTEGER,
    result_id INTEGER UNIQUE REFERENCES skill_test_results,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE OR REPLACE VIEW role_market AS
SELECT r.id AS role_id, latest.snapshot_date, latest.vacancy_count, latest.salary_median,
       round(100.0 * (latest.salary_median - previous.salary_median) / nullif(previous.salary_median,0), 1) AS salary_growth,
       round(100.0 * (latest.vacancy_count - previous.vacancy_count) / nullif(previous.vacancy_count,0), 1) AS vacancy_growth,
       latest.id AS snapshot_id
FROM roles r
LEFT JOIN LATERAL (
    SELECT * FROM role_stats_snapshots WHERE role_id=r.id ORDER BY snapshot_date DESC LIMIT 1
) latest ON true
LEFT JOIN LATERAL (
    SELECT * FROM role_stats_snapshots WHERE role_id=r.id
      AND snapshot_date BETWEEN (latest.snapshot_date - interval '1 year 1 month')
                            AND (latest.snapshot_date - interval '1 year')
    ORDER BY snapshot_date DESC LIMIT 1
) previous ON true;

CREATE OR REPLACE VIEW user_role_skills AS
SELECT u.id AS user_id, u.email, rs.role_id, s.id AS skill_id, s.name, s.description,
       rs.required_level, a.level AS self_level, t.best AS confirmed_level,
       coalesce(least(a.level,t.best),0) AS current_level,
       coalesce(m.share,0) AS demand
FROM users u CROSS JOIN role_skills rs
JOIN skills s ON s.id=rs.skill_id
LEFT JOIN user_skill_assessments a ON a.user_id=u.id AND a.skill_id=s.id
LEFT JOIN LATERAL (
   SELECT max(confirmed_level) AS best FROM skill_test_results
   WHERE user_id=u.id AND skill_id=s.id AND passed
) t ON true
LEFT JOIN role_market market ON market.role_id=rs.role_id
LEFT JOIN role_stats_snapshot_skills m ON m.snapshot_id=market.snapshot_id AND m.skill_id=s.id;

CREATE TABLE IF NOT EXISTS career_profiles (
    user_id INTEGER PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    resume TEXT NOT NULL,
    job_title TEXT NOT NULL,
    experience_years INTEGER NOT NULL CHECK (experience_years >= 0),
    skills TEXT NOT NULL,
    desired_salary INTEGER NOT NULL CHECK (desired_salary >= 0)
);
