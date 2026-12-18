ALTER TABLE medical_profiles
    ALTER COLUMN height_cm TYPE NUMERIC(5, 2) USING height_cm::numeric,
    ALTER COLUMN weight_kg TYPE NUMERIC(5, 2) USING weight_kg::numeric;
