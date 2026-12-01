CREATE TABLE beslutteroversikt_enhet_valg (
    veileder_ident TEXT PRIMARY KEY,
    enheter TEXT[] NOT NULL,
    rad_opprettet TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    rad_sist_endret TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
