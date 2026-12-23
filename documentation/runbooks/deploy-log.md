# Deploy Log

One entry per build and deploy of prod, newest last. No secrets. The procedure is in [Initial deployment](initial-deployment.md) and
[Deploying an update](update-deployment.md).

## 2026-11-12: first build, not yet deployed

- Commit `a13eb6a` on branch `prod-deployment`. Both images built for `linux/arm64` on the developer's x86 machine (the Keycloak one under
  QEMU emulation) and pushed to ECR in `us-west-2`.
- App: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-app:0.1.0-a13eb6a`, digest
  `sha256:436225ac5ba22480a82aa16d1ecdb1a3129f159f74638db895d73f1260f29316`.
- Keycloak: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-keycloak:0.1.0-a13eb6a`, digest
  `sha256:6362f3bd77c2f6537639b697936b32a4bd2d23e1f8241ce08db1ffa02c9de2c6`. It carries the realm file of that commit.
- SDE in RDS: Fuzzwork build 3687575, 2026-11-11.
- RDS instance `eveassist-prod`, EC2 `$EVEASSIST_INSTANCE_ID`. No RDS snapshot taken yet.

## 2026-11-12: first start on the instance

- Started with `start.sh` after an RDS snapshot `pre-first-start`. Running now: App `0.1.0-a13eb6a` (digest `sha256:436225ac…`) and
  Keycloak `0.1.0-6813893` (digest `sha256:d1cbf6db…`, Keycloak 26.8.2 on the commit that added the `kc-admin-api` scope).
- Public checks passed from the internet: pages answer, certificates are Let's Encrypt for both names, `/admin/` and `/realms/master` answer
  404, security headers are present, `security.txt` shows the public contact.
- Found and fixed on the first start:
  - The app crashed once because Keycloak's `/health/live` turned healthy before the realm import finished. The prod health check now asks
    for the realm's discovery document.
  - The app's health check ran under `CMD-SHELL` (dash, no `/dev/tcp`) and could never pass. It now runs as `bash -c`.
  - Keycloak 26.8.2 refuses admin API calls unless the token has the `kc-admin-api` scope. Dev ran 26.8.1, which did not, and hid it. The
    realm file now gives the `eveassist-admin` client that scope, and Keycloak is pinned to 26.8.2 for dev and prod.
- The `EveAssist` realm was deleted and imported again from the image three times while this was fixed. At that point it held only the
  service account: no users, no EVE logins, no sessions.
- Not yet done: the first EVE sign-in, ADMIN role for the developer's account, a named Keycloak admin with the bootstrap admin removed and
  brute-force protection on the `master` realm, a character link, the account deletion on the live stack, the per-visitor limit check from two
  networks, the restore test, and the CloudWatch alarm.

## 2026-11-12: first sign-in and Keycloak admin

- First EVE sign-in on the live site worked: one `account` row, one Keycloak person with an `eve` identity, no warnings or errors in the
  Keycloak or app logs, and the session cookie is `Secure; HttpOnly; SameSite=Lax`. Sign-in goes through the whole chain: app, Keycloak, EVE
  and back, with the callback `https://auth.eveassist.net/realms/EveAssist/broker/eve/endpoint`.
- The Keycloak `master` realm now has a named admin with the `admin` role and a password the developer typed at kcadm's own prompt. The
  bootstrap admin `kcbootstrap` was deleted, and brute-force protection is on for the `master` realm too (failure factor 10, no permanent
  lockout). It was done with kcadm in an SSM shell, because a Windows browser cannot reach the plugin's loopback port (see the initial
  runbook, step 9). The bootstrap values stay in Secrets Manager only because Compose requires them to start.
- No SSM session logging is configured (the account has no `SSM-SessionManagerRunShell` document, so shell sessions leave no transcript,
  only the session history). Worth enabling if more than one person gets shell access.
- Not yet done: a character link, the account deletion on the live stack, the per-visitor `/try` limit from two networks, the restore test, and
  the CloudWatch alarm.

## 2026-11-12: character link, export and account deletion on the live stack

- Two characters were linked with all five read-only scopes (both features on). ESI answered: 2,878 asset rows were stored. The two stored
  refresh tokens are 40 bytes of AES-GCM ciphertext with a 12-byte nonce each, not readable as text, and name the key
  `kms-<12 hex digits>`, which is what the wrapped key in Secrets Manager gives. The app log held no JWT, `refresh_token`, `access_token`,
  `Bearer`, `client_secret` or `eat_` string, and no warnings or errors.
- KMS is asked once per app start, not per token: CloudTrail shows seven `Decrypt` calls with the purpose `eveassist-refresh-tokens` (one per
  start this evening) and none while the two tokens were encrypted at link time. Only the link window was covered by CloudTrail when checked;
  its delivery lags by minutes.
- The data export held the account, both characters without any token, the features, and no plans.
- The account was deleted from the account page. Checked against a baseline taken just before (1 account, 2 characters, 2 tokens, 2,878 assets,
  2 features, 1 corporation, 1 Keycloak user with 1 EVE identity): every row is gone, no orphans, no sessions, the Keycloak user is gone, and
  the realms are intact. This was the first live run of the real `KeycloakAdmin` with the `kc-admin-api` scope. The app logged no warning, so
  EVE confirmed both revocations. EVE's own page for third-party applications is the place to see it from the player's side.
- Still open: the per-visitor `/try` limit from two networks, the restore test, and the CloudWatch alarm.

## 2026-11-12: Keycloak stops keeping EVE's tokens, and monitoring

- A sign-in that asks for no scopes still gets a refresh token from EVE, and Keycloak kept it (`storeToken` was on). Nothing in EveAssist reads it
  and Keycloak never revokes an upstream token (no revoke code in its broker package, checked in the 26.8.2 sources), so a deleted account's
  token was dropped without being revoked at EVE. `storeToken` and `addReadTokenRoleOnCreate` are now off in the realm file and, set in place with
  kcadm, in the live realm. Checked after deleting the account and signing in again: the new EVE identity has no stored token and the user has no
  `read-token` role. EVE keeps a consent entry for the sign-in application on the player's third-party applications page, which only the player can
  remove (the deletion page and the privacy policy say so).
- On the player's EVE page, the linked characters no longer list EveAssist after a deletion, so the token revocation is confirmed from EVE's side.
- Monitoring, from `Infrastructure/prod/alarms.sh` (run with `ALERT_EMAIL` set; the address is not in the repository): metric filters in the namespace
  `EveAssist/Prod` for ERROR lines, failed ESI fetches (the app logs a WARN with "failed", not the HTTP status, so 420 and 429 are not counted apart)
  and Caddy's upstream errors; alarms for each, for the instance status check and for the CPU credit balance; and a Route 53 health check of
  `/privacy` with its alarm in us-east-1. Route 53's checkers in five regions all answered 200.
- The billing alarm's email subscription had never been confirmed, so it would not have emailed anyone. Both subscriptions were sent again and
  must be confirmed by clicking the link in each message.

## 2026-11-12: Caddy allowlist for the auth host

- The auth host's Caddy rules changed from a denylist (`/admin*`, `/realms/master*`, `/metrics*` answer 404) to an allowlist: only
  `/realms/EveAssist*` and `/resources/*` go to Keycloak, everything else answers 404 from Caddy. Before this, `/` was proxied and
  redirected to `http://localhost:8080/admin/`.
- The Caddyfile was copied to the instance by hand in an SSM shell (the branch is not pushed). `caddy reload` said `config is unchanged`,
  because the single-file bind mount still held the old inode after `mv`. `docker restart` on the Caddy container fixed it. The lesson is
  in "Changing the Caddyfile" of the update runbook.
- Checked from the internet: `/`, `/x`, `/admin/`, `/realms/master` and `/metrics` answer 404 from Caddy; the realm's discovery document,
  keys and account page answer 200; the app and `/privacy` answer 200.
- The developer signed in with EVE through the allowlist: the login page was styled and the sign-in completed.
- Still open: the restore test.

## 2026-11-12: `docker compose down` and start again

- `docker compose -p eveassist down` (run from a directory without a Compose file, so it needs no secrets) removed the three containers and the
  network, keeping the volumes. `sudo ./start.sh` brought everything back: Keycloak healthy after 16 s, the app healthy about 45 s after the
  start, same image digests as before, the same Let's Encrypt certificate (not reissued, valid to 2027-02-10).
- Checked from the internet: `auth.` answers 404 for `/`, `/x`, `/admin/`, `/realms/master` and `/metrics`, and 200 for the realm's discovery
  document; the app, `/privacy` and `security.txt` answer 200. A browser tab signed in before the restart was still signed in after it, so
  sessions survive (they are in Postgres).
- About one request in 25 from the developer's WSL machine timed out, also against Cloudflare and AWS sites, so it is that machine's network
  and not the server.
- Still open: the restore test.

## 2026-11-12: `/try` per-visitor limit, the header chain

- The limit itself could not be reached from outside: a plan holds at most 10 products, and one visitor fetches only prices that are not
  already in the shared cache, so about 60 product adds as one visitor did not leave any item unpriced.
- A throwaway `traefik/whoami` container on the Compose network, behind a temporary Caddy route `/_probe` (removed afterwards, the Caddyfile
  is back to the committed one), showed what Caddy sends to its upstream. From two networks (network A and network B) the upstream
  got each computer's own public address in `X-Forwarded-For`; a forged `X-Forwarded-For`, `-Proto` and `-Host` from the client were all
  replaced. `RemoteAddr` was Caddy's address on the Docker network (172.18.0.3).
- Not checked live: that Tomcat (`server.forward-headers-strategy=native`) turns that header into the request's remote address for requests
  from the Docker subnet. That is covered by `ProdProfileIT.theVisitorsAddressIsTheOneCaddyForwarded` (prod profile, `X-Forwarded-For` in, the filter sees that address
  as the remote address) and by Tomcat's default trusted proxies, which include `172.16.0.0/12`, the Docker network. The gate item is closed on the
  two together, not on a live run of the limit.
- The Caddyfile was changed in place with `tee` (same inode), so `caddy reload` was enough and Caddy was not restarted.

## 2026-11-12: restore test

- A manual snapshot of `eveassist-prod` (`restore-test-20261112`) was restored to a new private instance `eveassist-restore-test` (`db.t4g.small`,
  the `eveassist-prod` subnet group and security group, not publicly accessible). The restore took about 10 minutes.
- Checked from the instance with SQL as the master user: Flyway at `20261110.2008` with 20 migrations (the repository's latest migration is
  `V20261110_2008__plan-archive.sql`), SDE build 3687575 with 53,925 `invTypes` rows, the one account, the 26 expected tables including
  `spring_session*`, and in the `keycloak` database the realms `master` and `EveAssist` with 3 users.
- The whole stack was then run on the copy by changing `RDS_HOST` in `prod.env` (kept as a backup, restored afterwards): Flyway validated 20
  migrations and changed nothing, the app was healthy after 12 s, Keycloak and the app both held their connection pools on the copy
  (`keycloak_owner -> keycloak: 3`, `eveassist_app -> eveassist: 10`), sign-in with EVE worked through the restored Keycloak realm, and the
  developer's data was as expected. A sign-in tab that had been left open was no longer signed in, which fits Keycloak's 30 minute idle
  timeout and not the restore.
- Switched back to `eveassist-prod`, checked the URLs of the app, checked the site from the internet, signed in again. The restored instance and
  its snapshot were deleted (no final snapshot). The backup `prod.env` copy was removed. The snapshots `pre-first-start` and
  `eveassist-final-snapshot` were left alone.
- Learned: the instance role may not call `rds:DescribeDBInstances` (by design), so a script on the instance must be given the master secret's
  ARN. The stack's directory is owned by root, so changing `prod.env` needs `sudo`.
- Launch gate: the restore test, the `/try` item and the restart check are done. Items without a recorded check yet: removing a single character
  (the account deletion revoked both tokens, but a plain character removal was not run on its own), the privacy policy read against the
  schema, and a test ERROR that makes the alarm email arrive.
- Checked from the internet afterwards: `http://` answers 308 to `https://` for both names, and the footer shows the operator, the early-preview
  wording, the privacy and `security.txt` links, `build a13eb6a` (the running image's commit) and the CCP © notice.

## 2026-11-12: removing a single character

- The developer removed one linked character from the Characters page on the live site, and its inventory data was removed with it. The
  page showed the plain green message ("The character is removed, with its saved access and stored data."), not the revoke-failed warning that
  `CharactersController` adds when EVE does not accept the revocation, so the token was revoked at EVE. Not yet tested: removing the character that is also the sign-in
  character (issue #24).


## 2026-11-12: alert delivery

- The alarm tests showed the chain up to SNS working (CloudWatch recorded each publish to `eveassist-alerts` as successful, and the upstream alarm's
  emails arrived three times). All alerts, and the billing alarm, go to one address that is hosted at Microsoft 365. While Outlook had an outage
  the same afternoon, the error alarm's emails could not be read. The developer decided not to add a second subscriber, so a Microsoft outage can hide an
  alarm: the instance status check, the site-down health check and the CloudWatch console are the other places to look.

## 2026-11-12: the instance role's KMS access narrowed

- The `TokenKey` statement of the instance role's inline policy went from `kms:Encrypt`, `kms:Decrypt` and `kms:GenerateDataKey` to `kms:Decrypt`
  only, with the condition `kms:EncryptionContext:purpose = eveassist-refresh-tokens`. The app's only KMS call is that `Decrypt` at start-up
  (checked in `KmsDataKeyProvider`). The previous policy was saved before the change, to put back if the app could not start.
- Tested: after the change the app container was restarted. CloudTrail shows the instance role's `Decrypt` with that purpose at the app's start,
  78 seconds after the `PutRolePolicy` call, without an error, and the site answered 200 on every checked address. A deliberate `kms:Encrypt`
  from the instance with the same context was refused with `AccessDenied`.
  The app showed `(healthy)` after the restart, and the developer signed in and the Characters page of a linked character loaded, which
  shows that the stored refresh tokens still decrypt.
- Not changed: anyone holding the role (any container, through the metadata service) can still do the one `Decrypt` that the app does, so this
  removes abilities, it does not protect the key against code running on the instance. The `db-setup.sh` SDE load now runs as `eveassist_sde`;
  removing the role's standing read of the RDS master secret is the next, separate step.

## 2026-11-12: the instance role no longer reads the RDS master secret

- `db-setup.sh sde` now connects as `eveassist_sde` (password from `eveassist/db`), so only `init` needs the master user. The init script already gave that
  role `CREATE` on the database. Tested first against a throwaway Postgres with the project's own init script: a first load and a replacement load
  work as that role, the application role can read the result and cannot write to it. The new file was copied to the instance by hand (the old one
  is kept as `db-setup.sh.bak` there).
- The `ReadOwnSecrets` statement of the instance role's inline policy lost the `rds!db-...` resource, so it reads only `eveassist/*`. The previous
  policy was saved before the change.
- Checked on the instance: the script prints its usage and exits 2 when no mode is given, `eveassist_sde` logs in and shows `CREATE` on the
  database and all 53,925 rows of `invTypes`, `describe-secret` on the master secret is refused with `AccessDeniedException`, and `eveassist/app` is
  still readable. The site answered 200 on every checked address. Not run: a real SDE reload, which waits for the next EVE patch and will be the
  first real use of this path.
- The role still lets any container on the instance do the one `Decrypt` the app does (step above). The `manage-users` service account in Keycloak
  is unchanged, by decision, until an admin area exists.

## 2026-11-12: the error alarm test is accepted

- The test ERROR line (written to the app container's standard output at 18:11:28 UTC) reached CloudWatch Logs, `eveassist-prod-errors` went from OK to
  ALARM at 18:12:00 UTC and back to OK at 18:24:00 UTC, and CloudWatch recorded each notification to `eveassist-alerts` as successfully executed. Through the
  same topic and subscription the `eveassist-prod-upstream-unreachable` alarm's emails arrived on three occasions the same day.
- The developer's mailbox, hosted at Microsoft 365, was unreachable for part of the afternoon (a Microsoft Outlook disruption), and the two
  `eveassist-prod-errors` emails themselves were not seen. The developer accepted the item on that evidence: the alarm fired, AWS sent the
  notifications, and the topic and the subscription demonstrably deliver.

## 2026-11-12: go-live, first testers

- The developer invited the first 2 testers (initial runbook, step 11). The state at that point: image digests as in the first start (app
  `0.1.0-a13eb6a`, Keycloak `0.1.0-6813893`), every alarm `OK` with its actions on (none was left silenced), no ERROR lines in the 30 minutes before, and
  the site, `/try` and the realm answering 200.
- The launch gate was closed except one item, which stays open on purpose: the privacy policy page was read against the schema and what it
  left out is now written into it, but four sentences still do not match what the code does (issues #25 to #28: corporation data after a character is
  removed, the 10-hour session limit, `esi_cache` rows, data kept after a feature is turned off).
- Nobody watches the first hours by hand: the developer chose to wait for the testers' feedback, which may take a couple of days because they
  are volunteers. The safety net is the alarms (errors, ESI failures, upstream errors, instance status, CPU credits, the site-down health check and
  the billing alarm), which email one Microsoft-hosted mailbox. A watch that I (Claude) started was stopped at the developer's request.
- Running code is the build of commit `a13eb6a`. The repository's `prod-deployment` branch, with the fixes made since (the `start.sh` secrets check,
  the Keycloak token retry, the runbooks), is not pushed and not deployed.

## 2026-11-12: release v0.2.0 (build 3ec2628), the first update of prod

- **What was built:** the tip of `development`, commit `3ec2628` (the merge of pull request #37), after `./mvnw verify` passed on it (BUILD SUCCESS,
  236 unit tests, 404 integration tests, 2 skipped live-service tests). Both images were built for `linux/arm64` on the developer's machine and checked
  before pushing: the jar in the app image has the same SHA-256 as the jar from the verify run, `GIT_COMMIT=3ec2628` is in it, and the realm file in the
  Keycloak image equals the one in git. Tags `0.2.0-3ec2628` (immutable in ECR):
  - App: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-app:0.2.0-3ec2628`, digest
    `sha256:a9efc8993956abc03f3560b4058e6218065ac30f4b7480c51c3d78443f5ff969` (read back from ECR).
  - Keycloak: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-keycloak:0.2.0-3ec2628`, digest
    `sha256:c20bd8558f0a46b7ab3eb0dc86b087676e50420b274dd6d776be8e722f77002e`.
- **What changed compared with the running build** (`563b081` here, the equivalents of the old ids `a13eb6a` and `6813893`): no migration. App: the Keycloak
  service-account token is replaced and the deletion tried once more when Keycloak refuses the cached one, a changed message, and the privacy policy
  additions. Keycloak image: the realm file now has `storeToken` and `addReadTokenRoleOnCreate` off, which the live realm already had from the earlier
  `kcadm` change, so nothing is imported again. On the instance: the new `start.sh` (stops when a secret cannot be fetched).
- **Snapshot and rehearsal** (update runbook steps 4 and 2): snapshot `pre-v0-2-0` (the first name tried, `pre-v0.2.0`, was refused because RDS names
  cannot contain dots). It was restored to `eveassist-rehearsal`: private, the `eveassist-rds` group, no deletion protection, no backups. The new app image
  ran against it as one throwaway container (`rehearse-app.sh`, 900 MB cap, Docker's log driver): health `UP`, 20 migrations validated, "No migration
  necessary", started in 19.6 s, 2,091 MB of host memory still available. The Keycloak image was not rehearsed, by decision. The copy was then deleted,
  and a check found no instance, snapshot, retained backup or security group of it.
- **Deploy** (about 21:25 UTC, by the developer from a clip): new `start.sh` copied in place (checked by checksum against the repository), `images.env`
  changed to the two digests (the old file kept as `images.env.bak-v0-1-0`), `sudo ./start.sh app keycloak`. Keycloak logged "Realm 'EveAssist' already
  exists. Import skipped" (no re-import, nobody signed out), the app validated 20 migrations, needed none and started in 12.8 s. No ERROR line in the
  prod log group afterwards. The footer shows `build 3ec2628` (browser and curl), the privacy page carries the new wording, `/`, `/try`, `/privacy`,
  `security.txt` and the realm's discovery document answer 200, `/admin/` on the auth host answers 404, and the developer signed in.
- **Alarm:** `eveassist-prod-upstream-unreachable` went to ALARM at 21:26:55 UTC, because Caddy could not reach the restarting containers, and back to OK
  at 21:31:55 UTC by itself. It was not silenced beforehand: the developer ran the deploy before that was done. The developer cannot read the alert mailbox while Outlook is down and
  accepts the alarms as right. The deploy's own checks do not depend on it.
- **GitHub rules found on the way:** `main` is covered by the ruleset "primary branches" (shared with `development`, no bypass), which requires pull
  requests and forbids force pushes and deletion, so the fast-forward push in `CLAUDE.md` could never have worked. `CLAUDE.md` now says a release goes by
  pull request with a merge commit. A second ruleset, "release tags", protects `v*` tags from deletion and change.
- **Still to do:** the tag `v0.2.0` on `3ec2628`, the pull requests to `main` and back, and deleting the snapshot `pre-v0-2-0` once the release is
  accepted, by 2026-11-19. Not obtained: the Hikari pending-connections reading (the one command printed an empty line).


## 2026-11-12: support access to the database, tested on a copy

Not a production change. The design in `support-access.md` (fixed-host tunnel document, non-admin role, IAM-token logins, `support_ro` and
`support_rw` with an allowlist) was built and tested on a throwaway copy restored from a snapshot, with `SupportRolesIT` covering the database part.
Production has none of it yet: no tunnel document, role, IAM authentication or database roles.

## 2026-11-12: support access set up on production

- **What changed:** IAM authentication on the RDS instance, and the two login roles `support_ro` and `support_rw` with the grants of
  `Infrastructure/prod/support-roles.sql`. The tunnel document `EveAssist-RdsTunnel` and the role `EveAssist-support-ro` already existed (created
  earlier, tested on a copy). No app, Keycloak or Caddy change, no migration, no restart, no downtime.
- **Way back:** snapshot `pre-support-roles` taken first. Deleted the same day, at the developer's request, after every check had passed.
- **Order:** snapshot; IAM authentication on (the status was `configuring-iam-database-auth` for a short while, the site answered 200 throughout);
  the script run twice as the master user (both runs ok, both roles `iam=true`, not superuser); then the checks below.
- **Checks, all passed:** both roles log in with real IAM tokens; `support_ro` reads `account` and the SDE and is refused on `character_token`,
  `spring_session` and `spring_session_attributes`; its writes are refused, also after `SET TRANSACTION READ WRITE`; `support_rw` is refused a
  plain write, may delete from a fix-up table in a read-write transaction, and is refused on `account` and `plan`; an ordinary password is refused;
  the `keycloak` database is out of reach; the site answered 200 afterwards.
- **Open:** the privacy policy does not yet say that the operator can read account data for support (issue 45, on hold by decision).
  The throwaway test copy and its snapshot were deleted the same day.

## 2026-11-13: release v0.3.0 (build 269c9bd)

- **What was built:** the tip of `development`, commit `269c9bd` (the merge of pull request #48), after `./mvnw verify` passed on it. The first attempt, built
  from `76dede5`, was pushed to ECR as `0.3.0-76dede5` and **never deployed**: the footer change (the release version in the footer) was merged
  in between, so the release was started again from `269c9bd`. Tag `0.3.0-269c9bd` (immutable in ECR):
  - App: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-app:0.3.0-269c9bd`, digest
    `sha256:4e358e86dc8751d4dae6c6547601958b7945afd6943c992fdf43d548d5d30b06` (read back from ECR).
  - Keycloak: **unchanged**, still the 0.2.0 image (`0.2.0-3ec2628`, digest `sha256:c20bd8558f0a46b7ab3eb0dc86b087676e50420b274dd6d776be8e722f77002e`). Its
    Dockerfile and realm file did not change since `3ec2628`, so it was not rebuilt or pushed (a local Keycloak build of that run was dropped).
- **What changed compared with v0.2.0:** no migration. A removed character's or deleted account's ESI cache rows (the ETag and expiry of each route) are now
  deleted with it, and an assets fetch that is answered "unchanged" when nothing was ever stored asks ESI for the whole list: a character with no assets
  shown now shows them. The footer reads `build <version> (<commit>)`. The privacy policy now says when and how the operator looks at data for support
  (this closes the "Open" item of the support-access entry above). The support-access runbook, the prod helper scripts and the update runbook, which this
  release was the first run of by hand.
- **Snapshot and rehearsal** (update runbook sections 3 and 4): snapshot `pre-v0-3-0`. Restored to `eveassist-rehearsal` (private, the `eveassist-rds`
  group, no deletion protection, no backups). The app image ran against it as one throwaway container: health `UP`, 20 migrations validated, "No
  migration necessary", started in 12.1 s, host memory 2,024 MB available before and 1,754 MB with it running. The copy was deleted and the checks found
  no instance, snapshot or retained backup of it.
- **Privacy review** (the `privacy-review` skill, first run; range `v0.2.0` to `development` plus the fix branch for 0.3.1): no wording change. Two
  questions, both answered by the developer: the ESI cache rows of characters removed before this release are the developer's own account and accepted;
  both support roles exist in prod and are tested.
- **Deploy:** 01:25 UTC on 2026-11-14 (20:25 US Eastern on the 13th), the app by the runbook (section 5). No alarm fired. The first request after the start is in the
  app log at 01:26:52 UTC (`DispatcherServlet ... Completed initialization in 3 ms`).
- **Checked after the deploy:** the footer shows `build 0.3.0 (269c9bd)` (seen from outside; the site answers 200), and the character with no assets now shows its assets.
- **Found:** the Hikari pending-connections check of the Verify section could not be done. On the management port (8081) the metrics need an admin
  sign-in: the app answered `302` to the Keycloak login, although `concurrency-tuning.md` and `initial-deployment.md` say the port needs none. Only health was
  covered by a test there. Fixed for 0.3.1 (a security filter chain for the management port, with tests). A first version of that fix also took the app's own
  requests in a run without a separate management port (tests failed); that is corrected, and the fix is not merged yet. The tests also showed that one more Spring context
  in the test run exhausted the test database's connections, so the new footer test closes its context.
- **Tag:** `v0.3.0` on `269c9bd`, pushed by the developer. Its annotation is the placeholder text `...`, not the digests (tags `v*` cannot be updated); this entry
  holds what the annotation should have said.
- **Still to do:** the pull requests to `main` and back, and deleting the snapshot `pre-v0-3-0` once the release is accepted, by 2026-11-20.

## 2026-11-14: release v0.3.1 (build c780e63)

- **What was built:** the tip of `development`, commit `c780e63` (the merge of pull request #51), after `./mvnw verify` passed on it (BUILD SUCCESS, 239 unit and
  426 integration tests, 2 skipped). Pushed to ECR at 13:48 UTC. Tag `0.3.1-c780e63` (immutable in ECR):
  - App: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-app:0.3.1-c780e63`, digest
    `sha256:55508610a4ba3fb4380c95b41e69c4f844bd4678e7cef6c7319f05e159ff869b` (read back from ECR).
  - Keycloak: **unchanged**, still `0.2.0-3ec2628` (digest `sha256:c20bd8558f0a46b7ab3eb0dc86b087676e50420b274dd6d776be8e722f77002e`). Its Dockerfile and realm file did
    not change since `3ec2628`, so it was not rebuilt.
- **What changed compared with v0.3.0:** no migration. The management port (8081) serves health and metrics without a sign-in, as the runbooks said; 0.3.0 redirected
  metrics requests to the Keycloak login. The new security filter chain applies only when the management port is a port of its own. The rest is test setup
  (`FooterVersionIT` closes its Spring context so the test Postgres keeps connections for the browser tests) and documentation and scripts that do not run in the
  app: the update runbook after its first full run, `rehearse-app.sh` printing the `images.env` lines, RDS snapshot commands and the potential pipeline page.
- **Snapshot and rehearsal** (update runbook sections 3 and 4): snapshot `pre-v0-3-1` (13:48 UTC). Restored to `eveassist-rehearsal` (14:08 UTC), deleted 14:19 UTC, and
  no instance of it remains. The Flyway and health lines of the rehearsal were not captured in this log; the deploy followed it.
- **Deploy:** 08:30 US Central on 2026-11-14 (14:30 UTC), the app by the runbook (section 5). No further observations.
- **Checked after the deploy:** the management port answers `200` on `/actuator/metrics` (3,406 bytes listing the metric names) and `hikaricp.connections.pending` 0.0,
  `.active` 0.0, `.max` 10.0, all `200`, at 14:34 UTC. This is the Hikari reading that could not be taken after 0.3.0.
- **Release to main:** tag `v0.3.1` on `c780e63`, pushed by the developer (annotation: app digest, `Keycloak: unchanged`, the pull requests #51 and #50, `Notes: none`).
  Pull request #52 (`development` to `main`, merge commit `895fc56`) and #53 (back, merge commit `538a2a0`); the trees are identical.
- **Snapshot `pre-v0-3-0`** is deleted (the list of manual snapshots shows only `pre-v0-3-1`).
- **Still to do:** delete the snapshot `pre-v0-3-1` once the release is accepted, by 2026-11-21.

## 2026-11-30: release v0.4.0 (build ee489a3)

- **What was built:** commit `ee489a3`, the last commit of pull request #86, with the same tree as `development` after its merge (`4c81c02`), on which
  `./mvnw verify` passed before the push (about 02:58 UTC; 505 unit and 855 integration tests, 0 failures, 3 skipped). Pushed to ECR at 03:09 UTC. Tag
  `0.4.0-ee489a3` (immutable in ECR):
  - App: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-app:0.4.0-ee489a3`, digest
    `sha256:878d6908efe1ce038dcb76afe078f1ab665650e9262fad795eaf5ede7823a68e` (read back from ECR).
  - Keycloak: **unchanged**, still `0.2.0-3ec2628` (digest `sha256:c20bd8558f0a46b7ab3eb0dc86b087676e50420b274dd6d776be8e722f77002e`). Its Dockerfile and realm file did not
    change since `3ec2628`.
- **What changed compared with v0.3.1:** projects and facilities, market analysis, the Blueprints page, a fuller account export, the privacy statement
  (dated 2026-11-29), and **16 migrations**. Two new read-only ESI scopes for blueprints. Pull requests #54 to #86.
- **Snapshot and rehearsal** (update runbook sections 3 and 4): snapshot `pre-v0-4-0`. The rehearsal at 03:20 UTC: health `UP`, 36 migrations validated,
  started in 16.3 s, host memory 1,172 MB available with it running. The script did not list the migrations it applied (its filter is fixed after this
  release).
- **Privacy review:** the `privacy-review` skill over `main` to `development` at `81340e1` asked for changes, made in #84. No later run over the whole
  release is recorded here.
- **Deploy:** the app, started at 03:28:54 UTC on 2026-11-30 (22:28 US Eastern on the 29th) in 14.6 s; the 16 migrations applied in 0.3 s.
- **Checked after the deploy:** the footer shows `build 0.4.0 (ee489a3)`. From 02:50 to 03:58 UTC the app group had no `ERROR` line and no line about an
  exhausted connection pool or an ESI 420 or 429. The first order book load took 19.0 s (19,236 items from 343,077 orders). The first history pass read
  4,065 items in 2 m 32 s with none failed, lowest ESI error allowance seen 100. All six alarms were `OK`. The developer reported the verification
  complete.
- **After the deploy:** `support-roles.sql` run twice, both `ok`; neither role is a superuser and both use IAM login. A first try went to a different
  database, because something else held the tunnel's local port, and changed nothing. The commands now require the database's own name.
- **Snapshot `pre-v0-4-0`** is deleted (no manual snapshot is listed).
- **The rehearsal database** still existed at 03:58 UTC and is deleted (checked later the same night: only `eveassist-prod` is listed, and no
  retained backup of the copy).
- **Release to main:** pull request #87 (`development` to `main`, merge commit `ff2e310`) and #88 (back, merge commit `3bb8106`); the trees are identical.
- **The web server's access log** was not on after the deploy (found 03:58 UTC): `compose.yaml` and `Caddyfile` had not been copied to the instance. The
  log group and the role's permission were in place. The developer copied both files and recreated Caddy; the first line in `/eveassist/prod/proxy` is
  from 04:13 UTC. Checked at 04:15 UTC with test requests: they appear with the user agent and without request or response headers, the
  sign-in parameters are removed (app host) and the whole query is dropped (sign-in host), no health check was logged, no new Caddy line reached
  `/eveassist/prod`, and the group's retention is 14 days. Between the deploy and the change, Caddy lines went to `/eveassist/prod`, kept 30 days
  (6 of them error lines, which can hold addresses), although the privacy statement says 14.
- **Alarms:** until `alarms.sh` was run again, the upstream-unreachable filter stayed on `/eveassist/prod`, where Caddy no longer writes, so that alarm saw
  nothing from 04:13 UTC. The developer ran it. Checked at 04:18 UTC: the filter is on `/eveassist/prod/proxy` and gone from `/eveassist/prod`, all six
  alarms are `OK` with actions on, and their email subscriptions are confirmed.
- **Tag:** `v0.4.0` on `ee489a3`, pushed on 2026-11-30 (annotation: both image digests, the pull requests since v0.3.1, `Notes: none`; what went wrong
  after the deploy is in this entry).

## 2026-11-30: weekly backup fixed, old web server lines deleted

No build or deploy. These changes followed a review of the CloudWatch monitoring.

- **Weekly backup:** the AWS Backup jobs of 11-15, 11-22 and 11-29 had all failed, because the 09:00 UTC schedule was too close to the database's
  automated backup window (10:01 UTC), and the vault `eveassist-prod` held no recovery point. No alarm covered backup jobs. The schedule of
  `eveassist-weekly` is now Sundays at 12:00 UTC, otherwise unchanged. An on-demand backup into the same vault, kept 28 days, was started at
  16:23 UTC and completed at 16:31 UTC; its recovery point is kept until 12-28. The first run on the new schedule is on 2026-12-06: check the vault after it.
- **Old web server lines:** the log stream `eveassist-caddy-1` in `/eveassist/prod` is deleted. It held Caddy's lines from 11-12 01:34 to
  11-30 04:13 UTC, 680 of them with a visitor's address, kept 30 days there although the privacy statement says 14. That includes the 6 error lines
  of the v0.4.0 entry above. Checked afterwards: the group holds only the app and Keycloak streams, a 30-day query finds no Caddy line, and the
  stream of the same name in `/eveassist/prod/proxy` is still there.
- **Backup alarm:** `eveassist-prod-backup-failed` created in `us-west-2`, emailing `eveassist-alerts` when a backup job into the vault fails, and
  added to `alarms.sh`. Tested by forcing it into
  `ALARM` at 17:15 UTC: it was back to `OK` at 17:16 UTC, and CloudWatch recorded both notifications as sent to the topic. A real failed job has
  not set it off.
- **Termination protection:** turned on for the production instance, which had it off. Checked afterwards with the instance attribute.

## 2026-12-02: release v0.5.0 (build c31c21f)

- **What was built:** commit `c31c21f`, the merge of pull request #98, the tip of `development`. `./mvnw clean verify` passed on it before the build
  (section 2, step 1). Pushed to ECR at 14:52 UTC. Tag `0.5.0-c31c21f`:
  - App: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-app:0.5.0-c31c21f`, digest
    `sha256:34c535b6d8d1e8eec7c78ce6f04fd57a3d6871bf787c07fc95f9cf0b833b968e` (read back from ECR).
  - Keycloak: **unchanged**, still `0.2.0-3ec2628` (digest `sha256:c20bd8558f0a46b7ab3eb0dc86b087676e50420b274dd6d776be8e722f77002e`). Its three
    files did not change since `3ec2628`.
- **What changed compared with v0.4.0:** background log lines carry a task name and a run id; warnings and alarms for ESI rate limiting, server  errors and fetches given up on; Docker keeps no local copy of the prod logs (`cache-disabled` in `compose.yaml`); the weekly backup schedule and its alarm; runbook checks for a stale jar and an image of the wrong commit. **No migration** (36, as in v0.4.0). No new ESI scope. Pull requests #89 to #98.
- **Earlier attempts, and why they did not count:** the first images, `0.5.0-3bf94f9` and `0.5.0-42c5986`, were built from an older checkout and then from a jar built before a pull (`./mvnw verify` was written inline in the runbook text and was missed). `42c5986`'s image named the new commit and held the old code. Both stay in ECR (tags are immutable) and **must not be deployed**. <What reached production during attempts 1 and 2, if anything, and how it was put back.> The runbook now has `./mvnw clean verify` as a block of its own, and section 2 step 5 and `release-status.sh` refuse a stale jar or an image of another commit (#97, #98).
- **Snapshot and rehearsal:** snapshot `pre-v0-5-0`, taken 2026-12-01 17:55 UTC, the day before the deploy, and not taken again for the last attempt: a restore from it would lose what was written in those 21 hours. The rehearsal database was restored from it five times; the one for the deployed image was restored at 14:56 UTC and deleted at 15:03 UTC (RDS events). Rehearsal: <health UP, "Successfully validated 36 migrations", "No migration necessary", started in N s, host memory N MB available>.
- **Privacy review:** the `privacy-review` skill over `main` to `development` at `3bf94f9` (2026-12-01) found no change needed to the statement, which had already been updated for the new log contents (#94), and asked for one runbook sentence, fixed in #96. #96 to #98 came after that run and were not reviewed by it; #96 removes the local copy of the logs, which brings the instance in line with the retention the statement promises.
- **Host files:** `compose.yaml` copied to the instance through Session Manager ("Changing `compose.yaml` on the instance"); checksums `OK`
  for `compose.yaml` and `Caddyfile`. `Caddyfile` unchanged.
- **Deploy:** `sudo ./start.sh` with no service names recreated all three containers, at 15:10:13 to 15:10:15 UTC, each with
  `cache-disabled=true`; `docker logs` refuses on the instance, as intended. Keycloak started in 11.9 s (realm import skipped, the realm
  exists). The app started at 15:10:52 UTC in 13.7 s: 36 migrations validated, no migration necessary.
- **Checked after the deploy:** <the footer shows `build 0.5.0 (c31c21f)`>. From 15:10 UTC to <time> the app group had no `ERROR` line and no
  "ESI fetch failed", "ESI rate limited" or "ESI server error" line. The first contract load read 75 contracts in 8.4 s and the first order
  book load took 24.0 s (19,249 items from 343,549 orders), both with run ids. All alarms `OK` with actions on at <time>. <Section 6 results:
  sign-in, Characters and Inventory, the changed features, `/try`, the connection pool metrics.>
- **Keycloak warning:** after the restart Keycloak logs that the client `eveassist-app` has the deprecated "Full scope allowed" switch on.
  Recorded as #99; nothing is broken.
- **Tag:** `v0.5.0` on `c31c21f`, pushed. Two wrong local tags came first and were deleted before any push: `v` (VERSION and COMMIT empty
  in a new shell) and `v0.5.0` on `5a67aae` (COMMIT was the checked-out commit, not the built one). The tag block now stops on both (#100).
- **Release to main:** pull request #101 (`development` to `main`, merge commit `e8b8a50`) and #102 (back, merge commit `7c41400`); the trees are
  identical. #101 was missing from GitHub's pull request list for a while, although it was open; the direct link worked.
- **Still to do:** delete the snapshot `pre-v0-5-0` once the release is accepted, by 2026-12-09. Check the vault after the first weekly
  backup on the new schedule, 2026-12-06.

## 2026-12-07: release v0.6.0 (build 2aa2535)

- **What was built:** commit `2aa2535`, the merge of pull request #115, the tip of `development`. `./mvnw clean verify` passed on it before the build
  (section 2, step 1). Tag `0.6.0-2aa2535`:
  - App: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-app:0.6.0-2aa2535`, digest
    `sha256:e3fc09a2e19bfd0e5931ff9b6b581f340e8b249b910630c0619a8b46895d4075` (read back from ECR).
  - Keycloak: **unchanged**, still `0.2.0-3ec2628` (digest `sha256:c20bd8558f0a46b7ab3eb0dc86b087676e50420b274dd6d776be8e722f77002e`). Its three
    files did not change since `3ec2628`.
- **What changed compared with v0.5.0:** market analyses gained marks (items to come back to or to build), a panel that filters the result, and a
  market view of each item with the sell depth kept for every price; a project can be started from an analysis's marked items; invented items are
  costed in plans and projects, with a research facility and a decryptor choice; facilities are described by activity (solar system, cost indices,
  rigs, services and taxes, and a structure chosen from the SDE); the last price per run of a blueprint copy is kept after its contracts are gone;
  every message can be closed with an x; the project page keeps its typed fields and asks before costing with unsaved changes. A tech-level filter on
  an analysis no longer fails for an item the SDE gives no tech level (#115). **13 migrations** (49 in all, was 36); `V20261203_0322` moves each
  facility's cost index and tax into per-activity tables. No new ESI scope. Pull requests #100, #102, #108 and #110 to #115.
- **Reviews of the range** (`main` to `development`): the `privacy-review` skill asked for two additions to the statement, the items a user marks and
  the facility details, made in #115 (Last updated 2026-12-06). A security review found nothing. A code review gave eight leads, of which one was
  reproduced and fixed in #115; the others were not reproduced. One of them, that the migration `V20261206_2040` would fail on a quoted costing
  carrying the old warning, cannot apply to prod: `invention_estimated` never existed on `main`.
- **Snapshot and rehearsal:** snapshot `pre-v0-6-0`, taken 2026-12-07 02:29 UTC (tagged `delete-by-2026-12-13`), about 18 minutes before the deploy. Rehearsal on a copy of prod as expected (section 4).
- **Host files:** none changed (`compose.yaml`, `Caddyfile` and the realm are as in v0.5.0).
- **Deploy:** section 5 at about 02:47 UTC on 2026-12-07 (21:47 US Eastern on the 6th).
- **Checked after the deploy:** all of section 6, reported verified by the developer.
- **Support roles:** `support-roles.sql` was run after the deploy, as the master user, which adds the `bpc_price_last` grant. A first try through
  `prodsql` as `support_rw` stopped at its first `ALTER ROLE` with `must have admin option on role "rds_iam"` and changed nothing: the script alters
  the roles, which a support role may not do. "Common commands" now says so, and "Support database setup" has the exact command (pull request #116).
- **Tag:** `v0.6.0` on `2aa2535`, pushed. The first local tag had its first letter missing and the Keycloak digest replaced by text; it was deleted
  before any push and made again.
- **Release to main:** pull request #117 (`development` to `main`, merge commit `a2c3539`) and #118 (back, merge commit `4870365`); the trees are
  identical.
- **Snapshot `pre-v0-6-0`** is deleted, as the developer reported once the release was accepted. Nothing is left to do for this release.

## 2026-12-23: release v0.7.0 (build 53a997a)

- **What was built:** commit `53a997a`, the merge of pull request #141, the tip of `development`. `./mvnw clean verify` passed on it (section 2,
  step 1). Tag `0.7.0-53a997a`:
  - App: `$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com/eveassist-app:0.7.0-53a997a`, digest
    `sha256:12dff9fe5cc39c408f8f5223aaf80b89324bed91ec6459ed831a9c43f2779a35`.
  - Keycloak: **unchanged**, still `0.2.0-3ec2628` (digest `sha256:c20bd8558f0a46b7ab3eb0dc86b087676e50420b274dd6d776be8e722f77002e`). Its three
    files did not change since `3ec2628`.
- **What changed compared with v0.6.0:** attack alerts to Slack for customs offices, structures and starbases; a page with an assembled ship's
  fitting and cargo; an assembled or packaged filter in the inventory; a quantity of 0 leaves an item out of a project started from an analysis;
  holder colours are kept; sign-in lasts 30 days from the last visit; Asset Safety Wraps no longer make a corporation's container names fail, and
  spare subsystems are no longer shown as fitted. **4 migrations** (53 in all, was 49). One new ESI scope,
  `esi-characters.read_notifications.v1`. Pull requests #116, #119, #120, #127, #129, #131, #132, #133, #140 and #141.
- **Reviews of the range:** the `privacy-review` skill asked for wording on stopped alert rules and test messages, and found that the session
  cookie was not renewed, so a sign-in would have ended 30 days after it began. All three were fixed in #141 (Last updated 2026-12-22). Code review
  leads on #132 that were neither addressed nor reproduced are listed in #140.
- **Sessions from before the deploy** are expected to keep their 30-minute timeout until the next sign-in. Not tested across an upgrade.
- **Snapshot and rehearsal:** TO FILL: snapshot id (the runbook's name would be `pre-v0-7-0`), when it was taken, its `delete-by` tag, and the
  result of the rehearsal.
- **Host files:** `compose.yaml` changed (four optional `WATCH_GROUP_*` variables and a read-only `watch-templates` mount). `Caddyfile` and the
  realm are as in v0.6.0. TO FILL: that the new `compose.yaml` was copied to the instance, and whether a group template was set up.
- **Deploy:** 02:00 UTC
- **Checked after the deploy:** All checks pass
- **Surprises:** none.
- **Tag:** `v0.7.0` on `53a997a`, pushed.
- **Release to main:** pull request #142 (`development` to `main`, merge commit `c689cd5`) and #143 (back, merge commit `a9b588e`).
- **Snapshot:** deleted all before  0.7.0
