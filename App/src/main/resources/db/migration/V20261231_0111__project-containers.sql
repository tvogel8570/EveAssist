-- The corporation containers whose contents are a project's stock (see architecture/project-progress.md). No foreign key
-- to corporation: that row is deleted and made again when an account's characters leave and rejoin, so the EVE
-- corporation id is held. live is false while the project is archived, which frees the container for another project.
CREATE TABLE project_container (
    project_id         bigint  NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    owner_account_id   uuid    NOT NULL REFERENCES account (public_id) ON DELETE CASCADE,
    eve_corporation_id bigint  NOT NULL,
    container_item_id  bigint  NOT NULL,
    live               boolean NOT NULL,
    PRIMARY KEY (project_id, container_item_id)
);

-- A container's contents count for one live project only.
CREATE UNIQUE INDEX project_container_live_ux ON project_container (owner_account_id, container_item_id) WHERE live;
