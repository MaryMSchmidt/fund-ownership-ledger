# Design intent

## 1. Interpretation and scope

This system answers two questions: who owns the fund now, and how it got that way. I treated it as a record people have to trust, so I put correctness and history ahead of extra features. A small JSON API covers funds, investors, issuances (the fund sells units), transfers between investors, current ownership and full history.

I left out a database, login, UI and deployment because the brief says they aren't needed. To protect the core, I also left out prices, percentages, approvals, backdating and past-date ownership.

I assumed:

- Units are whole, and a fund's total never changes.
- Transfers are agreed elsewhere before they are recorded.
- Investors must be registered first, so a mistyped ID can't create an owner who doesn't exist.
- Entries store when they were recorded, not when the sale took effect. A late entry could invalidate a later sale, so every later day would need rechecking.

I used Java 21 and Spring Boot, the backend stack I know best. This is the MVP: it covers everything the brief asks for at minimum, written so the next steps are feasible. Planning and testing took extra time on top of the suggested 2–3 hours.

## 2. Data model and invariants

A fund has a fixed total and an ordered list of entries. An entry records its sequence, type, sender, receiver, units, time and idempotency key, which the caller sends so a retry can be recognized. Holdings are calculated by replaying entries, never stored.

Every entry moves units between holders. Unsold units belong to a reserved holder, UNISSUED, which starts with the whole total.

1. **Holdings plus unissued units equal the total.** Each entry takes from one holder exactly what it gives another.
2. **Nothing goes below zero.** The sender must hold enough units, UNISSUED included.
3. **Entries are only added.** They are immutable, there is no edit or delete, and callers get a copy.
4. **Every entry moves at least one unit to a registered investor.** The ledger checks units; the service checks investors.
5. **A rejected request changes nothing.** Adding the entry is the only change, and it comes last.
6. **One key creates at most one entry in a fund.** The same details return the original entry; different details are rejected.

The key lookup, balance check and new entry happen under one lock per fund, which reads also use, so simultaneous requests can't break these rules.

## 3. Key decisions

| Decision | Alternative | Why | Cost |
|---|---|---|---|
| Calculate holdings | Store balances | History and balances can't drift apart | Slows as history grows |
| Require an idempotency key | Trust clients not to resend | A retry can't move units twice | Clients must create and keep a key |
| One lock per fund | One global lock, or database transactions | Correct under load; funds stay independent | Only works with one copy of the app |
| Unissued units as a holder | Blank sender | One rule covers issuances and transfers | Must be hidden from investor lists and requests |

I would defend idempotency keys hardest, because I want to make sure no retry can mess up the ledger history. The key is checked before the balance; otherwise, retrying a sale of a whole holding would fail even though it had worked.

## 4. Verification

| Rule | Main tests |
|---|---|
| 1. Total adds up | `randomMovesKeepTheTotalAndNeverGoNegative` |
| 2. Nothing below zero | `rejectsTransferringOneMoreThanTheSenderHolds`, `onlyOneOfManySimultaneousSalesOfAFullHoldingSucceeds` |
| 3. Entries only added | `returnedEntriesCannotBeModified` (the rest is by design) |
| 4. At least one unit, registered investor | `rejectsTransferringFewerThanOneUnit`, `rejectsTransferToUnknownBuyer` |
| 5. Rejection changes nothing | `rejectsIssuingOneMoreThanTheRemainingUnits`, `rejectsTransferToSelf` |
| 6. One key, one entry | `retriedTransferOfAFullHoldingSucceeds`, `simultaneousTransfersWithTheSameKeyCreateOneEntry` |

There are 92 automated tests. The random test makes 500 moves with a fixed seed, 269 accepted and 231 rejected, and checks rules 1 and 2 after every move.

Before the lock was added, the simultaneous-sales test failed in 3 of 3 runs because one thread read the list while another was adding to it. Claude Code also broke scratch copies on purpose. With a thread-safe list but no lock, one round sold the same 100 units 10 times. With the key and balance checks reversed, two retry tests failed.

By hand, I ran the README walkthrough against expected results AI had worked out, and sent API requests against totals I worked out myself.

## 5. AI usage

I set the approach: small steps, a branch for each, simple code, no extras, and tests for every rule. Claude helped plan the scope and design, and Claude Code wrote the code. After most steps I asked it to critique its own work, then decided what to change before committing. I read most of the code myself, focusing on the ownership rules, and relied on tests and familiarity for the more routine parts. I also ran the API by hand.

Four places where I changed course. Claude suggested the checks behind the last three in a separate planning chat; I had Claude Code run them and decided what to change.

- **Unissued units.** The AI's design gave issuances a blank sender. I compared it with notes from an earlier AI brainstorming session and had it changed.
- **The random test.** Only 4 of 224 transfers tried to oversell. I asked for that count and had the test rebalanced. Now 129 of 398 do.
- **A misleading test.** Claude Code said a test proved ownership comes from one locked read, based on a single failing run. I asked it to break the code and repeat the test. Run alone, the test caught the bugs in 1 of 12 runs. I had it repeat 20 rounds per run, and it then caught them in 12 of 12.
- **A final review.** A fresh session found that asking for an XML reply returned an error after the units had already been issued. I had it fixed and tested.

## 6. What comes next

1. **A restart loses everything.** This breaks first. Next: a database with insert-only entries and a unique constraint on fund and key.
2. **The lock fails with several copies of the app.** Next: lock the fund's row in a database transaction.
3. **Long histories get slow**, because every read and write replays them. Next: snapshots checked against the entries.

The first feature I would add is reversal entries, because a wrong issuance can't be corrected today. Tax and distributions need ownership as of a date. Retrying a request to create a fund or investor makes a second one. Real use needs login, permissions and a record of who made each entry.
