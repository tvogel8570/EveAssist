# Support access to a production RDS PostgreSQL database, without sharing the master password

How to let support engineers look at production data (and, when truly needed, fix a small thing) in a private AWS RDS for PostgreSQL database
with a database tool such as IntelliJ's Database tool window, `psql` or DBeaver, **without anyone holding the `postgres` / master user password**
and without opening the database to the internet.

This was built, tested on a throwaway copy of a production database, and then applied to production, on RDS for PostgreSQL 18 reached through an
EC2 instance. Every step below has been run in this order, and the mistakes made on the way are written down as warnings. It is written to be
followed by an engineer or by Claude working for one. Replace the `<PLACEHOLDERS>` (table in "Values"); keep the real values in a file your
version control ignores, never in this document or in a public repository.

## How it works

| Piece | What it does |
|---|---|
| **Tunnel document** | A custom AWS Systems Manager (SSM) *Session* document with the database host and port written into it. A caller can choose only their local port, so the document cannot forward anywhere else, unlike the standard port-forwarding document, which accepts any host. |
| **IAM role (or permission set)** | May start a session on the one instance with that one document, end its own sessions, and `rds-db:connect` as the two support database users. Nothing else: no console, no Secrets Manager, no RDS changes. |
| **IAM database authentication** | The database users have **no password**. A person logs in with a 15 minute token made from their AWS identity (`aws rds generate-db-auth-token`). Stop the role, and the access stops. |
| **`support_ro`** | Reads an allowlist of tables. Cannot write, whatever the session asks for. |
| **`support_rw`** | Reads the same tables, and may write only a short list of tables that a fix-up needs. Its transactions are read-only until the session says `SET TRANSACTION READ WRITE`, a deliberate step. |
| **The allowlist** | A table is readable only if it is named in the script. Secrets (tokens, password hashes) and anything that works as a login (session ids) are left out on purpose. A new table stays invisible until someone decides. |

The access path is: engineer's machine, then an SSM port-forward through an instance that can already reach the database, then the database
with a token. The database stays private, and no network rule changes: the instance already reaches the database.

`default_transaction_read_only = on` is a guard against slips, not the security boundary: a client can switch it off with
`SET TRANSACTION READ WRITE`. **The boundary is the grants.** `support_ro` has no write grants at all, and `support_rw` has write grants on a few
named tables only. Test that (see "Checks").

## Decisions to make first

Settle these with the application's owners before running anything. Write the answers into your copy of this document.

1. **Which tables may support read?** Go through every table. Default to *not readable*. Names, ids and counts are usually fine. Refresh or access
   tokens, API keys, password hashes, one-time codes, session ids, and anything that lets the reader act as a user are not. A session table is a
   list of login cookies: exclude it.
2. **What may support change, if anything?** The usual answer is "delete or correct cached or derived data that the application rebuilds", for
   example a cache table, a "last fetched" table, rows from an external API. Never accounts, orders, payments or anything that is the only copy.
   If the answer is "nothing", skip `support_rw` entirely.
3. **Who is support?** One shared pair of database users is enough, and the audit trail comes from AWS (below). If you need each engineer's own
   database user, make one pair per engineer and put the person in the user name; the policy's `rds-db:connect` resource then lists each.
4. **Tell the users.** If the product has a privacy policy, it must say that the operator can read account data for support, what is out of reach
   (tokens, sessions), and what the access can change. Do this before, not after, giving anyone access. Be accurate about the audit trail: the start
   of each SSM session is recorded in AWS CloudTrail, but the individual SQL statements are **not** logged by any of this. State that an AWS
   administrator can technically reach more than the support login can; the support login exists so that routine looking does not need that.
5. **How do engineers sign in to AWS?** A permission set in IAM Identity Center (recommended for several people) or an IAM role that an
   administrator role can assume (what the steps below build; fine for one or two people). Both use the same permission policy.

## Values

Use a git-ignored file such as `ops.env` and load it with `set -a; . ./ops.env; set +a`.

| Placeholder | Meaning | How to look it up |
|---|---|---|
| `<APP>` | Short application name, used in resource names | your choice |
| `<REGION>` | AWS region of the database, for example `us-west-2` | |
| `<ACCOUNT_ID>` | 12 digit AWS account id | `aws sts get-caller-identity --profile EveAssist-admin --query Account --output text` |
| `<INSTANCE_ID>` | EC2 instance that has the SSM agent and can reach the database | `aws ec2 describe-instances --profile EveAssist-admin ...` |
| `<RDS_INSTANCE>` | RDS instance identifier | |
| `<RDS_HOST>` | The database endpoint | `aws rds describe-db-instances --profile EveAssist-admin --db-instance-identifier <RDS_INSTANCE> --query 'DBInstances[0].Endpoint.Address' --output text` |
| `<DBI_RESOURCE_ID>` | The instance's resource id (`db-` and capitals), **not** its name; the policy needs it | `... --query 'DBInstances[0].DbiResourceId' --output text` |
| `<MASTER_SECRET_ARN>` | The RDS-managed master secret, if the instance uses one | `... --query 'DBInstances[0].MasterUserSecret.SecretArn' --output text` |
| `<DB_NAME>` | The application's database | |
| `<OWNER_ROLE>` | The role that owns the application's tables (and `<OWNER_ROLE_2>` for any second schema owner) | `\dt+` in psql, or `select distinct tableowner from pg_tables where schemaname = 'public'` |
| `<ADMIN_PROFILE>` | Your AWS CLI profile with administrator rights, used only for setup | |
| `<TRUSTED_PRINCIPAL_ARN>` | Who may assume the support role: the administrator role's ARN, for the one-role variant | `aws iam list-roles --profile EveAssist-admin --path-prefix /aws-reserved/sso.amazonaws.com/` |

Prerequisites: the instance runs the SSM agent with the managed policy `AmazonSSMManagedInstanceCore`, its security group may reach the database on
5432 (it does if the application runs there), the AWS CLI v2 and the `session-manager-plugin` are installed where the tunnel will run, `psql`,
`jq` and `envsubst` are available, and the RDS CA bundle is downloaded (`curl -o ~/.aws/rds-global-bundle.pem https://truststore.pki.rds.amazonaws.com/global/global-bundle.pem`).

## Rules for whoever runs this (including Claude)

- **Never print, log, write to a file or paste the master password.** Read it inside one subshell, pass it to `psql` through `PGPASSWORD`, and
  `unset` it. Check that a secret is set with `[ -n "$pw" ]`, never by echoing it. If you are an AI assistant and your tool refuses to read it,
  stop and let the human run that single step; do not look for a way around the refusal.
- Take a snapshot before changing anything, and rehearse on a restored copy first (see "Rehearse on a copy").
- Do one step at a time and check its result before the next. Stop at the first result that is not what the step says to expect.
- Production changes need the human's go-ahead each time. IAM authentication, the new roles and the policy are all additive, but they are still
  changes to production.
- Keep identifiers (account id, instance id, endpoints, resource ids) out of anything shared or public.

## Rehearse on a copy

Do the whole setup first on a restored copy, then repeat on production. A copy costs a little for a few hours.

```bash
aws rds create-db-snapshot --profile EveAssist-admin --no-cli-pager --db-instance-identifier <RDS_INSTANCE> --db-snapshot-identifier pre-support-rehearsal   # names cannot contain dots
aws rds wait db-snapshot-available --db-instance-identifier <RDS_INSTANCE> --db-snapshot-identifier pre-support-rehearsal --profile EveAssist-admin
aws rds restore-db-instance-from-db-snapshot --profile EveAssist-admin --no-cli-pager --db-instance-identifier <RDS_INSTANCE>-support-copy --db-snapshot-identifier pre-support-rehearsal \
  --db-subnet-group-name <SUBNET_GROUP> --vpc-security-group-ids <SECURITY_GROUP> --no-publicly-accessible --no-multi-az \
  --enable-iam-database-authentication --no-copy-tags-to-snapshot --backup-retention-period 0
aws rds wait db-instance-available --db-instance-identifier <RDS_INSTANCE>-support-copy --profile EveAssist-admin
```

Use the production subnet group and security group, keep it private, and give it no deletion protection. The copy has the production master
password and the same data: treat it as production while it exists. Tunnel to it with the *standard* document
(`AWS-StartPortForwardingSessionToRemoteHost`, with `host=<copy endpoint>,portNumber=5432,localPortNumber=<port>`), because your custom document
is fixed to the production host. When finished, delete both and check nothing is left:

```bash
aws rds delete-db-instance --profile EveAssist-admin --no-cli-pager --db-instance-identifier <RDS_INSTANCE>-support-copy --skip-final-snapshot --delete-automated-backups
aws rds delete-db-snapshot --profile EveAssist-admin --no-cli-pager --db-snapshot-identifier pre-support-rehearsal
aws rds describe-db-instances --profile EveAssist-admin --query 'DBInstances[].DBInstanceIdentifier' --output text          # only the real instance
aws rds describe-db-snapshots --profile EveAssist-admin --snapshot-type manual --query 'DBSnapshots[].DBSnapshotIdentifier' --output text
aws rds describe-db-instance-automated-backups --profile EveAssist-admin --query 'DBInstanceAutomatedBackups[].DBInstanceIdentifier' --output text
```

## Step 1. The AWS pieces (no database change yet)

### 1a. The tunnel document

`tunnel-document.json` (the host and port are fixed; only the local port is a parameter, and it must be a 4 or 5 digit number):

```json
{
  "schemaVersion": "1.0",
  "description": "Port forward to the <APP> database only. The host and port are fixed here, so a caller cannot forward anywhere else.",
  "sessionType": "Port",
  "parameters": {
    "localPortNumber": {
      "type": "String",
      "description": "Port on the caller's machine",
      "default": "15432",
      "allowedPattern": "^[1-9][0-9]{3,4}$"
    }
  },
  "properties": {
    "portNumber": "5432",
    "type": "LocalPortForwarding",
    "host": "<RDS_HOST>",
    "localPortNumber": "{{ localPortNumber }}"
  }
}
```

```bash
aws ssm create-document --profile <ADMIN_PROFILE> --region <REGION> --name <APP>-RdsTunnel --document-type Session --document-format JSON --content file://tunnel-document.json
```

Expect `Status: Active`. If the database is replaced (a restore, a new endpoint), update the document with `aws ssm update-document --profile EveAssist-admin ... --document-version '$LATEST'` and
`aws ssm update-document-default-version --profile EveAssist-admin`, or the tunnel points at the old host.

### 1b. The role and its permissions

`support-trust.json` for the one-role variant (an administrator role may assume it). With IAM Identity Center, create a **permission set** instead and
paste the permission policy below into it as an inline policy; no trust policy is needed.

```json
{
  "Version": "2012-10-17",
  "Statement": [
    { "Effect": "Allow", "Principal": { "AWS": "<TRUSTED_PRINCIPAL_ARN>" }, "Action": "sts:AssumeRole" }
  ]
}
```

`support-policy.json`:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "OpenTheDatabaseTunnelOnly",
      "Effect": "Allow",
      "Action": "ssm:StartSession",
      "Resource": [
        "arn:aws:ec2:<REGION>:<ACCOUNT_ID>:instance/<INSTANCE_ID>",
        "arn:aws:ssm:<REGION>:<ACCOUNT_ID>:document/<APP>-RdsTunnel"
      ]
    },
    {
      "Sid": "EndOwnTunnelSessions",
      "Effect": "Allow",
      "Action": [ "ssm:TerminateSession", "ssm:ResumeSession" ],
      "Resource": "arn:aws:ssm:<REGION>:<ACCOUNT_ID>:session/<SESSION_NAME_PREFIX>-*"
    },
    {
      "Sid": "LogInToTheDatabaseAsSupportUsers",
      "Effect": "Allow",
      "Action": "rds-db:connect",
      "Resource": [
        "arn:aws:rds-db:<REGION>:<ACCOUNT_ID>:dbuser:<DBI_RESOURCE_ID>/support_ro",
        "arn:aws:rds-db:<REGION>:<ACCOUNT_ID>:dbuser:<DBI_RESOURCE_ID>/support_rw"
      ]
    }
  ]
}
```

Notes on this policy:

- An SSM session id begins with the name of the caller (the IAM user name or the role session name), so `<SESSION_NAME_PREFIX>` must match how your
  engineers appear to AWS. **Test it** (a tunnel that cannot be ended by its own owner is the symptom: `AccessDenied` on `terminate-session`). The
  tunnel helper below ends its session this way, and without it a closed laptop lid leaves a session running until it times out. If you cannot make
  the pattern match, use `session/*` and accept that anyone with the role can end any session.
- To give `support_rw` only to some engineers, leave it out of the policy of the others. `support_ro` only: delete the `support_rw` line.
- The role cannot start a shell, use another document, or reach another instance. It has no read access to Secrets Manager.

```bash
aws iam create-role --profile <ADMIN_PROFILE> --role-name <APP>-support --assume-role-policy-document file://support-trust.json
aws iam put-role-policy --profile <ADMIN_PROFILE> --role-name <APP>-support --policy-name support --policy-document file://support-policy.json
```

**Check 1:** with the role's credentials (or with the admin profile, for the first test), `aws ssm describe-document --profile EveAssist-admin --name <APP>-RdsTunnel` shows `Active`,
and `aws iam get-role-policy --profile EveAssist-admin ...` returns the policy you wrote.

## Step 2. Snapshot, then turn IAM authentication on

```bash
aws rds create-db-snapshot --profile <ADMIN_PROFILE> --region <REGION> --db-instance-identifier <RDS_INSTANCE> --db-snapshot-identifier pre-support-roles
aws rds wait db-snapshot-available --profile <ADMIN_PROFILE> --region <REGION> --db-instance-identifier <RDS_INSTANCE> --db-snapshot-identifier pre-support-roles

aws rds modify-db-instance --profile <ADMIN_PROFILE> --region <REGION> --db-instance-identifier <RDS_INSTANCE> \
  --enable-iam-database-authentication --apply-immediately --query 'DBInstance.DBInstanceStatus' --output text
for i in $(seq 1 30); do
  r=$(aws rds describe-db-instances --profile <ADMIN_PROFILE> --region <REGION> --db-instance-identifier <RDS_INSTANCE> \
      --query 'DBInstances[0].[DBInstanceStatus,IAMDatabaseAuthenticationEnabled,length(to_string(PendingModifiedValues))]' --output text)
  echo "$r"; case "$r" in available*True*) echo "IAM authentication is on"; break;; esac; sleep 10
done
```

Expect `available True 2` (2 is the length of an empty `{}`) after a minute or two. The status passes through `configuring-iam-database-auth`. No restart and
no downtime was seen, and applications that use passwords are unaffected, but check your application's health afterwards.

> Do not add `PendingModifiedValues` to a `--query` with `--output text`: the CLI fails with `'str' object has no attribute 'items'`. The request
> has already been sent when that happens, so look at the state before sending it again.

**Check 2:** the last line says `available True 2`, and the application's health check still passes.

## Step 3. Create the database roles

Run the script below as the master user, **twice** (the second run proves it is safe to repeat; it is also how you update the allowlist later).
The database is private, so run it through a tunnel from your machine (see "Daily use" for the tunnel helper; with the support document the master
user can connect too, because only the AWS side restricts the tunnel) or from the instance.

Read the master password inside one subshell. This example uses an RDS-managed master secret:

```bash
(
export AWS_PROFILE=<ADMIN_PROFILE> AWS_REGION=<REGION>
export PGSSLMODE=verify-ca PGSSLROOTCERT=$HOME/.aws/rds-global-bundle.pem PGCONNECT_TIMEOUT=15
pw=$(aws secretsmanager get-secret-value --secret-id "<MASTER_SECRET_ARN>" --query SecretString --output text | jq -r .password)
[ -n "$pw" ] && [ "$pw" != null ] || { echo "No master password read: stop"; exit 1; }
MASTER_USER=<MASTER_USER_NAME>      # the master user name, from `describe-db-instances ... MasterUsername`
for run in 1 2; do
  PGPASSWORD="$pw" psql "host=127.0.0.1 port=15432 dbname=<DB_NAME> user=$MASTER_USER" -v ON_ERROR_STOP=1 -q -f support-roles.sql >/dev/null \
    && echo "run $run: ok" || echo "run $run: FAILED"
done
PGPASSWORD="$pw" psql "host=127.0.0.1 port=15432 dbname=<DB_NAME> user=$MASTER_USER" -At \
  -c "select rolname || ' login=' || rolcanlogin || ' super=' || rolsuper || ' iam=' || pg_has_role(rolname,'rds_iam','member') from pg_roles where rolname like 'support\_%' order by 1"
unset pw
)
```

**EveAssist: the exact command.** The values come from `Infrastructure/prod/ops.env` and the script is the file in the repository, not the sample below.
Run it on the *development computer*, from the repository root, after `dbtunnel` runs in another terminal and `aws sso login --profile EveAssist-admin
--use-device-code --no-browser` is current. It checks the tunnel's port first, connects with `verify-full` to the database's own name (so that
something else on the port is refused), runs the script twice, and ends with the role check of Check 3. `prodsql` cannot do this: it logs in as a
support role, which may not alter roles.

```bash
cd ~/git/EveAssist
(
set -a; . Infrastructure/prod/ops.env; set +a
export AWS_PROFILE=EveAssist-admin AWS_REGION=us-west-2
bundle=$HOME/.aws/rds-global-bundle.pem port=${EVEASSIST_TUNNEL_PORT:-15432}
timeout 3 bash -c "exec 3<>/dev/tcp/127.0.0.1/$port" 2>/dev/null || { echo "Nothing listens on 127.0.0.1:$port: run dbtunnel first"; exit 1; }
master=$(aws rds describe-db-instances --db-instance-identifier eveassist-prod --query 'DBInstances[0].MasterUsername' --output text)
pw=$(aws secretsmanager get-secret-value --secret-id "$EVEASSIST_RDS_MASTER_SECRET_ARN" --query SecretString --output text | jq -r .password)
[ -n "$master" ] && [ -n "$pw" ] && [ "$pw" != null ] || { echo "No master user or password read: stop"; exit 1; }
conn="host=$EVEASSIST_RDS_HOST hostaddr=127.0.0.1 port=$port dbname=eveassist user=$master sslmode=verify-full sslrootcert=$bundle"
for run in 1 2; do
  PGPASSWORD=$pw psql -X -v ON_ERROR_STOP=1 -q "$conn" -f Infrastructure/prod/support-roles.sql >/dev/null \
    && echo "run $run: ok" || { echo "run $run: FAILED"; exit 1; }
done
PGPASSWORD=$pw psql -X -At "$conn" \
  -c "select rolname || ' login=' || rolcanlogin || ' super=' || rolsuper || ' iam=' || pg_has_role(rolname,'rds_iam','member') from pg_roles where rolname like 'support\_%' order by 1"
unset pw
)
```

If the master user is not in Secrets Manager, ask its owner to run this single step, or to type the password into the prompt that `psql` shows; it
must still never go into a file, a chat or a command line.

`support-roles.sql` (edit the two lists marked `DECISION`; everything else stays):

```sql
-- Support access: two login roles, an allowlist of tables, and safety nets. Run as the master user. Safe to run again.
\set ON_ERROR_STOP on

-- Roles with no password. On RDS a role needs rds_iam to log in with an IAM token (and then cannot log in with a password).
SELECT format('CREATE ROLE %I LOGIN', r) FROM unnest(ARRAY['support_ro', 'support_rw']) r
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = r) \gexec
SELECT format('GRANT rds_iam TO %I', r) FROM unnest(ARRAY['support_ro', 'support_rw']) r
WHERE EXISTS (SELECT FROM pg_roles WHERE rolname = 'rds_iam') \gexec

-- Safety nets that apply at every login, whatever the client does.
ALTER ROLE support_ro SET default_transaction_read_only = on;
ALTER ROLE support_rw SET default_transaction_read_only = on;
ALTER ROLE support_ro SET statement_timeout = '60s';
ALTER ROLE support_rw SET statement_timeout = '60s';
ALTER ROLE support_ro SET idle_in_transaction_session_timeout = '5min';   -- a forgotten BEGIN must not hold locks
ALTER ROLE support_rw SET idle_in_transaction_session_timeout = '2min';
ALTER ROLE support_ro CONNECTION LIMIT 5;
ALTER ROLE support_rw CONNECTION LIMIT 3;

GRANT support_ro TO support_rw;     -- support_rw can do whatever support_ro can

-- The RDS master user is not a superuser: it can create roles but cannot grant on tables it does not own. So it is made a member of the
-- owners first, and the grants run as an owner. (A real superuser skips this.)
SELECT format('GRANT %I TO CURRENT_USER', r) FROM unnest(ARRAY['<OWNER_ROLE>' /* , '<OWNER_ROLE_2>' */]) r
WHERE NOT (SELECT rolsuper FROM pg_roles WHERE rolname = CURRENT_USER) AND NOT pg_has_role(CURRENT_USER, r, 'MEMBER') \gexec

SET ROLE <OWNER_ROLE>;

GRANT CONNECT ON DATABASE <DB_NAME> TO support_ro, support_rw;
GRANT USAGE ON SCHEMA public TO support_ro;

-- DECISION 1: readable tables. Anything not named here is invisible to support. Leave out secrets and session tables.
GRANT SELECT ON TABLE
    <table_a>,
    <table_b>
TO support_ro;

-- DECISION 2: what support_rw may delete or update (cached or rebuildable data only). Delete these statements if support may change nothing.
GRANT DELETE ON TABLE <cache_table>, <last_fetched_table> TO support_rw;
GRANT UPDATE ON TABLE <cache_table>, <last_fetched_table> TO support_rw;

RESET ROLE;

-- A second schema with another owner (for example reference data): repeat the pattern with that owner.
-- SET ROLE <OWNER_ROLE_2>;
-- GRANT USAGE ON SCHEMA <schema> TO support_ro;
-- GRANT SELECT ON ALL TABLES IN SCHEMA <schema> TO support_ro;   -- only for data that is public or reference data
-- RESET ROLE;
```

Why it is written this way:

- **An allowlist with explicit names, not `GRANT ... ON ALL TABLES`** and no `ALTER DEFAULT PRIVILEGES`: a table that a later migration adds is
  invisible to support until someone decides, and the test below fails until they do.
- A view must be named too (`GRANT SELECT ON a_view`), and it runs with its owner's rights, so check what it exposes.
- Support roles are never members of the owner roles or of the master user; check that with the query in "Checks".

**Make the allowlist a test.** List the tables support cannot read and compare with the excluded list that you decided on:

```sql
SELECT table_name FROM information_schema.tables
WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND NOT has_table_privilege('support_ro', format('public.%I', table_name), 'SELECT')
ORDER BY 1;
```

The result must equal your excluded list exactly (for example `auth_token`, `session`). In an application with integration tests, automate it: run the
script against the test database after the migrations, and fail when a table is neither allowlisted nor excluded. Then nobody can add a table and
forget the decision. If the schema is migrated by a tool, add the same check to the pipeline.

**Check 3:** both runs print `ok`, and the last query prints `support_ro login=true super=false iam=true` and `support_rw login=true super=false iam=true`.

## Step 4. The helpers for engineers (run where the database tool runs)

With IntelliJ remote development, or any setup where the IDE's backend runs on another machine, the **backend** opens the database connection, so the
tunnel, `~/.aws` and `~/.pgpass` must be on that machine, not on the laptop that shows the window.

Put the values in `ops.env` (`ACCOUNT`, region, `INSTANCE_ID`, `RDS_HOST`). Then add two bash functions to `~/.bashrc` and `source` it.

`dbtunnel` keeps the tunnel in the foreground and **ends the SSM session at AWS when you press Ctrl+C**. Without that, an interrupted tunnel leaves a
session and a plugin process running, and the next start fails with "address already in use":

```bash
dbtunnel() (
  # dbtunnel [profile]   opens the database tunnel on 127.0.0.1:15432; Ctrl+C closes it
  profile=${1:-<SUPPORT_PROFILE>}; port=15432; ops=~/ops.env
  [ -r "$ops" ] || { echo "Missing $ops" >&2; exit 1; }
  instance=$(. "$ops" >/dev/null 2>&1; echo "$INSTANCE_ID"); region=<REGION>; doc=<APP>-RdsTunnel
  [ -n "$instance" ] || { echo "INSTANCE_ID is empty in $ops" >&2; exit 1; }
  if ! AWS_MAX_ATTEMPTS=5 aws --cli-connect-timeout 5 sts get-caller-identity --profile "$profile" >/dev/null 2>&1; then
    echo "The AWS session for $profile is missing or expired. Signing in..."; aws sso login --profile "$profile" --use-device-code || exit 1
  fi
  if ss -ltn 2>/dev/null | grep -q ":$port "; then echo "Something already listens on $port (an earlier tunnel?)" >&2; exit 1; fi
  log=$(mktemp); pid=
  end_session() {
    sid=$(sed -n 's/^Starting session with SessionId: //p' "$log" 2>/dev/null | head -1)
    [ -n "$sid" ] && aws --cli-connect-timeout 5 ssm terminate-session --session-id "$sid" --profile "$profile" --region "$region" >/dev/null 2>&1
    [ -n "$pid" ] && { pkill -P "$pid" 2>/dev/null; kill "$pid" 2>/dev/null; }
    : > "$log"; pid=
  }
  trap 'trap - INT TERM; end_session; rm -f "$log"; echo; echo "Tunnel closed."; exit 130' INT TERM
  for try in 1 2 3; do                      # a new connection sometimes hangs: retry instead of waiting a minute
    aws --cli-connect-timeout 5 ssm start-session --profile "$profile" --region "$region" --target "$instance" \
      --document-name "$doc" --parameters "localPortNumber=$port" > "$log" 2>&1 &
    pid=$!
    for i in $(seq 1 25); do
      if ss -ltn 2>/dev/null | grep -q ":$port "; then
        cat "$log"; echo "Tunnel open on 127.0.0.1:$port (Ctrl+C closes it)"; wait "$pid"; end_session; rm -f "$log"; exit
      fi
      kill -0 "$pid" 2>/dev/null || break
      sleep 1
    done
    echo "Attempt $try did not open the port; trying again..." >&2; end_session
  done
  rm -f "$log"; echo "The tunnel did not open after 3 attempts." >&2; exit 1
)
```

`dbtoken` writes a fresh 15 minute token into `~/.pgpass`, which the database tool's "pgpass" authentication reads:

```bash
dbtoken() {
  # dbtoken <support_ro|support_rw> [profile]
  local user=${1:-support_ro} profile=${2:-<SUPPORT_PROFILE>} port=15432 ops=~/ops.env file=${PGPASSFILE:-~/.pgpass} host token esc
  [ -r "$ops" ] || { echo "Missing $ops" >&2; return 1; }
  host=$(. "$ops" >/dev/null 2>&1; echo "$RDS_HOST"); [ -n "$host" ] || { echo "RDS_HOST is empty in $ops" >&2; return 1; }
  token=$(AWS_MAX_ATTEMPTS=5 aws --cli-connect-timeout 5 rds generate-db-auth-token --hostname "$host" --port 5432 --region <REGION> --username "$user" --profile "$profile") \
    && [ -n "$token" ] || { echo "No token: is the AWS session valid? (aws sso login --profile $profile)" >&2; return 1; }
  # .pgpass fields are separated by colons; a colon or backslash inside a field is escaped with a backslash
  esc=$(printf '%s' "$token" | sed -e 's/\\/\\\\/g' -e 's/:/\\:/g'); unset token
  # a subshell, so the private umask does not stay on in your terminal, and the file is never readable by others, even briefly
  ( umask 077; { grep -v -F "127.0.0.1:$port:*:$user:" "$file" 2>/dev/null || true; printf '127.0.0.1:%s:*:%s:%s\n' "$port" "$user" "$esc"; } > "$file.tmp" ) \
    && mv "$file.tmp" "$file" && chmod 600 "$file"
  echo "Token for $user written; new connections work for 15 minutes."
}
```

For the first tests use the administrator profile; once the support role works, the engineers use the role's profile. A profile that assumes the role
(`~/.aws/config`) looks like this:

```ini
[profile <SUPPORT_PROFILE>]
role_arn = arn:aws:iam::<ACCOUNT_ID>:role/<APP>-support
source_profile = <ADMIN_PROFILE>
role_session_name = <SESSION_NAME_PREFIX>-<engineer>
region = <REGION>
```

**Check 4:** terminal A runs `dbtunnel` and says `Tunnel open on 127.0.0.1:15432`. In terminal B `pg_isready -h 127.0.0.1 -p 15432` says
`accepting connections`. Press Ctrl+C in A: it prints `Tunnel closed.`, the port is free again
(`ss -ltn | grep -c ':15432 '` is 0), and `aws ssm describe-sessions --profile EveAssist-admin --state Active` lists no session of yours.

## Step 5. Prove it with real logins

With the tunnel open, run these as the engineer would. Each prints only a result. Write a small wrapper that makes a fresh token for each user and runs
one statement; the lines below are the statements and what each must give:

```
as support_ro  "select current_user"                                                       -> support_ro
as support_rw  "select current_user"                                                       -> support_rw
as support_ro  "select count(*) from <readable_table>"                                     -> a number
as support_ro  "select count(*) from <excluded_table>"                                     -> permission denied   (each excluded table)
as support_ro  "delete from <cache_table> where false"                                     -> cannot execute DELETE in a read-only transaction
as support_ro  "begin; set transaction read write; delete from <cache_table> where false; rollback"   -> permission denied
as support_rw  "delete from <cache_table> where false"                                     -> cannot execute DELETE in a read-only transaction
as support_rw  "begin; set transaction read write; delete from <cache_table> where false; rollback"  -> DELETE 0 / ROLLBACK
as support_rw  "begin; set transaction read write; delete from <protected_table> where false; rollback" -> permission denied
as support_rw  "begin; set transaction read write; update <protected_table> set <col> = <col> where false; rollback" -> permission denied
psql with an ordinary password (PGPASSWORD=not-a-token)                                    -> password authentication failed
psql to another database on the same server as support_ro                                  -> refused
```

Where `as` is:

```bash
as() { local u=$1 sql=$2 tok
  tok=$(aws --cli-connect-timeout 5 --profile EveAssist-admin rds generate-db-auth-token --hostname "<RDS_HOST>" --port 5432 --region <REGION> --username "$u") || return
  PGPASSWORD="$tok" PGSSLMODE=verify-ca PGSSLROOTCERT=$HOME/.aws/rds-global-bundle.pem \
    psql "host=127.0.0.1 port=15432 dbname=<DB_NAME> user=$u" -At -c "$sql" 2>&1 | head -2; unset tok; }
```

Also check, as the master user, that the support roles belong to no owner role:

```sql
SELECT count(*) FROM pg_auth_members m JOIN pg_roles member ON member.oid = m.member JOIN pg_roles r ON r.oid = m.roleid
WHERE member.rolname IN ('support_ro','support_rw') AND r.rolname IN ('<OWNER_ROLE>', 'postgres', '<MASTER_USER_NAME>');   -- 0
```

And that the AWS side is as narrow as intended, using the support role's own credentials: starting a session with another document (for example
`AWS-StartInteractiveCommand`) or on another instance must give `AccessDeniedException`. Test with a **real** session of another identity when you
test `terminate-session`; a made-up session id gives `ValidationException`, not `AccessDenied`.

**Check 5:** every line behaves as written, and the application still passes its health check.

## Daily use (IntelliJ and other tools)

1. Terminal A: `dbtunnel` (leave it open). Terminal B: `dbtoken support_ro` (or `support_rw`); repeat before each new connection after 15 minutes.
2. In IntelliJ create a PostgreSQL data source: host `127.0.0.1`, port `15432`, database `<DB_NAME>`, authentication **pgpass**, user `support_ro`
   (with an underscore: a hyphen gives "No matching entry in .pgpass"), SSL mode `verify-ca` with `~/.aws/rds-global-bundle.pem` as the CA file.
3. In the data source's **Options** tick **Single session mode**. IntelliJ otherwise opens one session per console and table editor, and the role's
   connection limit (5 and 3) fails with `53300 too many connections for role`. Reconnecting or closing idle sessions in the Sessions list also clears it.
4. Under **Schemas** tick every schema you want to see; an unticked schema is simply missing from the tree. IntelliJ lists **all** tables, including
   the excluded ones, because it shows the catalog. Opening an excluded table gives `permission denied`, which is the intended result.
5. Names created with capitals must be quoted in SQL: `select * from some_schema."MixedCase"`. An unquoted name is lowered, and the error
   `relation "some_schema.mixedcase" does not exist` is about that, not about permissions.
6. For a fix-up as `support_rw`, set the console's **Tx** to **Manual**, then run `SET TRANSACTION READ WRITE;` and the statement, and end with Commit
   or **Rollback**. In Auto mode every statement is its own transaction, so `SET TRANSACTION` fails with `25P01 can only be used in transaction
   blocks` and the write after it is refused as read-only. In Auto mode you can instead run `BEGIN; SET TRANSACTION READ WRITE; ...; ROLLBACK;` as one script.
   Look at the rows with a `SELECT` first, run the fix-up in a transaction, check the row count, and only then commit.

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| `Starting session` and nothing else | A new connection was dropped. Ctrl+C and run again (`dbtunnel` retries by itself). Use `--cli-connect-timeout 5` and `AWS_MAX_ATTEMPTS=5`. |
| `Something already listens on 15432` | An earlier tunnel is still running. Find its `session-manager-plugin` process and end it, or reuse it. |
| `AccessDeniedException` on `StartSession` | The policy's instance id or document name is wrong, or the profile is not the support role. |
| `28P01 password authentication failed` | IAM authentication is off on the instance, the token is older than 15 minutes, the user name differs (`support-rw` instead of `support_rw`), the role lacks `rds_iam`, or `rds-db:connect` names a different resource id. Make a fresh token first. |
| `No matching entry in .pgpass` | The user name in the data source does not match the line `dbtoken` wrote. |
| `53300 too many connections for role` | IntelliJ's one-session-per-tab. Single session mode, or close sessions. |
| `25P01 SET TRANSACTION can only be used in transaction blocks` | Auto commit mode. Use Tx Manual or an explicit `BEGIN`. |
| `25006 cannot execute ... in a read-only transaction` | Working as designed: ask for a read-write transaction on purpose. |
| `42501 permission denied for table` | Working as designed for excluded tables. For a table that should be readable, add it to the allowlist and run the script again. |
| `42P01 relation does not exist` | Unquoted mixed-case name, wrong schema, or the schema is not on the search path (`schema.table`). |
| `ValidationException` when ending a session | The session id does not exist; not a permission problem. |
| A hung `git push`, `aws` or `psql` after a network drop | Stop it and retry with a timeout; do not stack several copies. |

## Maintenance

- **A migration adds a table:** decide whether support may read it, edit the allowlist (or the excluded list in the test), and run Step 3 again. The test
  fails until you do.
- **Review the access** when an engineer leaves: remove them from the permission set or role, and the access ends at once (nothing is shared). Because
  the database users have no password, there is nothing to rotate.
- **The database endpoint changes** (a restore, a rename): update the tunnel document, `ops.env`, and the `rds-db:connect` resource id (it changes with
  a new instance).
- **Audit:** CloudTrail records `StartSession` (who, when, which instance). It does not record SQL statements. If you need those, turn on
  `pgaudit` or `log_statement` in the parameter group and decide where the logs go, but then also decide who may read logs that can contain data.
- Say in the privacy notice what the access can read and change, and keep it true when the allowlist changes.

## Way back

Each step has its own undo. Undo from the last step backwards:

- **The roles:** as the master user, `DROP OWNED BY support_rw; DROP OWNED BY support_ro; DROP ROLE support_rw; DROP ROLE support_ro;`
- **IAM authentication:** `aws rds modify-db-instance --profile EveAssist-admin --no-cli-pager --db-instance-identifier <RDS_INSTANCE> --no-enable-iam-database-authentication --apply-immediately`.
- **The AWS pieces:** `aws iam delete-role-policy --profile EveAssist-admin ... && aws iam delete-role --profile EveAssist-admin ...`, and `aws ssm delete-document --profile EveAssist-admin --name <APP>-RdsTunnel`.
- **Everything:** the snapshot `pre-support-roles`. Delete it once everything has worked and you no longer need the way back; it costs storage.
