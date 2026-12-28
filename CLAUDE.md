# Fund Ownership Ledger

A system of record for who owns a fund. A fund has a fixed number of units.
Investors buy units from the fund (issuance) or from each other (transfer).

## Stack

Java 21, Spring Boot, Maven wrapper, JUnit 5. In-memory storage only.

## Design

- Each fund has an append-only list of ledger entries. Entries are never edited or deleted.
- Holdings are calculated from the entries, never stored.
- Every entry moves units from one holder to another. Units not yet sold belong to a
  reserved UNISSUED holder, which starts with the fund's total. UNISSUED is not an investor.
- Units are whole numbers stored as long.
- One lock per fund. Checking a rule and adding the entry happen under the same lock.

## Rules that must always hold

1. Holdings plus unissued units equal the fund's total.
2. No holding and no unissued balance goes below zero.
3. Entries are only ever added.
4. Every entry moves at least one unit to a registered investor.
5. A rejected request changes nothing.
6. One idempotency key creates at most one entry in a fund.

## Packages

- domain: ledger rules, plain Java with no Spring
- service: finds funds and investors, calls the domain
- api: controllers, request and response records, error handling

## How to work

- Stay within the current task. No extra features, layers, interfaces or dependencies.
- Out of scope: Docker, a database, login, Swagger pages and Lombok.
- Prefer the simplest code that a reader understands on first pass.
- Clear names over comments. Comment only when the reason is not obvious, in one line.
- Test every rule and every rejected case. Do not test getters or the framework.
- Name each test after the rule it proves, such as
  rejectsTransferWhenSenderHasTooFewUnits.
- Never log investor names or expose stack traces.
- This repository is public. Never add passwords, tokens, keys, .env files or personal
  documents. The app needs no secrets; if that changes, stop and ask.
- Run ./mvnw test before saying you are done.
- Do not commit. List the files changed and summarize key choices for review.
- If something is unclear or you disagree with the design, ask before coding.
