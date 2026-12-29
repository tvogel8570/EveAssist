-- A user's planetary colonies, read from ESI while the account has colony tracking on. Everything here hangs from
-- planetary_fetch: removing the character, deleting the account or turning tracking off removes it all.

CREATE TABLE planetary_fetch (
    character_id uuid        PRIMARY KEY REFERENCES character (public_id) ON DELETE CASCADE,
    account_id   uuid        NOT NULL REFERENCES account (public_id) ON DELETE CASCADE,
    next_read_at timestamptz NOT NULL,
    list_read_at timestamptz,
    problem      text
);

-- The colonies as ESI last gave them.
CREATE TABLE planetary_colony (
    character_id    uuid        NOT NULL REFERENCES planetary_fetch (character_id) ON DELETE CASCADE,
    planet_id       bigint      NOT NULL,
    solar_system_id integer     NOT NULL,
    planet_type     text        NOT NULL,
    upgrade_level   integer     NOT NULL,
    num_pins        integer     NOT NULL,
    last_update     timestamptz NOT NULL,
    PRIMARY KEY (character_id, planet_id)
);

-- Their buildings, replaced at each read. Contents, links, routes and positions are not kept.
CREATE TABLE planetary_pin (
    character_id     uuid    NOT NULL,
    planet_id        bigint  NOT NULL,
    pin_id           bigint  NOT NULL,
    type_id          integer NOT NULL,
    schematic_id     integer,
    product_type_id  integer,
    cycle_time       integer,
    qty_per_cycle    integer,
    head_count       integer,
    install_time     timestamptz,
    expiry_time      timestamptz,
    last_cycle_start timestamptz,
    PRIMARY KEY (character_id, planet_id, pin_id),
    FOREIGN KEY (character_id, planet_id) REFERENCES planetary_colony (character_id, planet_id) ON DELETE CASCADE
);

-- Every extractor program that was read. ESI gives only the current one, so these rows cannot be fetched again. They do
-- not hang from the colony: a program is kept when its colony is gone.
CREATE TABLE planetary_extractor_program (
    character_id    uuid             NOT NULL REFERENCES planetary_fetch (character_id) ON DELETE CASCADE,
    planet_id       bigint           NOT NULL,
    pin_id          bigint           NOT NULL,
    install_time    timestamptz      NOT NULL,
    expiry_time     timestamptz      NOT NULL,
    solar_system_id integer          NOT NULL,
    planet_type     text             NOT NULL,
    extractor_type  integer          NOT NULL,
    product_type_id integer          NOT NULL,
    cycle_time      integer          NOT NULL,
    qty_per_cycle   integer          NOT NULL,
    head_count      integer          NOT NULL,
    head_radius     double precision,
    first_seen_at   timestamptz      NOT NULL,
    PRIMARY KEY (character_id, planet_id, pin_id, install_time)
);
