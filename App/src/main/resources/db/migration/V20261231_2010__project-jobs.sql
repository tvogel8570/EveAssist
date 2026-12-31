-- Corporation industry jobs matched to projects, and the state of each jobs read (see architecture/project-progress.md).
-- Only jobs that match a project, that the user decided about, or that wait for a decision are stored. No foreign key to
-- corporation: that row is deleted and made again when an account's characters leave and rejoin. A null project_id is an
-- unassigned job, or one marked as not a project job (rejected).
CREATE TABLE project_job (
    owner_account_id       uuid        NOT NULL REFERENCES account (public_id) ON DELETE CASCADE,
    job_id                 bigint      NOT NULL,
    eve_corporation_id     bigint      NOT NULL,
    project_id             bigint      REFERENCES project (id) ON DELETE CASCADE,
    assigned_by_user       boolean     NOT NULL,
    rejected               boolean     NOT NULL,
    activity_id            integer     NOT NULL,
    blueprint_item_id      bigint      NOT NULL,
    blueprint_type_id      integer     NOT NULL,
    product_type_id        integer,
    runs                   integer     NOT NULL,
    successful_runs        integer,
    status                 text        NOT NULL,
    start_date             timestamptz NOT NULL,
    end_date               timestamptz NOT NULL,
    completed_date         timestamptz,
    facility_id            bigint      NOT NULL,
    output_location_id     bigint      NOT NULL,
    blueprint_location_id  bigint      NOT NULL,
    -- only one of the account's own characters; another member is not stored
    installer_character_id bigint,
    PRIMARY KEY (owner_account_id, job_id)
);
CREATE INDEX project_job_project_ix ON project_job (project_id);

CREATE TABLE industry_job_fetch (
    owner_account_id   uuid        NOT NULL REFERENCES account (public_id) ON DELETE CASCADE,
    eve_corporation_id bigint      NOT NULL,
    fetched_at         timestamptz,
    data_at            timestamptz,
    problem            text,
    PRIMARY KEY (owner_account_id, eve_corporation_id)
);
