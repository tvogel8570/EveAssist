# Common Commands

A permanent list of commands used often when working with EveAssist. No secrets here. Add a command when you find yourself
looking it up twice, and say where to run it (*development computer* or *EC2 computer*).

The terms in italics, *development computer* and *EC2 computer*, are defined in [Deploying an update](update-deployment.md#terminology), with the other
terms of that runbook (*prod stack*, *snapshot*, *rehearsal database*).

## Values

The repository is public, so the identifiers of EveAssist's AWS setup (account id, instance id, RDS endpoint, security groups and so on) are
not in it. The commands in the runbooks name them as variables, for example `$EVEASSIST_INSTANCE_ID`, and the values are in
`Infrastructure/prod/ops.env`, which git ignores. Create it once on each computer from `Infrastructure/prod/template_ops.env`: the template
gives the AWS command that looks up each value (the commands need a signed-in admin profile), or copy the file from another computer.
No secret belongs in it. Load it before running a command that uses a variable:

```bash
set -a; . ~/git/EveAssist/Infrastructure/prod/ops.env; set +a
```

**The AWS profile.** Every `aws` command in the runbooks that runs on the development computer names the profile explicitly
(`--profile EveAssist-admin`), and `aws sso login --profile EveAssist-admin --use-device-code` signs it in. Signing in to one profile does not sign in the
default profile, and a command without `--profile` would use the default. Do not export `AWS_PROFILE` in your shell: it would redirect all
your other AWS work too. Scripts that run on the *EC2 computer* (`start.sh`, `load-secrets.sh`, `rehearse-app.sh`, `db-setup.sh`) use the
instance role and name no profile.

The *EC2 computer* is in `us-west-2`. Where a value is needed on the *EC2 computer* itself (for example `RDS_HOST` in its `prod.env`), it has its
own copy of the file that needs it; the instance role is deliberately not allowed to look things up.

## AWS

Run on the *development computer*.

Sign in again when the SSO session has expired (`Token has expired and refresh failed`):

```bash
aws sso login --profile EveAssist-admin --use-device-code
```

Open a shell on the prod *EC2 computer* (Session Manager) with the function `prod`:

```bash
prod            # in the home directory
prod stack      # in the stack's directory, /opt/eveassist/Infrastructure/prod
```

The prompt changes to `ssm-user@ip-...`; if it still shows the *development computer*'s user, the session did not start.

Define it once in `~/.bashrc` on each *development computer* (the profile, region and target are client-side, so nothing is set on the
*EC2 computer*), and open a new terminal or run `source ~/.bashrc`. A function is better than exporting `AWS_PROFILE`, which would redirect
all your other AWS work too:

```bash
prod() {
  # the instance id comes from ops.env (see "Values"); loaded here so that the function works in any shell
  local ops=~/git/EveAssist/Infrastructure/prod/ops.env
  [ -r "$ops" ] || { echo "Missing $ops: create it from template_ops.env" >&2; return 1; }
  local profile=EveAssist-admin region=us-west-2 target start
  target=$(. "$ops" >/dev/null 2>&1; echo "$EVEASSIST_INSTANCE_ID")
  [ -n "$target" ] || { echo "EVEASSIST_INSTANCE_ID is empty in $ops" >&2; return 1; }
  case "${1:-home}" in
    home)  start='cd ~ && exec bash -l' ;;
    stack) start='cd /opt/eveassist/Infrastructure/prod && exec bash -l' ;;
    *)     echo "usage: prod [home|stack]" >&2; return 2 ;;
  esac
  # A dropped new connection (this WSL machine drops about 1 in 25) would otherwise hang for the CLI's default 60 s: give up after 5 s and retry.
  local retry=(--cli-connect-timeout 5)
  export AWS_MAX_ATTEMPTS=5
  # An expired or missing SSO session makes this call fail; sign in again, then carry on.
  if ! aws "${retry[@]}" sts get-caller-identity --profile "$profile" >/dev/null 2>&1; then
    echo "The AWS session for $profile is missing or expired. Signing in..."
    aws sso login --profile "$profile" --use-device-code || return
  fi
  aws "${retry[@]}" ssm start-session --profile "$profile" --region "$region" --target "$target" \
    --document-name AWS-StartInteractiveCommand --parameters "command=[\"$start\"]"
}
```

The retry settings only cover the API calls (the sign-in check and starting the session), not the websocket that the Session Manager plugin
opens afterwards: if a session hangs at "Starting session", press Ctrl+C and run `prod` again. (If the sign-in check fails because the network
dropped a connection and not because the session expired, it signs you in again, which is harmless.)

The `cd` runs first and `exec` then replaces the starting `sh` with bash, so `exit` ends the session at once.  `sudo` is still needed for Docker commands.

The sign-in is AWS IAM Identity Center's, so there is no password prompt in the terminal. `--use-device-code` prints a web address and
a short code. Open the address in any browser (it works from WSL, where opening a browser automatically often does not), sign in there,
enter the code if asked, and the command carries on by itself.

Without its `--document-name` part, a session starts in plain `sh`, where a multi-line paste goes wrong. Run `bash` first then.
(An account-wide alternative is a Session Manager preferences document, `SSM-SessionManagerRunShell`, with `shellProfile.linux` set to
`exec /bin/bash`. It affects every session in the account and region, and is also where session logging is configured.)

### Run a SQL script on the prod database

`prodsql` runs a script file with `psql` through the support tunnel, as a **support role** ([Support access](support-access.md): what the
roles can and cannot do). It logs in with a 15 minute IAM token that it makes itself and does not store. There is no `prodsql` for the
master or owner user: a schema or data change that the support roles cannot make goes through a migration. The one exception is
`Infrastructure/prod/support-roles.sql`, which alters the support roles themselves: run through `prodsql` it stops at its first `ALTER ROLE` with
`must have admin option on role "rds_iam"`, and changes nothing. Run it as the master user, as step 3 of
[Support database setup](support-database-setup.md) describes.

It needs the tunnel, so first run `dbtunnel` in another terminal ("Daily use" in Support access) and leave it running.

```bash
prodsql query.sql                  # as support_ro: reads only, whatever the script says
prodsql fix.sql support_rw         # asks before it runs
```

A script run as `support_rw` writes only if it says so itself, and only to the fix-up tables. Wrap it like this, and run it with
`ROLLBACK` first to see the row counts:

```sql
BEGIN;
SET TRANSACTION READ WRITE;
DELETE FROM esi_cache WHERE cache_key = 'does-not-exist';
ROLLBACK;  -- COMMIT once the counts are what you expect
```

A table that is not on the support roles' allowlist (`Infrastructure/prod/support-roles.sql`) fails with `permission denied for table <name>`,
as `support_ro` and as `support_rw`, and the script stops there. That is the roles working as intended: the facilities, projects, quotes,
project defaults and market analyses are deliberately unreadable to support. Do not ask for a grant to run a check. Work out from the code or
the git history whether the check is needed, or put what it checks into a migration.

The output can hold real users' data. Look at it only to find and fix a problem (the privacy statement says so), and do not paste it into
an issue or a pull request.

Define it once in `~/.bashrc` on the *development computer* (it needs `psql`, `ops.env` and the RDS certificate bundle that Support
access names):

```bash
prodsql() (
  # a subshell, so that nothing it sets stays in your terminal
  script=${1:-} user=${2:-support_ro} profile=EveAssist-admin region=us-west-2 port=${EVEASSIST_TUNNEL_PORT:-15432}
  ops=~/git/EveAssist/Infrastructure/prod/ops.env bundle=~/.aws/rds-global-bundle.pem
  case "$user" in
    support_ro|support_rw) ;;
    *) script= ;;
  esac
  [ -n "$script" ] || { echo "usage: prodsql <script.sql> [support_ro|support_rw]" >&2; exit 2; }
  [ -r "$script" ] || { echo "prodsql: cannot read $script" >&2; exit 2; }
  [ -r "$ops" ] || { echo "prodsql: missing $ops: create it from template_ops.env" >&2; exit 1; }
  [ -r "$bundle" ] || { echo "prodsql: missing the RDS certificate bundle $bundle" >&2; exit 1; }
  host=$(. "$ops" >/dev/null 2>&1; echo "$EVEASSIST_RDS_HOST")
  [ -n "$host" ] || { echo "prodsql: EVEASSIST_RDS_HOST is empty in $ops" >&2; exit 1; }
  # with a time limit: under WSL's mirrored networking a connection to a port nothing listens on hangs instead of being refused
  timeout 3 bash -c "exec 3<>/dev/tcp/127.0.0.1/$port" 2>/dev/null || { echo "prodsql: nothing listens on 127.0.0.1:$port: run dbtunnel first" >&2; exit 1; }
  if [ "$user" = support_rw ]; then
    read -r -p "Run $script on the PROD database as support_rw? Type yes: " answer
    [ "$answer" = yes ] || { echo "prodsql: not run" >&2; exit 1; }
  fi
  token=$(AWS_MAX_ATTEMPTS=5 aws --cli-connect-timeout 5 rds generate-db-auth-token --hostname "$host" --port 5432 \
    --region "$region" --username "$user" --profile "$profile") && [ -n "$token" ] \
    || { echo "prodsql: no token: aws sso login --profile $profile --use-device-code" >&2; exit 1; }
  # -X: your ~/.psqlrc is not read. The first error ends the script, and the exit status says so.
  # verify-full with the database's own name: the connection goes to the tunnel (hostaddr), and nothing is sent unless the server
  # there proves to be this database. Something else on the port, such as another tunnel, is refused.
  PGPASSWORD=$token psql -X -v ON_ERROR_STOP=1 -P pager=off \
    "host=$host hostaddr=127.0.0.1 port=$port dbname=eveassist user=$user sslmode=verify-full sslrootcert=$bundle" -f "$script"
)
```

### Follow the prod logs

`prodlogs` follows the production logs in CloudWatch as lines arrive, until Ctrl+C. It only reads.

```bash
prodlogs                       # the app, from 10 minutes ago
prodlogs app 2h '"ERROR"'      # the app's ERROR lines of the last 2 hours, and new ones
prodlogs app 1d '"Market history loading"'
prodlogs keycloak              # the sign-in service
prodlogs proxy 30m             # the web server: its access log and errors
prodlogs all                   # app and sign-in service together, each line naming its container
```

The second argument is how far back to start (`30s`, `10m`, `2h`, `1d`), the third a
[CloudWatch filter pattern](https://docs.aws.amazon.com/AmazonCloudWatch/latest/logs/FilterAndPatternSyntax.html): put a phrase in double
quotes inside single quotes. The app's and the sign-in service's lines are kept 30 days, the web server's 14.

The lines can hold account and character ids, and the web server's hold visitors' addresses. As the privacy statement says, look at the app's
and the sign-in service's lines only to find and fix a problem, and at the web server's only to notice and stop attacks. Do not paste any
of them into an issue or a pull request.

Define it once in `~/.bashrc` on the *development computer*:

```bash
prodlogs() (
  # a subshell, so that nothing it sets stays in your terminal
  what=${1:-app} since=${2:-10m} filter=${3:-} profile=EveAssist-admin region=us-west-2 group=/eveassist/prod
  more=(--format short)
  case "$what" in
    app)      more+=(--log-stream-names eveassist-app-1) ;;
    keycloak) more+=(--log-stream-names eveassist-keycloak-1) ;;
    proxy)    group=/eveassist/prod/proxy ;;
    all)      more=(--format detailed) ;;
    *)        echo "usage: prodlogs [app|keycloak|proxy|all] [since, such as 10m or 2h] [filter pattern]" >&2; exit 2 ;;
  esac
  [ -z "$filter" ] || more+=(--filter-pattern "$filter")
  export AWS_MAX_ATTEMPTS=5
  if ! aws --cli-connect-timeout 5 sts get-caller-identity --profile "$profile" >/dev/null 2>&1; then
    echo "The AWS session for $profile is missing or expired. Signing in..."
    aws sso login --profile "$profile" --use-device-code || exit 1
  fi
  aws --cli-connect-timeout 5 logs tail "$group" --follow --since "$since" "${more[@]}" --profile "$profile" --region "$region"
)
```

If it stops with a connection error, run it again.

### Container images in ECR

Run these on the *development computer*, signed in with `aws sso login --profile EveAssist-admin --use-device-code`.

List the repository names (the image names), and then the tags of every repository with the newest push last. A pushed tag is immutable, so check the
name before you push, and before you read a digest back:

```bash
aws ecr describe-repositories --profile EveAssist-admin --query 'repositories[].repositoryName' --output text

for repo in $(aws ecr describe-repositories --profile EveAssist-admin --query 'repositories[].repositoryName' --output text); do
  echo "== $repo"
  aws ecr describe-images --profile EveAssist-admin --repository-name "$repo" \
    --query 'sort_by(imageDetails[?imageTags!=`null`],&imagePushedAt)[].[imageTags[0],imageDigest,imagePushedAt]' --output text
done
```

Today the repositories are `eveassist-app` and `eveassist-keycloak`, directly under the registry host
`$EVEASSIST_ACCOUNT_ID.dkr.ecr.us-west-2.amazonaws.com`.

### RDS snapshots

Run these on the *development computer*, signed in with `aws sso login --profile EveAssist-admin --use-device-code`.

List the manual snapshots (the ones that never expire) with their status, creation time and the delete-by date from their `purpose` tag:

```bash
aws rds describe-db-snapshots --profile EveAssist-admin --no-cli-pager --snapshot-type manual \
  --query 'DBSnapshots[].[DBSnapshotIdentifier,Status,SnapshotCreateTime,TagList[?Key==`purpose`]|[0].Value]' --output text
```

Delete one. Name it in the first line (edit the name there; do not paste `<...>`, the shell would read it as a redirect), check that it is the
one you mean, then delete it. A deleted snapshot cannot be brought back, and nothing else holds that copy of the data:

```bash
SNAPSHOT=pre-vX-Y-Z
aws rds describe-db-snapshots --profile EveAssist-admin --no-cli-pager --db-snapshot-identifier "$SNAPSHOT" \
  --query 'DBSnapshots[].[DBSnapshotIdentifier,Status,SnapshotCreateTime]' --output text
aws rds delete-db-snapshot --profile EveAssist-admin --no-cli-pager --db-snapshot-identifier "$SNAPSHOT" \
  --query 'DBSnapshot.[DBSnapshotIdentifier,Status]' --output text
```

Automated snapshots (the 7 days of daily backups) are not listed by the first command and cannot be deleted this way; they expire by themselves.

## Alarms

Run on the *development computer*. The alarms are in `us-west-2`, except the site-down alarm, which is in `us-east-1` (Route 53 health metrics exist
only there). Stopping an alarm's actions silences its emails and its OK emails; the alarm still changes state, so its history keeps the
episode. Always switch them back on.

Planned restarts of the stack (`docker compose down` and `start.sh`, a switch to another database) make Caddy log a few "could not reach the
app" errors while the app and Keycloak start, which raises `eveassist-prod-upstream-unreachable` (5 or more in 5 minutes). Silence it for
the restart:

```bash
aws cloudwatch disable-alarm-actions --profile EveAssist-admin --region us-west-2 --alarm-names eveassist-prod-upstream-unreachable
```

If the restart can take a couple of minutes or more, also silence the site-down alarm (a Route 53 health check of `/privacy`, which fails
while the app is down):

```bash
aws cloudwatch disable-alarm-actions --profile EveAssist-admin --region us-east-1 --alarm-names eveassist-prod-site-down
```

Switch them back on when the stack is healthy again:

```bash
aws cloudwatch enable-alarm-actions --profile EveAssist-admin --region us-west-2 --alarm-names eveassist-prod-upstream-unreachable
aws cloudwatch enable-alarm-actions --profile EveAssist-admin --region us-east-1 --alarm-names eveassist-prod-site-down
```

Check that nothing was left silenced (prints the names of alarms whose actions are off; no output means all are on):

```bash
for r in us-west-2 us-east-1; do aws cloudwatch describe-alarms --profile EveAssist-admin --region $r --query 'MetricAlarms[?ActionsEnabled==`false`].AlarmName' --output text; done
```

The other alarms (`eveassist-prod-errors`, `-esi-failures`, `-esi-rate-limited`, `-esi-server-errors`, `-instance-status`, `-cpu-credits`, `-backup-failed`, and the billing alarm in `us-east-1`) are left
on: a real ERROR during a restart is worth an email.

## On the *EC2 computer*

Run inside the SSM shell. In bash a block of several commands pastes correctly (tested 2026-11-12). Plain `sh` does not handle a
multi-line paste, so if the session did not start in bash, type `bash` first. Commands whose output you must check before the next
step are still run as separate blocks.

The stack's directory (read from the running Caddy container; it is `/opt/eveassist/Infrastructure/prod`):

```bash
D=$(sudo docker inspect eveassist-caddy-1 --format '{{index .Config.Labels "com.docker.compose.project.working_dir"}}'); echo "$D"; cd "$D"
```

`docker logs` does not work for these containers: Docker keeps no local copy of their logs (see `compose.yaml`). Read them with `prodlogs`
("Follow the prod logs" above), which needs no session on the instance.

What is running, with the image each container runs (the digest, so you can compare it with the one you deployed) and how long it has been up.
Do not use `docker compose ps` for this: in the stack's directory Compose reads `compose.yaml` and stops with "required variable ... is missing a
value" (for example `AWS_DEFAULT_REGION`), because `start.sh` is what exports them. `docker ps` does not read `compose.yaml`:

```bash
sudo docker ps --format 'table {{.Names}}\t{{.Image}}\t{{.Status}}'
```

Remove the stack's containers and network, keeping the volumes (certificates). Run it from a directory with no Compose file: inside
the stack's directory Compose reads `compose.yaml` and refuses to run without every secret, and `sudo` does not pass your exported
variables. Never add `-v` (it deletes the certificates, and Let's Encrypt limits how many it issues):

```bash
cd ~ && sudo docker compose -p eveassist down
```

Start the stack again (loads the secrets from Secrets Manager, logs in to ECR, then `docker compose up -d`):

```bash
cd /opt/eveassist/Infrastructure/prod && sudo ./start.sh
```

Editor on the *EC2 computer*: `nano` (preinstalled; `Ctrl+O` saves, `Ctrl+X` quits). Prefer writing a file from the repository and checking it
with `diff` over editing by hand on the host; use an editor there only to read a file or for a one-line emergency fix.
