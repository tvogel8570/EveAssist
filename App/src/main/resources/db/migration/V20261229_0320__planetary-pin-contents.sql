-- What each building of a colony held when ESI last worked it out. Replaced with the buildings at each read.

CREATE TABLE planetary_pin_content (
    character_id uuid    NOT NULL,
    planet_id    bigint  NOT NULL,
    pin_id       bigint  NOT NULL,
    type_id      integer NOT NULL,
    amount       bigint  NOT NULL,
    PRIMARY KEY (character_id, planet_id, pin_id, type_id),
    FOREIGN KEY (character_id, planet_id, pin_id)
        REFERENCES planetary_pin (character_id, planet_id, pin_id) ON DELETE CASCADE
);
