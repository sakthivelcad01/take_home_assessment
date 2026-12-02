# Machine Production Tracker

A single Angular 11 screen records hourly production for IMM-01, IMM-02 and IMM-03. Entries include the shift date, hour, produced count and rejected count.

## Run locally

Use JDK 17, Maven 3.8+, NoSQL Workbench with DynamoDB Local, and Node 12.22 with npm 6 for this Angular 11 project. Use a project-specific Node installation if your other apps use a newer version.

1. In NoSQL Workbench start DynamoDB Local on port 8000. In Data modeler import `db/entries-model.json` as a Workbench model. Open Visualizer, select the model, and commit it with its five sample rows to the local connection. Use region `us-east-1` and access key `test` if prompted. The Java client uses local credentials `test/test`.
2. In a terminal open `backend` and run `mvn clean package`. This compiles Java, runs JUnit 5 and builds the Lambda jar. Run `mvn exec:java` to start the local HTTP adapter on port 8081.
3. In a second terminal open `frontend` and run `npm install`, then `npm start`. Open `http://localhost:4200`. The starting filter selects IMM-01 on 2026-12-01. Run `npm run build` to compile the frontend for distribution.

On Windows with Node 24, the Angular 11 build can stop with `ERR_OSSL_EVP_UNSUPPORTED`. In the frontend PowerShell terminal, run the following before opening the URL printed by Angular.

```powershell
$env:NODE_OPTIONS = '--openssl-legacy-provider'
npm start
```

To check the setup, open `http://127.0.0.1:8081/entries?machineId=IMM-01&date=2026-12-01`. With the sample data committed, it returns the 09:00 and 10:00 rows. The Angular development server forwards requests for `/entries` to that Java server through `frontend/proxy.conf.json`.

## Table and index design

| Need | Table or index | Key condition or operation |
|---|---|---|
| List a machine's daily entries in hour order | Entries | Query partition key `machineDate = :machineAndDate`. The numeric sort key is `hour`. |
| Locate a backend-generated UUID | ByEntryId, projection ALL | Query `entryId = :id`, then verify the current table row by primary key before updating or deleting. Index reads can briefly lag a successful write. |
| Reserve one hour per machine and date | Entries | Put the item at its machine/date and hour with `attribute_not_exists(machineDate)`. A concurrent duplicate fails at the database. |

## How it works

The Angular component passes a form or filter to its HTTP service. The local Java server wraps the HTTP request in a Lambda proxy event. The handler chooses the operation, the service validates the inputs, and the repository calls DynamoDB through AWS SDK v2. The browser displays the JSON error message when a request fails.

Create with `POST /entries`. List with `GET /entries?machineId=IMM-01&date=2026-12-01`. Update or delete using `PUT /entries/{entryId}` or `DELETE /entries/{entryId}`. POST and PUT take the same five input fields. For example:

```json
{"machineId":"IMM-01","shiftDate":"2026-12-01","hour":18,"producedQty":500,"rejectedQty":12}
```

Creating returns 201, listing or editing returns 200, and deleting returns 204. A duplicate hour returns 409. Moving an entry to a different slot uses a transaction so a collision preserves the original. The public Lambda entry point is `tracker.Handler::handleRequest`. In AWS it uses the SDK's region and credentials providers. The local server supplies a separate client configuration.

## Acceptance check

Add the example entry in the UI. Try adding it again and check the duplicate message. Change rejected quantity to 501 and check the validation message. Edit the original to a free hour, reload the page, then delete it. To check the machine whitelist, send the example to the API with machineId IMM-04 and expect 400. The JUnit tests cover excess rejects, unknown machines and conflicting slots using an in-memory store. Exercise duplicate writes against the running database to verify its condition expression.

## How I used AI

I used OpenAI Codex to plan and implement the tracker and to help troubleshoot the local setup. My first prompt was "IndiAps sent a take-home task. Break down the build plan".

I also asked:

- "frontend shows the could not reach the server error so add the debug message in the server calling request?"
- Paraphrased: i added the model in workbench already. why is java still saying the Entries table doesnt exist?

I tested the Java endpoint directly with curl. It returned the expected validation message when I left out the machine. The same request on port 4200 failed to connect, which helped narrow the first issue to the frontend connection.

When the page showed “Storage request failed,” I checked the Java log. DynamoDB returned `ResourceNotFoundException` because the `Entries` table was missing. I had imported the model into Workbench. I still needed to click **Commit to DynamoDB** to create the table locally.

## Verification

The Angular screen displayed three entries for IMM-01 on 1 December 2026, sorted by hour. The 09:00 and 10:00 rows match the sample data in `db/entries-model.json`.

| Hour | Produced | Rejected |
|---|---:|---:|
| 01:00 | 510 | 43 |
| 09:00 | 500 | 0 |
| 10:00 | 501 | 1 |

All three JUnit service tests passed. They cover an unknown machine, rejected quantity above produced quantity, and a duplicate hour for the same machine and date.

## Not finished

- The browser read is verified. Adding an entry, trying a duplicate, editing and deleting still need an end-to-end browser check.
- The model file is present. Its export from NoSQL Workbench still needs confirmation.



