-- The colour of each character and corporation of an account, kept so that it never changes once given. It was worked out
-- from the holder's place in the account's lists on every request, so linking a character shifted every corporation.
-- holder_id is a character's or a corporation's public id, so there is no foreign key: rows of holders that are gone
-- are removed by the app. The colour is a number of the palette in app.css (seg-0 and on).
CREATE TABLE holder_color (
    holder_id        uuid     PRIMARY KEY,
    owner_account_id uuid     NOT NULL REFERENCES account (public_id) ON DELETE CASCADE,
    color            smallint NOT NULL CHECK (color BETWEEN 0 AND 23)
);
CREATE INDEX holder_color_owner_ix ON holder_color (owner_account_id);

-- Give the holders that exist the colours they show now, so nothing changes on the day this runs: the characters in the
-- order they were linked, then the corporations by name.
INSERT INTO holder_color (holder_id, owner_account_id, color)
SELECT public_id, owner_account_id,
       ((row_number() OVER (PARTITION BY owner_account_id ORDER BY linked_at, eve_character_id) - 1) % 24)::smallint
FROM character;

INSERT INTO holder_color (holder_id, owner_account_id, color)
SELECT c.public_id, c.owner_account_id,
       (((SELECT count(*) FROM character ch WHERE ch.owner_account_id = c.owner_account_id)
         + row_number() OVER (PARTITION BY c.owner_account_id ORDER BY c.name, c.eve_corporation_id) - 1) % 24)::smallint
FROM corporation c;
