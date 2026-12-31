# Project stock and job progress

Status: draft, interview in progress. Added 2026-12-30 from discussions on 2026-12-29 and 2026-12-30. Not built.

While a [project](projects.md) is being made, EveAssist shows what is left to build and to buy, from the items in the
project's containers and the industry jobs that are running.
How it is to be built is in the [architecture draft](../architecture/project-progress.md).

## The developer's way of working

The developer assembles and names a container for each project, usually in a corporation hangar, finds existing stock in
various places and moves it into the container, keeps the project's blueprints there, and installs jobs from and into it.
The builder is a Director of the corporation. A material is often split over several jobs, and more is sometimes made than
the project needs, to have it in stock or to make hauling easier.

## Containers

- A project links to **one or more containers**. More than one is for building in several structures, which reactions will
  need.
- Their contents are the project's stock. Stock the user has not moved into them does not count, so nothing is reserved:
  stock in one project's containers is not seen by another project.
- **Every item that is not assembled counts**, blueprints included. The developer chose "not assembled" rather than
  "packaged" so that blueprints count. ESI marks a blueprint copy as assembled (`is_singleton`), so the code must not go by
  that mark alone for blueprints.
- A linked container holds no other containers (the game does not allow it), and ships in it are packaged.
- **A container belongs to one live project.** Two may not link the same one, since both would count its contents.
- Only **corporation containers** are supported. Containers in a character's hangar, and characters' own jobs, are out of
  scope.
- The link is to the container's item id, not its name, so renaming the container keeps it.
- Linking a container asks once which of the user's facilities its station or structure is, so that a job run there is
  worked out with that facility's bonuses. The answer serves every project.
- A corporation's container is read with the corporation's assets, so it needs that
  [feature](pilot-inventory.md#corporation-assets-of-your-own-corporations) and a Director.

## Work left

- **Stock changes only the work left.** The delivered cost and the quote stay those of building the whole project from
  nothing (see [Projects](projects.md)), so a quoted project stays locked while its progress changes.
- For each built item: **Needed**, **Have** (in the containers), **In jobs** and **To build**. For each material:
  **Needed**, **Have** and **To buy**.
- Items are worked out from the products down to their parts. To build is what is needed less what is held and what is in
  jobs, never below zero, and only what is still to be built raises the need for its parts and materials.
- A product already in a container counts like a part.
- The figures are not typed over. To hold stock back, the user does not move it into the container.
- What is left over after the need is covered is shown as **surplus**.
- The project page needs a list of materials, which it does not have today.

## Blueprints

Decided by the developer on 2026-12-31: copying and invention take long enough to affect a delivery date, so the progress
page shows the blueprints too.

- An invented item needs blueprint runs twice over: to make the parts it is built from, and **to invent it**. Both are
  counted (the developer, 2026-12-31).
- For each item still to build: the **runs needed**, the runs held, the runs short, and the ME and TE of the blueprints held.
- **Only blueprints in the linked containers count**, as for materials. An original there covers any number of runs.
  Blueprints held elsewhere are listed so that they can be moved.
- A blueprint whose ME differs from the project's is pointed out, because To build and To buy use the project's ME.
- **Runs only, no times.** The total time depends on how many jobs run at once, which is not sequenced yet.
- **No delivery date** on a project until full scheduling is planned and built (the developer).

## Gather list

For each item still missing, the list shows where the user's characters and corporations hold it, so that the user can
move it into the container. The developer wants this.

## Industry jobs

The app reads the corporation's industry jobs. The developer decided this over marking jobs by hand.

- **A job belongs to the project whose container receives its output** (`output_location_id`). The place the blueprint came
  from (`blueprint_location_id`) is the fallback.
- Jobs are **added up by product**, and units are runs times the units of one run. No job is matched to one of the jobs the
  project was costed with, so any split works, and extra units show as surplus.
- A job that fits no linked container but makes something a project needs is listed as **unassigned**, with a suggested
  project from the product and the start date. The user confirms it. Marking by hand is only for this.
- The corporation's job list holds other members' jobs. **Only matched and unassigned jobs are stored.**
- `active`, `paused` and `ready` jobs count as in jobs. `cancelled` and `reverted` jobs do not count.
- **Invention** output counts only once the job is delivered, and by `successful_runs`: `delivered` alone does not say that
  it succeeded. The ME, TE and runs of the new copy come from the corporation's blueprints.
- Reading needs the scope `esi-industry.read_corporation_jobs.v1`. ESI asks for the Factory Manager role, and a Director's
  read worked. The privacy statement has to cover jobs when this is built.

- While an invention job runs, its datacores and decryptors count as covered, so To buy does not ask for them again.
  The copies it makes still count only once it is delivered.
- Other corporation members are not named. A job shows who installed it only for the user's own characters.

## Assets lag behind jobs

Jobs are cached for 5 minutes and assets for about an hour, so the asset list can be older than what the jobs say.

- A job that **started after** the asset data still has its materials listed, so they are taken off what is held.
- A job **delivered after** the asset data is not yet listed, so its output is added to what is held.
- ESI does not give a job's materials. The app works them out from the recipe, the blueprint's ME and the facility's
  bonus, with the [same rounding as costing](costing-detail.md).
- ME is not part of a job, and a blueprint in use is missing from the asset list, so the app keeps each blueprint's ME from
  before the job started.
- A job that started or was delivered **close to the asset data's time** may or may not be included in it. Its lines are
  **marked uncertain** until a later asset read settles it. "Close" starts at 5 minutes either side, and is adjusted as
  more is observed.
- An uncertain line shows the **cautious figures with a ⚠ marker**: To build and To buy as if the job's timing fell the
  worse way for the project. The other figures show on hover or tap. The developer chose this over a range, or the
  hopeful figure.
- The page shows the age of the asset data and of the job data.

## Observed against real data

Checked on 2026-12-29 and 2026-12-30 with a test container in a corporation hangar, one manufacturing job and one
invention job, installed by two different characters.

- **Differs from the ESI documentation.** The OpenAPI spec describes `output_location_id` as normally a station, or a
  corporation facility. For jobs installed into a container it holds the **container's item id**, as
  `blueprint_location_id` does. A job that delivers to the hangar holds the corporation office's id.
- A manufacturing job (2 runs, ME 10, 1% structure bonus) used exactly the quantities the costing rule gives for all five
  materials.
- While a job runs, its blueprint and its inputs are gone from the container (once the asset data is newer than the job).
  The output, and a returned blueprint copy, appear there after delivery.
- A container that is repackaged and assembled again has a new item id, even with the same name in the same hangar, so
  its link is lost.
- Asset data stamped one minute after a job's `completed_date` already included its output (one observation).
- Not observed: a failed invention, a reaction, a copying or research job's effect on the container, and a job from a
  character's own hangar.

## Mockups

- [`project-job-progress.html`](../mockups/project-job-progress.html): the To build and To buy tables. Its ways of marking
  jobs by hand were made before the developer decided that jobs are read.
- [`project-use-stock.html`](../mockups/project-use-stock.html): superseded, kept for the materials list. Its location
  picker and editable "From stock" figure were dropped for containers.

- [`project-unassigned-jobs.html`](../mockups/project-unassigned-jobs.html): three ways to show unassigned jobs. The
  developer chose A, a card above the tables. The user picks the project there and adds the job, or marks it as not a
  project job. The page says which project it went to, and both can be undone.
