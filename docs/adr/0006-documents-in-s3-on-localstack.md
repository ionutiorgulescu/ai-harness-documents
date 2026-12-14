# 0006. Uploaded documents in a private, encrypted S3 bucket on LocalStack

- **Status:** Accepted (encryption and upload method decided in phase 4)
- **Date:** 2026-12-14

## Context

Applicants upload PDFs with personal data. They must be stored securely, outside the database,
and the app runs locally.

## Options considered

1. **S3 on LocalStack.** Good: real AWS APIs, the same code would run on AWS. Bad: needs a
   LocalStack account and token.
2. **Files in Postgres.** Good: one store. Bad: large rows, not how documents are usually stored.
3. **Local disk.** Good: simplest. Bad: nothing transfers to a real deployment.

## Decision

Option 1: a private bucket (public access blocked), encryption at rest, documents read only
through the API or short-lived signed links.

## Why

Store files the way a real system would, with AWS APIs, while staying local.

## Trade-offs accepted

- LocalStack needs a free account and an auth token, and the free Hobby plan is for
  non-commercial use only.
- LocalStack emulates encryption; it proves the code path, not real key protection.
- **No persistence on the Hobby plan** (see below): restarting LocalStack empties buckets and
  queues. Accepted for development with synthetic data, rather than switching to open-source
  look-alikes (MinIO for S3 and ElasticMQ for SQS: persistent, but no KMS emulation) or paying for
  LocalStack Base.

## Licensing check (phase 1, step 1.2, 2026-12-14)

From LocalStack's licensing page ("as of March 23rd, 2026") and the S3, SQS and KMS service
pages:

- The **Hobby** plan is free and for non-commercial use; an auth token is mandatory to start
  LocalStack.
- **S3, SQS and KMS** are all included in Hobby.
- **Local state persistence is not** included in Hobby (Base and above only).
- IAM policy enforcement is not included in Hobby, so bucket policies are not enforced locally.
- Not documented: whether SSE-KMS encryption and "block public access" are actually applied, not
  just accepted by the API. Step 1.4 checks this against a running container.

Consequences of no persistence: an init script creates the bucket, the KMS key and the queues
at every start, and in development LocalStack and Postgres are reset together (`infra:reset`), so
no application points to a file that no longer exists.

## What LocalStack enforces: tested (phase 1, step 1.4, 2026-12-14)

Against `localstack/localstack:2026.11.3`, Hobby plan, bucket configured with default SSE-KMS and
all four "block public access" settings:

| Check                                       | Result                                      | On real AWS |
| ------------------------------------------- | ------------------------------------------- | ----------- |
| Upload without asking for encryption        | Marked `aws:kms` with our key               | Same        |
| Read with the KMS key **disabled**          | **Read succeeds**                           | Refused     |
| Make the bucket public (ACL, bucket policy) | **Accepted**                                | Refused     |
| Unsigned `GET` of an object                 | **200, file returned**                      | 403         |
| Request signed with a wrong secret key      | **Succeeds**                                | 403         |
| Presigned link, valid                       | 200                                         | 200         |
| Presigned link, tampered or expired         | 403 (with `S3_SKIP_SIGNATURE_VALIDATION=0`) | 403         |

So locally, encryption is a label, and S3 itself protects nothing except the validity of
presigned links.

**Decision (2026-12-14):** keep LocalStack and enforce access in our own code, rather than moving
S3 to MinIO (enforces credentials and policies, but real encryption needs its own key server) or
paying for LocalStack Base (adds IAM enforcement, encryption still emulated).

- The **API is the only gate** to documents: it checks who may see a document, then issues a
  short-lived presigned link. Tests cover that check in our code, not S3's behaviour.
- The bucket is still configured as it must be on AWS (private, SSE-KMS by default), so the same
  setup is right when deployed.
- LocalStack listens on `127.0.0.1` only, and holds synthetic data only
  ([0012](0012-personal-data-posture.md)).
- This gap is listed in the threat model (phase 10).

## Consequences

- Object keys contain no personal data (no names or CNPs), only generated ids.
- Phase 10 decides how long documents are kept and how they are deleted.

## Revisit when

LocalStack's terms change, the lost state on restart slows development down, or the app is
deployed to real AWS.

## Sources

- LocalStack pricing: <https://localstack.cloud/pricing>
- LocalStack plans and services per plan: <https://docs.localstack.cloud/aws/licensing/>
- S3 on LocalStack: <https://docs.localstack.cloud/aws/services/s3/>
