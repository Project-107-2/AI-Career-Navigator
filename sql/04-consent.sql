ALTER TABLE users ADD COLUMN IF NOT EXISTS terms_accepted_at TIMESTAMPTZ;

DO $migration$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema=current_schema() AND table_name='users' AND column_name='target_role_id'
    ) THEN
        ALTER TABLE users ADD COLUMN target_role_id INTEGER REFERENCES roles ON DELETE SET NULL;
        IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=current_schema()
                   AND table_name='users' AND column_name='target_role') THEN
            UPDATE users u SET target_role_id=r.id FROM roles r WHERE lower(trim(u.target_role))=lower(r.name);
        END IF;
    END IF;
END
$migration$;
