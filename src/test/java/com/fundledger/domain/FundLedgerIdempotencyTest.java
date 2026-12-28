package com.fundledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class FundLedgerIdempotencyTest {

	private static final UUID ALICE = UUID.randomUUID();
	private static final UUID BOB = UUID.randomUUID();
	private static final UUID CAROL = UUID.randomUUID();

	private final FundLedger ledger = fundWithUnits(100);

	@Test
	void retriedIssuanceReturnsTheOriginalEntryAndAddsNothing() {
		LedgerEntry original = ledger.issue(ALICE, 30, "issue-1");
		LedgerEntry later = ledger.issue(BOB, 20, "issue-2");

		LedgerEntry retry = ledger.issue(ALICE, 30, "issue-1");

		assertThat(retry).isEqualTo(original);
		assertThat(ledger.entries()).containsExactly(original, later);
	}

	@Test
	void retriedTransferReturnsTheOriginalEntryAndAddsNothing() {
		LedgerEntry issuance = ledger.issue(ALICE, 30, "issue-1");
		LedgerEntry original = ledger.transfer(ALICE, BOB, 10, "transfer-1");
		LedgerEntry later = ledger.transfer(ALICE, CAROL, 5, "transfer-2");

		LedgerEntry retry = ledger.transfer(ALICE, BOB, 10, "transfer-1");

		assertThat(retry).isEqualTo(original);
		assertThat(ledger.entries()).containsExactly(issuance, original, later);
	}

	@Test
	void retriedIssuanceOfAllRemainingUnitsSucceeds() {
		LedgerEntry original = ledger.issue(ALICE, 100, "issue-1");

		assertThat(ledger.issue(ALICE, 100, "issue-1")).isEqualTo(original);
		assertThat(ledger.holdings()).isEqualTo(Map.of(ALICE, 100L));
	}

	@Test
	void retriedTransferOfAFullHoldingSucceeds() {
		ledger.issue(ALICE, 30, "issue-1");
		LedgerEntry original = ledger.transfer(ALICE, BOB, 30, "transfer-1");

		assertThat(ledger.transfer(ALICE, BOB, 30, "transfer-1")).isEqualTo(original);
		assertThat(ledger.holdings()).isEqualTo(Map.of(BOB, 30L));
	}

	@Test
	void rejectsIssuanceKeyReusedWithDifferentDetails() {
		ledger.issue(ALICE, 30, "issue-1");

		assertConflict(() -> ledger.issue(BOB, 30, "issue-1"));
		assertConflict(() -> ledger.issue(ALICE, 31, "issue-1"));
	}

	@Test
	void rejectsTransferKeyReusedWithDifferentDetails() {
		ledger.issue(ALICE, 30, "issue-1");
		ledger.issue(CAROL, 30, "issue-2");
		ledger.transfer(ALICE, BOB, 10, "transfer-1");

		assertConflict(() -> ledger.transfer(CAROL, BOB, 10, "transfer-1"));
		assertConflict(() -> ledger.transfer(ALICE, CAROL, 10, "transfer-1"));
		assertConflict(() -> ledger.transfer(ALICE, BOB, 11, "transfer-1"));
	}

	@Test
	void rejectsKeyReusedForADifferentType() {
		ledger.issue(ALICE, 30, "issue-1");
		ledger.transfer(ALICE, BOB, 10, "transfer-1");

		assertConflict(() -> ledger.transfer(BOB, ALICE, 10, "issue-1"));
		assertConflict(() -> ledger.issue(BOB, 10, "transfer-1"));
	}

	@Test
	void rejectedIssuanceDoesNotUseUpItsKey() {
		assertThatThrownBy(() -> ledger.issue(ALICE, 101, "issue-1")).isInstanceOf(InsufficientUnitsException.class);

		ledger.issue(ALICE, 100, "issue-1");

		assertThat(ledger.holdings()).isEqualTo(Map.of(ALICE, 100L));
	}

	@Test
	void rejectedTransferDoesNotUseUpItsKey() {
		assertThatThrownBy(() -> ledger.transfer(ALICE, BOB, 10, "transfer-1"))
				.isInstanceOf(InsufficientUnitsException.class);
		ledger.issue(ALICE, 30, "issue-1");

		ledger.transfer(ALICE, BOB, 10, "transfer-1");

		assertThat(ledger.holdings()).isEqualTo(Map.of(ALICE, 20L, BOB, 10L));
	}

	@Test
	void sameKeyCreatesOneEntryInEachFund() {
		FundLedger otherFund = fundWithUnits(100);

		ledger.issue(ALICE, 30, "same-key");
		otherFund.issue(BOB, 20, "same-key");

		assertThat(ledger.holdings()).isEqualTo(Map.of(ALICE, 30L));
		assertThat(otherFund.holdings()).isEqualTo(Map.of(BOB, 20L));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   "})
	void rejectsBlankKey(String key) {
		assertKeyRejected(key);
	}

	@Test
	void rejectsKeyOver100Characters() {
		assertKeyRejected("k".repeat(101));
	}

	@Test
	void acceptsKeyOfExactly100Characters() {
		ledger.issue(ALICE, 30, "k".repeat(100));

		assertThat(ledger.entries()).hasSize(1);
	}

	private void assertKeyRejected(String key) {
		ledger.issue(ALICE, 30, "issue-1");

		assertRejected(() -> ledger.issue(ALICE, 10, key), InvalidLedgerInputException.class);
		assertRejected(() -> ledger.transfer(ALICE, BOB, 10, key), InvalidLedgerInputException.class);
	}

	private void assertConflict(ThrowingCallable request) {
		assertRejected(request, IdempotencyConflictException.class);
	}

	private void assertRejected(ThrowingCallable request, Class<? extends RuntimeException> expected) {
		List<LedgerEntry> before = ledger.entries();

		assertThatThrownBy(request).isInstanceOf(expected);

		assertThat(ledger.entries()).isEqualTo(before);
	}

	private static FundLedger fundWithUnits(long totalUnits) {
		return new FundLedger(UUID.randomUUID(), "Growth Fund", totalUnits, Clock.systemUTC());
	}
}
