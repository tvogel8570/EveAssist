## Handoff

_2026-12-27 21:02 from `Tim-Xoticpc` · last commit `7b140e8` Merge pull request #156 from tvogel8570/pi-colonies-page_

### Where things stand
Slice C of planetary industry (colony tracking) is finished: PR #155 (collect) and PR #156 (page) are merged into
`development`, and issue #153 is closed. It was tried in development against real ESI. It is not released to production.

### Done this session
- The "Track colonies" feature, the hourly reader (`planetary/internal/background`), stored extractor programs, export and
  delete on turn-off, and the privacy policy wording.
- The Colonies page (`/planetary/colonies`), factory-only planets included.

### Decisions
- A single colony's ESI route is not cached: the `esi_cache` key would name the planet beside the character, and support
  can read that table (see `documentation/architecture/planetary.md`).
- Factory-only colonies are listed after the mining ones in the same table. A separate table, and hiding idle colonies,
  were offered and not chosen.

### Open questions
- None.

### Next steps
1. Release to production by `documentation/runbooks/update-deployment.md`. The developer added the colony scope to the
   EVE developer applications.
2. Compare the stored extractor programs with the planner's assumption of 10 P2 per hour (issue #151).
3. Slice D is pending: it needs groups, which are not ready for implementation.

Before PR #139 (`market-orders-collect`) merges: give its two migrations timestamps later than `20261228.0026`, or Flyway
refuses to start wherever colony tracking was applied first. A dev database that already ran them then needs their tables
dropped and their two rows removed from `flyway_schema_history`.

### Not in git
- The dev database on `Tim-Xoticpc` has PR #139's two migrations, so `development` needs
  `SPRING_FLYWAY_IGNORE_MIGRATION_PATTERNS=*:missing,*:future` to start there.
- The stored colonies and extractor programs are only in that database.
- `documentation/research/pi-analysis/` exists only in the `EveAssist-pi-analysis` worktree on `Tim-Xoticpc`. It is
  excluded from git, and removing the worktree deletes it.

Delete this file once the work it describes has been picked up.
