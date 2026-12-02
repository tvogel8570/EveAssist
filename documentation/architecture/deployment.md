# Deployment and Operations

Status: draft, interview in progress.

Covers [Non-functional requirements](../requirements/non-functional.md).

## Dev

- `Infrastructure/compose.yaml` runs Postgres and Keycloak, as today. The app runs from the IDE or with `./mvnw`
  against them.
- Secrets come from the untracked files described in `CLAUDE.md`. The token data key in dev is a value in
  `env.properties`.

## Prod in AWS

```mermaid
flowchart LR
    user[Browser] -- HTTPS --> caddy
    subgraph ec2[EC2 instance, Docker Compose]
        caddy[Caddy<br/>TLS]
        app[EveAssist app]
        kc[Keycloak]
    end
    rds[(RDS Postgres<br/>eveassist, keycloak)]
    caddy --> app
    caddy --> kc
    app --> rds
    kc --> rds
    app --> kms[KMS]
    ec2 --> sm[Secrets Manager]
    ec2 --> cw[CloudWatch Logs<br/>and alarms]
    rds --> bk[AWS Backup]
```

- One small EC2 instance runs the app and Keycloak with Docker Compose, the same shape as dev. The instance size is
  chosen so that both fit with room to spare (Keycloak needs about 1 GB).
- Postgres is RDS, single-AZ, holding the `eveassist` and `keycloak` databases.
- TLS ends at Caddy on the instance, with certificates from Let's Encrypt. That avoids the monthly cost of a load
  balancer until a second instance is needed.
- GitHub Actions builds and tests each push, builds the image and pushes it to Amazon ECR. A deploy pulls the image on
  the instance and restarts the stack. Downtime during a deploy is acceptable.
- ECR was chosen over GitHub's registry because the instance pulls with its IAM role, so no registry credential is kept
  on it. A lifecycle rule keeps the last few images, which costs about $0.10 a month.
- Prod runs at `eveassist.net`. The EVE application callback URLs and the Keycloak redirect URIs use it.
- Before a feature that adds or changes ESI calls is deployed, the simultaneous-call limit is checked and tuned, as
  [ESI access](esi.md#background-fetches) describes.

Why this shape: it is cheap for a free tool (roughly $30–45 a month), it matches dev, and RDS takes on the backups and
restores that the requirements ask for.

Status: **agreed**.

## Backups

- RDS automated backups keep seven daily snapshots, with point-in-time recovery in between.
- An AWS Backup plan takes a weekly snapshot and keeps four.
- A restore is tested by restoring a snapshot to a new RDS instance, starting the app against it and checking that it
  signs in and shows data. The steps are written down. The test runs every six months, and again after any change to
  the backup set-up.

## Secrets

- In prod, secrets (database passwords, the Keycloak client secret, the EVE application secrets, the wrapped token data
  key) come from AWS Secrets Manager when the containers start. None are in the images or in git.
- The KMS key that wraps the token data key may be used only by the instance's IAM role.

## Scaling later

The app is nearly ready for a second instance: sessions are in Postgres, token refreshes are guarded by a per-character
advisory lock, alerts can pass between instances with `LISTEN`/`NOTIFY`, and fetch state is in the database. Background tasks are kept to one run at a time by in-memory
flags, which cover one instance, so a second instance first needs each task to claim its work in the database (see
[Background tasks](code-structure.md#background-tasks)). At that point a load balancer replaces Caddy and the app may move to ECS. Keycloak can stay on one instance for a while.

## Monitoring

- Container logs go to CloudWatch Logs through Docker's `awslogs` driver, and Docker keeps no local copy, so that the log groups' retention
  is the only one. Logging never writes tokens or secrets: the
  token classes have no readable `toString`, and request logging leaves out `Authorization` headers and token bodies.
- Caddy writes an access log (time, client address, method, host, path, status, size, duration and User-Agent; no other
  headers, no OAuth codes) to its own group `/eveassist/prod/proxy`, kept 14 days, used only to find and stop attacks. The
  privacy policy describes it, so the two change together.
- The lines of background work carry the task's name and a random run id. Ids for requests and the other attributes are
  proposed; see [Log context and correlation](logging.md).
- The app exposes Spring Boot Actuator health. Keycloak exposes its own health endpoint. Both are checked by the
  Compose health checks and by a CloudWatch alarm.
- CloudWatch metric filters count ERROR log lines and three kinds of ESI trouble, and alarms email the operator:
  - rate limiting (420 and 429): one in 5 minutes (the developer, 2026-12-01);
  - server errors (5xx): 10 in 15 minutes (the developer, 2026-12-01);
  - `WARN` lines with "failed": 5 in 15 minutes. One is written for each ESI fetch that is given up on (see
    [ESI failure warnings](logging.md#esi-failure-warnings)), and for a fetch or a store that throws.

  The app warns once for each 420, 429 or 5xx answer, with the route's path and no ids. A call ESI never answers is in
  neither of the first two counts.
- An alarm emails the operator when an AWS Backup job fails.

## Open questions

None at present.
