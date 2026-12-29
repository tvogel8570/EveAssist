#!/bin/bash
# Prod only. Creates the monitoring described in documentation/architecture/deployment.md: log metric filters, alarms and an
# outside health check. Safe to run again: every call updates what exists. Run it where an admin AWS profile is signed in:
#   set -a; . ./ops.env; set +a   (the account and instance ids, see template_ops.env)
#   ALERT_EMAIL=you@example.com ./alarms.sh
# The script uses the profile EveAssist-admin for all its aws calls (set below, for this script only). Sign in first:
#   aws sso login --profile EveAssist-admin
# The address is not in the repository on purpose. SNS sends each new address a confirmation message, and nothing is
# delivered until its link is clicked.
set -euo pipefail

: "${ALERT_EMAIL:?set ALERT_EMAIL to the address that should receive alerts}"
export AWS_PROFILE=EveAssist-admin   # this script's process only; the caller's shell is not changed
REGION=us-west-2
ACCOUNT=${EVEASSIST_ACCOUNT_ID:?load ops.env first (set -a; . ./ops.env; set +a)}
INSTANCE=${EVEASSIST_INSTANCE_ID:?load ops.env first (set -a; . ./ops.env; set +a)}
LOG_GROUP=/eveassist/prod
PROXY_LOG_GROUP=/eveassist/prod/proxy   # Caddy's own group (access log and errors), see compose.yaml
NS=EveAssist/Prod
TAGS=(Key=Project,Value=eveassist Key=Env,Value=prod)
export AWS_PAGER=""

echo "1. notification topic in $REGION"
TOPIC=$(aws sns create-topic --region $REGION --name eveassist-alerts --tags "${TAGS[@]}" --query TopicArn --output text)
aws sns subscribe --region $REGION --topic-arn "$TOPIC" --protocol email --notification-endpoint "$ALERT_EMAIL" > /dev/null
# Route 53 health metrics exist only in us-east-1, so that alarm needs a topic there: the one the billing alarm uses.
# Subscribing again resends the confirmation if the first one was never clicked.
US_EAST_TOPIC=arn:aws:sns:us-east-1:$ACCOUNT:billing-alarm-eve-assist
aws sns subscribe --region us-east-1 --topic-arn "$US_EAST_TOPIC" --protocol email --notification-endpoint "$ALERT_EMAIL" > /dev/null

echo "2. log metric filters on $LOG_GROUP and $PROXY_LOG_GROUP"
filter() { # log group, name, pattern, metric
    aws logs put-metric-filter --region $REGION --log-group-name "$1" --filter-name "$2" --filter-pattern "$3" \
        --metric-transformations "metricName=$4,metricNamespace=$NS,metricValue=1,defaultValue=0"
}
# the app and Keycloak write " ERROR " at that level
filter $LOG_GROUP eveassist-prod-errors '" ERROR "' AppErrors
# the app logs one WARN with "failed" for each ESI fetch it gives up on (EsiResult.failureLine), and for a fetch or a
# store that throws. 420, 429 and 5xx answers are also counted apart, below
filter $LOG_GROUP eveassist-prod-esi-failures '"WARN" "failed"' EsiFetchFailures
# EsiLimiter warns with these words for each 420 or 429, and for each 5xx, that ESI answers
filter $LOG_GROUP eveassist-prod-esi-rate-limited '"ESI rate limited"' EsiRateLimited
filter $LOG_GROUP eveassist-prod-esi-server-errors '"ESI server error"' EsiServerErrors
# Caddy could not reach the app or Keycloak: connection refused, or the name did not resolve
# Caddy numbers its error logger once a log is configured (http.log.error.log0), so the logger is matched by its start
filter $PROXY_LOG_GROUP eveassist-prod-upstream-unreachable '{ $.logger = "http.log.error*" && $.msg = "*dial tcp*" }' UpstreamUnreachable
# Before Caddy had its own group this filter sat on $LOG_GROUP. Remove that copy, which no longer sees any Caddy line.
aws logs delete-metric-filter --region $REGION --log-group-name $LOG_GROUP --filter-name eveassist-prod-upstream-unreachable 2>/dev/null || true

echo "3. alarms in $REGION"
alarm() { # name, description, then the rest of the put-metric-alarm arguments
    local name=$1 description=$2; shift 2
    aws cloudwatch put-metric-alarm --region $REGION --alarm-name "$name" --alarm-description "$description" \
        --alarm-actions "$TOPIC" --ok-actions "$TOPIC" --tags "${TAGS[@]}" "$@"
}
alarm eveassist-prod-errors "An ERROR line in the app or Keycloak log in the last 5 minutes" \
    --namespace $NS --metric-name AppErrors --statistic Sum --period 300 --evaluation-periods 1 \
    --threshold 1 --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data notBreaching
alarm eveassist-prod-esi-failures "5 or more failed ESI fetches in 15 minutes" \
    --namespace $NS --metric-name EsiFetchFailures --statistic Sum --period 900 --evaluation-periods 1 \
    --threshold 5 --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data notBreaching
alarm eveassist-prod-esi-rate-limited "ESI answered 420 or 429, rate limiting that can get the application banned" \
    --namespace $NS --metric-name EsiRateLimited --statistic Sum --period 300 --evaluation-periods 1 \
    --threshold 1 --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data notBreaching
alarm eveassist-prod-esi-server-errors "10 or more ESI server errors (5xx) in 15 minutes" \
    --namespace $NS --metric-name EsiServerErrors --statistic Sum --period 900 --evaluation-periods 1 \
    --threshold 10 --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data notBreaching
alarm eveassist-prod-upstream-unreachable "Caddy could not reach the app or Keycloak, 5 or more times in 5 minutes" \
    --namespace $NS --metric-name UpstreamUnreachable --statistic Sum --period 300 --evaluation-periods 1 \
    --threshold 5 --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data notBreaching
alarm eveassist-prod-instance-status "The instance failed an EC2 status check" \
    --namespace AWS/EC2 --metric-name StatusCheckFailed --dimensions Name=InstanceId,Value=$INSTANCE \
    --statistic Maximum --period 60 --evaluation-periods 3 --datapoints-to-alarm 2 \
    --threshold 1 --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data breaching
alarm eveassist-prod-cpu-credits "The instance's CPU credit balance is below 20 (a t4g runs slow or bills surplus credits when it is empty)" \
    --namespace AWS/EC2 --metric-name CPUCreditBalance --dimensions Name=InstanceId,Value=$INSTANCE \
    --statistic Minimum --period 300 --evaluation-periods 3 \
    --threshold 20 --comparison-operator LessThanThreshold --treat-missing-data notBreaching
# AWS Backup publishes this only when there is something to count. A period of an hour leaves room for a datapoint that arrives late.
alarm eveassist-prod-backup-failed "An AWS Backup job into the eveassist-prod vault failed" \
    --namespace AWS/Backup --metric-name NumberOfBackupJobsFailed --dimensions Name=BackupVaultName,Value=eveassist-prod \
    --statistic Sum --period 3600 --evaluation-periods 1 \
    --threshold 1 --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data notBreaching

echo "4. outside health check of the public site (Route 53, in us-east-1)"
HC=$(aws route53 list-health-checks --query "HealthChecks[?CallerReference=='eveassist-prod-site'].Id | [0]" --output text)
if [ "$HC" = "None" ] || [ -z "$HC" ]; then
    HC=$(aws route53 create-health-check --caller-reference eveassist-prod-site \
        --health-check-config 'Type=HTTPS,FullyQualifiedDomainName=eveassist.net,Port=443,ResourcePath=/privacy,RequestInterval=30,FailureThreshold=3,EnableSNI=true' \
        --query HealthCheck.Id --output text)
    aws route53 change-tags-for-resource --resource-type healthcheck --resource-id "$HC" --add-tags Key=Name,Value=eveassist-prod-site Key=Project,Value=eveassist
fi
aws cloudwatch put-metric-alarm --region us-east-1 --alarm-name eveassist-prod-site-down \
    --alarm-description "https://eveassist.net/privacy fails the Route 53 health check from outside" \
    --alarm-actions "$US_EAST_TOPIC" --ok-actions "$US_EAST_TOPIC" \
    --namespace AWS/Route53 --metric-name HealthCheckStatus --dimensions Name=HealthCheckId,Value="$HC" \
    --statistic Minimum --period 60 --evaluation-periods 2 --threshold 1 --comparison-operator LessThanThreshold \
    --treat-missing-data breaching

echo "done. Confirm the subscription links that SNS emailed to $ALERT_EMAIL (one per region); alerts reach nobody until then."
