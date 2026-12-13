DO $$
BEGIN
    IF to_regnamespace('riviamigo') IS NOT NULL AND to_regnamespace('odometrix') IS NULL THEN
        ALTER SCHEMA riviamigo RENAME TO odometrix;
    END IF;
END $$;
