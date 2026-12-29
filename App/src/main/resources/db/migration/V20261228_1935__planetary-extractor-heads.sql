-- Where the heads of each kept extractor program were, on the planet. They go when their program goes.
-- Programs read before this have none.

CREATE TABLE planetary_extractor_head (
    character_id uuid             NOT NULL,
    planet_id    bigint           NOT NULL,
    pin_id       bigint           NOT NULL,
    install_time timestamptz      NOT NULL,
    head_id      integer          NOT NULL,
    latitude     double precision NOT NULL,
    longitude    double precision NOT NULL,
    PRIMARY KEY (character_id, planet_id, pin_id, install_time, head_id),
    FOREIGN KEY (character_id, planet_id, pin_id, install_time)
        REFERENCES planetary_extractor_program (character_id, planet_id, pin_id, install_time) ON DELETE CASCADE
);
