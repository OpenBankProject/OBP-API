# API contract snapshots

This directory holds snapshots of what each STABLE API version returns, compared byte for byte by two tests in
`obp-api/src/test/scala/code/api/ResourceDocs1_4_0`:

- `ApiResponseSnapshotTest` compares the real responses of the most used endpoints with the files in
  `VERSION/responses/`. These files are committed, and the test runs in CI. See "Real responses" below.
- `ApiContractSnapshotTest` compares the resource docs of each STABLE version, in three formats, with
  `VERSION/obp.json`, `VERSION/swagger.json` and `VERSION/openapi.json`. These files are not committed (git
  ignores them), and the test compares only the ones that exist. See "Resource docs, before a JSON change".

## Resource docs, before a JSON change

The resource docs hold an example request and response body for every endpoint of a version, written by the
same JSON code that writes real responses. So they show in one run whether a change alters the JSON of any
endpoint. That matters for a change of JSON library, or for replacing the reflection that builds the swagger
and openapi schemas. It does not matter for most other changes, and every correction to an endpoint's
documentation changes these files, so they are written for the change that needs them and not kept:

1. On the code before the change, for example `develop`, write the snapshots:

   ```bash
   UPDATE_API_CONTRACT_SNAPSHOTS=true mvn -pl obp-commons,obp-api test \
     -DwildcardSuites=code.api.ResourceDocs1_4_0.ApiContractSnapshotTest -DfailIfNoTests=false
   ```

2. Switch to the branch with the change. Git ignores the snapshot files, so they stay where they are.
3. Run the same command without `UPDATE_API_CONTRACT_SNAPSHOTS=true`. Each difference is a change that a client
   of a STABLE version would see.

Use the same test props for both runs (see the end of "What is compared").

The three files come from these requests:

- `obp.json` from `GET /obp/VERSION/resource-docs/VERSION/obp?content=static`
- `swagger.json` from `GET /obp/VERSION/resource-docs/VERSION/swagger?content=static`
- `openapi.json` from `GET /obp/VERSION/resource-docs/VERSION/openapi?content=static`

## What is compared

The test compares the whole response body. Nothing is sorted: endpoints, fields and array items stay in the
order the server sends them, because a client can see that order. The server sends them in the same order
every time it starts, and the test fails if that stops being true.

Some values come from the clock, so the test replaces them before it compares:

- `response_date` in `obp.json` becomes `<RESPONSE_DATE>`.
- The time after "Generated on:" in the description of `openapi.json` becomes `<GENERATED_ON>`.
- Some example values and descriptions are made from the clock, for example `valid_from`, `last_ok_date`
  or the example value of `to_date` in the description of the query parameters. An ISO 8601 time that falls between the start of the test
  JVM and the moment of the check becomes `<NOW>`. One that is exactly a year earlier becomes
  `<ONE_YEAR_AGO>`. A fixed example time never falls in that window, so a change to one is still caught.

`content=static` leaves out the docs of Dynamic Entities and Dynamic Endpoints. Those come from the database,
not from the code.

The snapshots assume the test props that CI writes in the "Setup props" step of
`.github/workflows/build_pull_request.yml`. Some of these props change the contract: `hostname` and
`tests.port` appear in the responses, and `allow_cascade_delete=true` adds the cascade delete endpoints. Before
you write new snapshots, make your local `test.default.props` the same as the one CI writes, or the test will
fail in CI. Check also that nothing else is listening on `tests.port`: the requests would reach that server.

## Real responses

`VERSION/responses/` holds the responses of the most used endpoints: banks, accounts, balances, transactions,
the current user and consents. `ApiResponseSnapshotTest`, in the same package, makes one bank with one
account, two transactions and one consent, asks for each endpoint as `resourceUser1`, and compares each
response with its file, byte for byte. It makes its own data because the default test data is random.

Values that the server makes on each run, such as the user id, the consumer key and the consent id, JWT and
dates, are replaced with placeholders like `<USER_ID>` before the comparison. Each is replaced only where its
exact value appears. The list of these values, with the reason for each, is in `maskGeneratedValues` in that
test. Nothing is sorted here either.

To write new response snapshots, run the command in "When the test fails".

## Layout of the files

The resource docs endpoint sends each body as one line of compact JSON. To keep a git diff readable, the
snapshot puts a line break after `{`, `[` and `,`, and before `}` and `]`, and indents each line. The test
removes those line breaks and the spaces after them to get back the exact body. Do not edit these files by
hand: an editor that changes the white space inside a line would change the body. A response that the server
already sends over many lines, as most endpoints do, is stored as it is.

## Which versions are checked

A version is checked if its status is STABLE, or if it has a directory here. So a version stays protected after
it stops being STABLE. To stop checking a version, delete its directory. `ApiContractSnapshotTest` compares only
the formats that have a snapshot file; when none has, its scenarios are reported as canceled.

## When the test fails

The failure message gives the line of the first difference and the objects around it. The test also writes
the whole response to `obp-api/target/api-contract-actual/`, and prints a `diff -u` command that shows every
difference.

If the change was not intended, fix the code. If it was intended, for example a correction that the
maintainers have agreed to make in a STABLE version, write new response snapshots and commit them with the
change:

```bash
UPDATE_API_CONTRACT_SNAPSHOTS=true mvn -pl obp-commons,obp-api test \
  -DwildcardSuites=code.api.ResourceDocs1_4_0.ApiResponseSnapshotTest -DfailIfNoTests=false
```
