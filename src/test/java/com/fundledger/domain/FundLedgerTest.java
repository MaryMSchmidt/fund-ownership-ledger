package com.fundledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class FundLedgerTest {

	private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
	private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private static final UUID ALICE = UUID.randomUUID();
	private static final UUID BOB = UUID.randomUUID();
	private static final UUID CAROL = UUID.randomUUID();

	private final FundLedger ledger = fundWithUnits(100);

	@Test
	void newFundIsFullyUnissued() {
		assertThat(ledger.unissuedUnits()).isEqualTo(100);
		assertThat(ledger.holdings()).isEmpty();
		assertThat(ledger.entries()).isEmpty();
	}

	@Test
	void issuingUpdatesHoldingsAndUnissuedUnits() {
		ledger.issue(ALICE, 30);
		ledger.issue(BOB, 20);

		assertThat(ledger.holdings()).isEqualTo(Map.of(ALICE, 30L, BOB, 20L));
		assertThat(ledger.unissuedUnits()).isEqualTo(50);
	}

	@Test
	void issuancesToTheSameInvestorAddUp() {
		ledger.issue(ALICE, 30);
		ledger.issue(ALICE, 20);

		assertThat(ledger.holdings()).isEqualTo(Map.of(ALICE, 50L));
	}

	@Test
	void recordsIssuancesInSequenceStartingAtOne() {
		ledger.issue(ALICE, 30);
		ledger.issue(BOB, 20);

		assertThat(ledger.entries()).containsExactly(
				new LedgerEntry(1, EntryType.ISSUANCE, FundLedger.UNISSUED, ALICE, 30, NOW),
				new LedgerEntry(2, EntryType.ISSUANCE, FundLedger.UNISSUED, BOB, 20, NOW));
	}

	@Test
	void issuanceRecordsUnissuedAsTheSender() {
		ledger.issue(ALICE, 30);

		assertThat(ledger.entries().getFirst().fromHolderId()).isEqualTo(FundLedger.UNISSUED);
	}

	@Test
	void holdingsNeverIncludeUnissued() {
		assertThat(ledger.holdings()).doesNotContainKey(FundLedger.UNISSUED);

		ledger.issue(ALICE, 30);
		assertThat(ledger.holdings()).doesNotContainKey(FundLedger.UNISSUED);

		ledger.issue(BOB, 70);
		assertThat(ledger.holdings()).doesNotContainKey(FundLedger.UNISSUED);
	}

	@Test
	void issuesExactlyTheRemainingUnits() {
		ledger.issue(ALICE, 60);
		ledger.issue(BOB, 40);

		assertThat(ledger.unissuedUnits()).isZero();
	}

	@Test
	void rejectsIssuingOneMoreThanTheRemainingUnits() {
		ledger.issue(ALICE, 60);
		List<LedgerEntry> before = ledger.entries();

		assertThatThrownBy(() -> ledger.issue(BOB, 41)).isInstanceOf(InsufficientUnitsException.class);

		assertThat(ledger.entries()).isEqualTo(before);
	}

	@Test
	void insufficientUnitsErrorDoesNotRevealTheBalance() {
		ledger.issue(ALICE, 40);

		assertThatThrownBy(() -> ledger.issue(BOB, 61))
				.isInstanceOf(InsufficientUnitsException.class)
				.hasMessage("Not enough units available");
	}

	@ParameterizedTest
	@ValueSource(longs = {0, -1, Long.MIN_VALUE})
	void rejectsIssuingFewerThanOneUnit(long units) {
		assertThatThrownBy(() -> ledger.issue(ALICE, units)).isInstanceOf(InvalidLedgerInputException.class);

		assertThat(ledger.entries()).isEmpty();
	}

	@Test
	void rejectsIssuingMaxLongUnitsWithoutOverflowing() {
		ledger.issue(ALICE, 1);
		List<LedgerEntry> before = ledger.entries();

		assertThatThrownBy(() -> ledger.issue(BOB, Long.MAX_VALUE)).isInstanceOf(InsufficientUnitsException.class);

		assertThat(ledger.entries()).isEqualTo(before);
	}

	@Test
	void rejectsIssuingToNoInvestor() {
		assertThatThrownBy(() -> ledger.issue(null, 10)).isInstanceOf(InvalidLedgerInputException.class);

		assertThat(ledger.entries()).isEmpty();
	}

	@Test
	void rejectsIssuingToUnissued() {
		assertThatThrownBy(() -> ledger.issue(FundLedger.UNISSUED, 10))
				.isInstanceOf(InvalidLedgerInputException.class);

		assertThat(ledger.entries()).isEmpty();
	}

	@Test
	void transferMovesPartOfAHolding() {
		ledger.issue(ALICE, 30);

		ledger.transfer(ALICE, BOB, 10);

		assertThat(ledger.holdings()).isEqualTo(Map.of(ALICE, 20L, BOB, 10L));
		assertThat(ledger.unissuedUnits()).isEqualTo(70);
		assertThat(ledger.entries().getLast())
				.isEqualTo(new LedgerEntry(2, EntryType.TRANSFER, ALICE, BOB, 10, NOW));
	}

	@Test
	void investorWhoTransfersEverythingLeavesHoldings() {
		ledger.issue(ALICE, 30);

		ledger.transfer(ALICE, BOB, 30);

		assertThat(ledger.holdings()).isEqualTo(Map.of(BOB, 30L));
	}

	@Test
	void receivedUnitsCanBeTransferredOn() {
		ledger.issue(ALICE, 30);

		ledger.transfer(ALICE, BOB, 20);
		ledger.transfer(BOB, CAROL, 15);

		assertThat(ledger.holdings()).isEqualTo(Map.of(ALICE, 10L, BOB, 5L, CAROL, 15L));
	}

	@Test
	void rejectsTransferringOneMoreThanTheSenderHolds() {
		ledger.issue(ALICE, 30);

		assertTransferRejected(ALICE, BOB, 31, InsufficientUnitsException.class);
	}

	@Test
	void rejectsTransferWhenSenderHasNoUnits() {
		ledger.issue(ALICE, 30);

		assertTransferRejected(BOB, ALICE, 1, InsufficientUnitsException.class);
	}

	@ParameterizedTest
	@ValueSource(longs = {0, -1, Long.MIN_VALUE})
	void rejectsTransferringFewerThanOneUnit(long units) {
		ledger.issue(ALICE, 30);
		ledger.issue(BOB, 30);

		assertTransferRejected(ALICE, BOB, units, InvalidLedgerInputException.class);
	}

	@Test
	void rejectsTransferToSelf() {
		ledger.issue(ALICE, 30);

		assertTransferRejected(ALICE, ALICE, 10, InvalidLedgerInputException.class);
	}

	@Test
	void rejectsTransferFromOrToUnissued() {
		ledger.issue(ALICE, 30);

		assertTransferRejected(FundLedger.UNISSUED, ALICE, 10, InvalidLedgerInputException.class);
		assertTransferRejected(ALICE, FundLedger.UNISSUED, 10, InvalidLedgerInputException.class);
	}

	@Test
	void rejectsTransferWithoutBothInvestors() {
		ledger.issue(ALICE, 30);

		assertTransferRejected(null, ALICE, 10, InvalidLedgerInputException.class);
		assertTransferRejected(ALICE, null, 10, InvalidLedgerInputException.class);
	}

	@Test
	void randomMovesKeepTheTotalAndNeverGoNegative() {
		FundLedger fund = fundWithUnits(10_000);
		// With 20 investors, picking UNISSUED or the same investor twice is rare.
		List<UUID> holders = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			holders.add(UUID.randomUUID());
		}
		holders.add(FundLedger.UNISSUED);
		Random random = new Random(42);
		int rejected = 0;

		for (int step = 1; step <= 500; step++) {
			UUID from = holders.get(random.nextInt(holders.size()));
			UUID to = holders.get(random.nextInt(holders.size()));
			long units = random.nextLong(-10, 300);
			List<LedgerEntry> before = fund.entries();
			try {
				boolean isIssuance = random.nextInt(4) == 0;
				if (isIssuance) {
					fund.issue(to, units);
				} else {
					fund.transfer(from, to, units);
				}
			} catch (InvalidLedgerInputException | InsufficientUnitsException e) {
				rejected++;
				assertThat(fund.entries()).as("step %d", step).isEqualTo(before);
			}

			long held = fund.holdings().values().stream().mapToLong(Long::longValue).sum();
			assertThat(held + fund.unissuedUnits()).as("step %d", step).isEqualTo(10_000);
			assertThat(fund.unissuedUnits()).as("step %d", step).isNotNegative();
			assertThat(fund.holdings().values()).as("step %d", step).allMatch(holding -> holding > 0);
		}

		// Guards against a run where every move was accepted or every move was rejected.
		assertThat(rejected).isBetween(100, 400);
	}

	@Test
	void rejectsEntryWithoutBothHolders() {
		assertThatThrownBy(() -> new LedgerEntry(1, EntryType.ISSUANCE, null, ALICE, 10, NOW))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> new LedgerEntry(1, EntryType.ISSUANCE, FundLedger.UNISSUED, null, 10, NOW))
				.isInstanceOf(NullPointerException.class);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   "})
	void rejectsBlankFundName(String name) {
		assertThatThrownBy(() -> new FundLedger(UUID.randomUUID(), name, 100, CLOCK))
				.isInstanceOf(InvalidLedgerInputException.class);
	}

	@ParameterizedTest
	@ValueSource(longs = {0, -1})
	void rejectsFundWithFewerThanOneUnit(long totalUnits) {
		assertThatThrownBy(() -> fundWithUnits(totalUnits)).isInstanceOf(InvalidLedgerInputException.class);
	}

	@Test
	void returnedEntriesCannotBeModified() {
		ledger.issue(ALICE, 30);
		List<LedgerEntry> entries = ledger.entries();

		assertThatThrownBy(entries::clear).isInstanceOf(UnsupportedOperationException.class);

		assertThat(ledger.entries()).hasSize(1);
	}

	private void assertTransferRejected(
			UUID from, UUID to, long units, Class<? extends RuntimeException> expected) {
		List<LedgerEntry> before = ledger.entries();

		assertThatThrownBy(() -> ledger.transfer(from, to, units)).isInstanceOf(expected);

		assertThat(ledger.entries()).isEqualTo(before);
	}

	private static FundLedger fundWithUnits(long totalUnits) {
		return new FundLedger(UUID.randomUUID(), "Growth Fund", totalUnits, CLOCK);
	}
}
