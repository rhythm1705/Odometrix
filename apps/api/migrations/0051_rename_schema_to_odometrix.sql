DO $$
BEGIN
    IF to_regnamespace('riviamigo') IS NOT NULL AND to_regnamespace('odometrix') IS NULL THEN
        ALTER SCHEMA riviamigo RENAME TO odometrix;
    END IF;
END $$;

CREATE OR REPLACE FUNCTION odometrix.reject_theme_revision_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF current_setting('odometrix.allow_theme_revision_delete', true) = 'on'
       OR current_setting('riviamigo.allow_theme_revision_delete', true) = 'on' THEN
        RETURN OLD;
    END IF;

    RAISE EXCEPTION 'theme revisions are append-only';
END;
$$;

SET search_path = odometrix, timeseries, public;
