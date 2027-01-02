CREATE TABLE IF NOT EXISTS lockdown (
    section TEXT NOT NULL,
    id TEXT NOT NULL,
    data TEXT NOT NULL,
    PRIMARY KEY (section, id)
) WITHOUT ROWID;
