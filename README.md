# Fund Ownership Ledger

A system of record for who owns a fund that has a fixed number of units. Investors buy units
from the fund or from each other, and every move is kept in a permanent history.

**[Start with the design](INTENT.md)**

## Requirements

Java 21 (JDK). Maven is not needed, because the included wrapper downloads it.

## Run

macOS or Linux:

```bash
./mvnw spring-boot:run
```

Windows:

```bat
.\mvnw.cmd spring-boot:run
```

The API is at `http://127.0.0.1:8080` and only accepts connections from the same computer,
because it has no login. Press `Ctrl+C` to stop it.

**Data is kept in memory and is lost when the app restarts.**

## Test

macOS or Linux:

```bash
./mvnw test
```

Windows:

```bat
.\mvnw.cmd test
```

## Walkthrough

These commands use a Unix-style shell. On Windows, use Git Bash or WSL. The Windows commands
have not been tested.

With the app running, paste these into a second terminal, in order.
Ids and times will differ from the ones shown as `...`.

### 1. Create three investors and a fund with 1,000 units

```bash
API=http://127.0.0.1:8080
AVA=$(curl -s $API/investors -H 'Content-Type: application/json' -d '{"name":"Ava"}' | sed 's/.*"id":"\([^"]*\)".*/\1/')
BEN=$(curl -s $API/investors -H 'Content-Type: application/json' -d '{"name":"Ben"}' | sed 's/.*"id":"\([^"]*\)".*/\1/')
CY=$(curl -s $API/investors -H 'Content-Type: application/json' -d '{"name":"Cy"}' | sed 's/.*"id":"\([^"]*\)".*/\1/')
FUND=$(curl -s $API/funds -H 'Content-Type: application/json' -d '{"name":"Growth Fund","totalUnits":1000}' | sed 's/.*"fundId":"\([^"]*\)".*/\1/')
echo "Ava $AVA"; echo "Ben $BEN"; echo "Cy $CY"; echo "Fund $FUND"
```

Expected: four different ids.

### 2. Issue 600 units to Ava and 300 to Ben

```bash
curl -s -w '\n' $API/funds/$FUND/issuances -H 'Content-Type: application/json' -H 'Idempotency-Key: issue-ava' -d '{"investorId":"'$AVA'","units":600}'
curl -s -w '\n' $API/funds/$FUND/issuances -H 'Content-Type: application/json' -H 'Idempotency-Key: issue-ben' -d '{"investorId":"'$BEN'","units":300}'
curl -s -w '\n' $API/funds/$FUND/ownership
```

Expected: two entries sent from `UNISSUED`, then ownership with 100 units still unissued.

```json
{"sequence":1,"type":"ISSUANCE","from":"UNISSUED","to":"...","units":600,"recordedAt":"..."}
{"sequence":2,"type":"ISSUANCE","from":"UNISSUED","to":"...","units":300,"recordedAt":"..."}
{"fundId":"...","fundName":"Growth Fund","totalUnits":1000,"unissuedUnits":100,"holders":[{"investorId":"...","name":"Ava","units":600},{"investorId":"...","name":"Ben","units":300}]}
```

### 3. Ava sells 250 units to Cy

```bash
curl -s -w '\n' $API/funds/$FUND/transfers -H 'Content-Type: application/json' -H 'Idempotency-Key: ava-to-cy' -d '{"fromInvestorId":"'$AVA'","toInvestorId":"'$CY'","units":250}'
curl -s -w '\n' $API/funds/$FUND/ownership
```

Expected: Ava 350, Ben 300, Cy 250, unissued 100.

```json
{"sequence":3,"type":"TRANSFER","from":"...","to":"...","units":250,"recordedAt":"..."}
{"fundId":"...","fundName":"Growth Fund","totalUnits":1000,"unissuedUnits":100,"holders":[{"investorId":"...","name":"Ava","units":350},{"investorId":"...","name":"Ben","units":300},{"investorId":"...","name":"Cy","units":250}]}
```

### 4. Send the same transfer again with the same key

```bash
curl -s -w '\n' $API/funds/$FUND/transfers -H 'Content-Type: application/json' -H 'Idempotency-Key: ava-to-cy' -d '{"fromInvestorId":"'$AVA'","toInvestorId":"'$CY'","units":250}'
curl -s -w '\n' $API/funds/$FUND/ownership
```

Expected: the original entry, still number 3, and the same ownership as before.

```json
{"sequence":3,"type":"TRANSFER","from":"...","to":"...","units":250,"recordedAt":"..."}
{"fundId":"...","fundName":"Growth Fund","totalUnits":1000,"unissuedUnits":100,"holders":[{"investorId":"...","name":"Ava","units":350},{"investorId":"...","name":"Ben","units":300},{"investorId":"...","name":"Cy","units":250}]}
```

### 5. Ben tries to sell 301 units to Cy

```bash
curl -s -w '\n' $API/funds/$FUND/transfers -H 'Content-Type: application/json' -H 'Idempotency-Key: ben-too-many' -d '{"fromInvestorId":"'$BEN'","toInvestorId":"'$CY'","units":301}'
```

Expected: rejected, because Ben holds only 300.

```json
{"detail":"Not enough units available","status":409,"title":"Conflict"}
```

### 6. Ben sells all 300 units to Cy

```bash
curl -s -w '\n' $API/funds/$FUND/transfers -H 'Content-Type: application/json' -H 'Idempotency-Key: ben-to-cy' -d '{"fromInvestorId":"'$BEN'","toInvestorId":"'$CY'","units":300}'
curl -s -w '\n' $API/funds/$FUND/ownership
```

Expected: Ben is gone. Cy 550, Ava 350, unissued 100.

```json
{"sequence":4,"type":"TRANSFER","from":"...","to":"...","units":300,"recordedAt":"..."}
{"fundId":"...","fundName":"Growth Fund","totalUnits":1000,"unissuedUnits":100,"holders":[{"investorId":"...","name":"Cy","units":550},{"investorId":"...","name":"Ava","units":350}]}
```

### 7. Show the history

```bash
curl -s -w '\n' $API/funds/$FUND/entries
```

Expected: exactly 4 entries. The retry and the rejected sale added nothing.

```json
[{"sequence":1,"type":"ISSUANCE","from":"UNISSUED","to":"...","units":600,"recordedAt":"..."},{"sequence":2,"type":"ISSUANCE","from":"UNISSUED","to":"...","units":300,"recordedAt":"..."},{"sequence":3,"type":"TRANSFER","from":"...","to":"...","units":250,"recordedAt":"..."},{"sequence":4,"type":"TRANSFER","from":"...","to":"...","units":300,"recordedAt":"..."}]
```

Optional: [api-requests.http](api-requests.http) lets you try the API in VS Code with the REST Client extension.

## API

| Method and path | JSON body | Success |
|---|---|---|
| `POST /investors` | `name` | 201 |
| `POST /funds` | `name`, `totalUnits` | 201 |
| `GET /funds/{fundId}/ownership` | | 200 |
| `POST /funds/{fundId}/issuances` | `investorId`, `units` | 201 |
| `POST /funds/{fundId}/transfers` | `fromInvestorId`, `toInvestorId`, `units` | 201 |
| `GET /funds/{fundId}/entries` | | 200 |

Errors return 400 for bad input, 404 for an unknown fund or investor, and 409 for not enough
units or a key reused with different details.

**Retries:** issuances and transfers require an `Idempotency-Key` header of up to 100
characters. Use a new random UUID for each new request, and the same key only when retrying
that request. The walkthrough uses short keys so they are easy to follow.

Creating a fund or investor has no key, so retrying that request makes a second one.
