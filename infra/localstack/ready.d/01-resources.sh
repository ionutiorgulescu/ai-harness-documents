#!/bin/sh
# Creates the AWS resources the app needs. LocalStack's free plan keeps no state across restarts
# (ADR 0006), so this runs every time LocalStack is ready.
set -eu

# awslocal would otherwise call LOCALSTACK_HOST, which is the host-side port (for URLs handed to
# the app). Inside the container LocalStack listens on 4566.
export LOCALSTACK_HOST=localhost:4566

REGION="${AWS_DEFAULT_REGION:-eu-central-1}"
BUCKET=documents
KEY_ALIAS=alias/documents
QUEUE=applications
DLQ=applications-dlq

# KMS key that encrypts the documents at rest.
KEY_ID=$(awslocal kms create-key --description "Encrypts uploaded documents" \
  --query KeyMetadata.KeyId --output text)
awslocal kms create-alias --alias-name "$KEY_ALIAS" --target-key-id "$KEY_ID"

# Private bucket: no public access, every object encrypted with the key above by default.
awslocal s3api create-bucket --bucket "$BUCKET" \
  --create-bucket-configuration LocationConstraint="$REGION"
awslocal s3api put-public-access-block --bucket "$BUCKET" --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
awslocal s3api put-bucket-encryption --bucket "$BUCKET" --server-side-encryption-configuration \
  "{\"Rules\":[{\"ApplyServerSideEncryptionByDefault\":{\"SSEAlgorithm\":\"aws:kms\",\"KMSMasterKeyID\":\"$KEY_ALIAS\"},\"BucketKeyEnabled\":true}]}"

# Queue of submitted applications. A message that fails 5 times moves to the dead-letter queue,
# which keeps it for 14 days (the SQS maximum).
awslocal sqs create-queue --queue-name "$DLQ" --attributes MessageRetentionPeriod=1209600
DLQ_ARN=$(awslocal sqs get-queue-attributes \
  --queue-url "$(awslocal sqs get-queue-url --queue-name "$DLQ" --query QueueUrl --output text)" \
  --attribute-names QueueArn --query Attributes.QueueArn --output text)
awslocal sqs create-queue --queue-name "$QUEUE" --attributes \
  "{\"RedrivePolicy\":\"{\\\"deadLetterTargetArn\\\":\\\"$DLQ_ARN\\\",\\\"maxReceiveCount\\\":\\\"5\\\"}\"}"

echo "LocalStack resources ready: s3://$BUCKET ($KEY_ALIAS), queues $QUEUE and $DLQ"
