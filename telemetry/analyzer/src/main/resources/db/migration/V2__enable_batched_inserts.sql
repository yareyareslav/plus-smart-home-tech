ALTER TABLE conditions ALTER COLUMN id DROP IDENTITY;
CREATE SEQUENCE conditions_id_seq INCREMENT BY 50;
SELECT setval('conditions_id_seq', COALESCE(MAX(id), 0) + 50, false) FROM conditions;
ALTER TABLE conditions ALTER COLUMN id SET DEFAULT nextval('conditions_id_seq');
ALTER SEQUENCE conditions_id_seq OWNED BY conditions.id;

ALTER TABLE actions ALTER COLUMN id DROP IDENTITY;
CREATE SEQUENCE actions_id_seq INCREMENT BY 50;
SELECT setval('actions_id_seq', COALESCE(MAX(id), 0) + 50, false) FROM actions;
ALTER TABLE actions ALTER COLUMN id SET DEFAULT nextval('actions_id_seq');
ALTER SEQUENCE actions_id_seq OWNED BY actions.id;
