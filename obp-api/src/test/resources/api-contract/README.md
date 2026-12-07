# API contract snapshots

This directory holds a snapshot of what each STABLE API version returns from its resource docs endpoint, in
three formats:

- `obp.json` from `GET /obp/VERSION/resource-docs/VERSION/obp?content=static`
- `swagger.json` from `GET /obp/VERSION/resource-docs/VERSION/swagger?content=static`
- `openapi.json` from `GET /obp/VERSION/resource-docs/VERSION/openapi?content=static`

`ApiContractSnapshotTest` (in `obp-api/src/test/scala/code/api/ResourceDocs1_4_0`) asks the test server for each
of these and compares the answer with the file here, byte for byte. A STABLE version must not change, and this
test proves it has not. It matters most before a change of JSON library: the obp format holds an example
request and response body for every endpoint, written by the same code that writes real responses.

## What is compared

The test compares the whole response body. Nothing is sorted: endpoints, fields and array items stay in the
order the server sends them, because a client can see that order. The server sends them in the same order
every time it starts, and this test fails if that stops being true.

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
`.github/workflows/build_pull_request.yml`. Some of these props change the contract: `hostname` appears in the
swagger and openapi files, and `allow_cascade_delete=true` adds the cascade delete endpoints. Before you write
new snapshots, make your local `test.default.props` the same as the one CI writes, or the test will fail in CI.

## Real responses

`VERSION/responses/` holds the responses of the most used endpoints: banks, accounts, balances, transactions,
the current user and consents. `ApiResponseSnapshotTest`, in the same package, makes one bank with one
account, two transactions and one consent, asks for each endpoint as `resourceUser1`, and compares each
response with its file, byte for byte. It makes its own data because the default test data is random.

Values that the server makes on each run, such as the user id, the consumer key and the consent id, JWT and
dates, are replaced with placeholders like `<USER_ID>` before the comparison. Each is replaced only where its
exact value appears. The list of these values, with the reason for each, is in `maskGeneratedValues` in that
test. Nothing is sorted here either.

To write new response snapshots, run the command below with `ApiResponseSnapshotTest` as the suite.

## Layout of the files

The resource docs endpoint sends each body as one line of compact JSON. To keep a git diff readable, the
snapshot puts a line break after `{`, `[` and `,`, and before `}` and `]`, and indents each line. The test
removes those line breaks and the spaces after them to get back the exact body. Do not edit these files by
hand: an editor that changes the white space inside a line would change the body. A response that the server
already sends over many lines, as most endpoints do, is stored as it is.

## Which versions are checked

A version is checked if its status is STABLE, or if it has a directory here. So a version stays protected after
it stops being STABLE. To stop checking a version, delete its directory.

## When the test fails

The failure message gives the line of the first difference and the objects around it. The test also writes
the whole response to `obp-api/target/api-contract-actual/`, and prints a `diff -u` command that shows every
difference.

If the change was not intended, fix the code. If it was intended, for example a correction that the
maintainers have agreed to make in a STABLE version, write new snapshots and commit them with the change:

```bash
UPDATE_API_CONTRACT_SNAPSHOTS=true mvn -pl obp-commons,obp-api test \
  -DwildcardSuites=code.api.ResourceDocs1_4_0.ApiContractSnapshotTest -DfailIfNoTests=false
```

A new STABLE version has no snapshot yet, so the test fails until you run the same command once.
