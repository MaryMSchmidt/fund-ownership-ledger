package com.fundledger.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class FundLedgerConcurrencyTest {

	private static final int THREADS = 16;
	private static final int ROUNDS = 500;
	private static final UUID ALICE = UUID.randomUUID();

	private final ExecutorService executor = Executors.newFixedThreadPool(THREADS);

	@AfterEach
	void stopThreads() {
		executor.shutdownNow();
	}

	@Test
	void onlyOneOfManySimultaneousSalesOfAFullHoldingSucceeds() throws Exception {
		for (int round = 1; round <= ROUNDS; round++) {
			FundLedger ledger = fundWhereAliceHolds100Units();

			List<Boolean> sold = runTogether(thread -> sellAllToNewBuyer(ledger, "sale-" + thread));

			assertThat(Collections.frequency(sold, true)).as("successful sales in round %d", round).isEqualTo(1);
			assertThat(ledger.entries()).as("entries in round %d", round).hasSize(2);
		}
	}

	@Test
	void simultaneousTransfersWithTheSameKeyCreateOneEntry() throws Exception {
		UUID bob = UUID.randomUUID();
		for (int round = 1; round <= ROUNDS; round++) {
			FundLedger ledger = fundWhereAliceHolds100Units();

			// Alice can afford several transfers of 10, so only the key prevents duplicates.
			List<LedgerEntry> results = runTogether(thread -> ledger.transfer(ALICE, bob, 10, "same-key"));

			assertThat(ledger.entries()).as("entries in round %d", round).hasSize(2);
			assertThat(results).as("results in round %d", round).containsOnly(ledger.entries().getLast());
		}
	}

	private static boolean sellAllToNewBuyer(FundLedger ledger, String idempotencyKey) {
		try {
			ledger.transfer(ALICE, UUID.randomUUID(), 100, idempotencyKey);
			return true;
		} catch (InsufficientUnitsException e) {
			return false;
		}
	}

	private <T> List<T> runTogether(IntFunction<T> request) throws Exception {
		// Each thread waits here until all are ready, so the requests really overlap.
		CyclicBarrier start = new CyclicBarrier(THREADS);
		List<Callable<T>> tasks = new ArrayList<>();
		for (int i = 0; i < THREADS; i++) {
			int thread = i;
			tasks.add(() -> {
				start.await();
				return request.apply(thread);
			});
		}
		List<T> results = new ArrayList<>();
		for (Future<T> result : executor.invokeAll(tasks)) {
			results.add(result.get());
		}
		return results;
	}

	private static FundLedger fundWhereAliceHolds100Units() {
		FundLedger ledger = new FundLedger(UUID.randomUUID(), "Growth Fund", 100, Clock.systemUTC());
		ledger.issue(ALICE, 100, "issue-1");
		return ledger;
	}
}
