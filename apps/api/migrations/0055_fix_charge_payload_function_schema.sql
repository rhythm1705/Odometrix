-- Fix leftover `riviamigo.` schema references inside charge-payload helper functions
-- after migration 0051 renamed the application schema to `odometrix`.

CREATE OR REPLACE FUNCTION odometrix.semantic_charge_payload(input jsonb)
RETURNS jsonb
LANGUAGE plpgsql
IMMUTABLE
STRICT
AS $$
DECLARE
    key text;
    child jsonb;
    result jsonb;
BEGIN
    IF jsonb_typeof(input) = 'object' THEN
        result := '{}'::jsonb;
        FOR key, child IN SELECT object_key, object_value FROM jsonb_each(input) AS entries(object_key, object_value)
        LOOP
            IF key NOT IN ('updatedAt', 'retrievedAt', 'capturedAt', 'observedAt', 'fetchedAt', 'lastUpdatedAt') THEN
                result := result || jsonb_build_object(key, odometrix.semantic_charge_payload(child));
            END IF;
        END LOOP;
        RETURN result;
    ELSIF jsonb_typeof(input) = 'array' THEN
        result := '[]'::jsonb;
        FOR child IN SELECT value FROM jsonb_array_elements(input) AS values(value)
        LOOP
            result := result || jsonb_build_array(odometrix.semantic_charge_payload(child));
        END LOOP;
        RETURN result;
    END IF;

    RETURN input;
END;
$$;

CREATE OR REPLACE FUNCTION odometrix.charge_payload_fingerprint(input jsonb)
RETURNS bytea
LANGUAGE sql
IMMUTABLE
STRICT
AS $$
    SELECT digest(convert_to(odometrix.semantic_charge_payload(input)::text, 'UTF8'), 'sha256')
$$;
