package com.fundledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.fundledger.domain.LedgerEntry;
import com.fundledger.service.Ownership.Holder;

class OwnershipServiceTest {

	private static final UUID UNKNOWN = UUID.randomUUID();

	private final OwnershipService service = new OwnershipService(Clock.systemUTC());
	private final UUID fundId = service.createFund("Growth Fund", 100).fundId();
	private final UUID alice = service.createInvestor("Alice").id();
	private final UUID bob = service.createInvestor("Bob").id();

	@Test
	void newFundHasNoHoldersAndAllUnitsUnissued() {
		assertThat(service.createFund("Income Fund", 500))
				.usingRecursiveComparison().ignoringFields("fundId")
				.isEqualTo(new Ownership(null, "Income Fund", 500, 500, List.of()));
	}

	@Test
	void ownershipListsHoldersWithNamesFromLargestToSmallest() {
		service.issue(fundId, alice, 40, "issue-1");
		service.issue(fundId, bob, 30, "issue-2");
		service.transfer(fundId, alice, bob, 15, "transfer-1");

		assertThat(service.ownership(fundId)).isEqualTo(new Ownership(fundId, "Growth Fund", 100, 30,
				List.of(new Holder(bob, "Bob", 45), new Holder(alice, "Alice", 25))));
	}

	@Test
	void holdersWithEqualUnitsAreOrderedById() {
		List<UUID> investorIds = Stream.generate(() -> service.createInvestor("Investor").id()).limit(10).toList();
		investorIds.forEach(id -> service.issue(fundId, id, 5, "issue-" + id));

		assertThat(service.ownership(fundId).holders()).extracting(Holder::investorId)
				.containsExactlyElementsOf(
						investorIds.stream().sorted(Comparator.comparing(UUID::toString)).toList());
	}

	@Test
	void fundsStayIndependent() {
		UUID otherFundId = service.createFund("Income Fund", 200).fundId();

		LedgerEntry entry = service.issue(fundId, alice, 40, "issue-1");
		LedgerEntry otherEntry = service.issue(otherFundId, bob, 150, "issue-1");

		assertThat(service.entries(fundId)).containsExactly(entry);
		assertThat(service.entries(otherFundId)).containsExactly(otherEntry);
		assertThat(service.ownership(fundId).unissuedUnits()).isEqualTo(60);
		assertThat(service.ownership(otherFundId).unissuedUnits()).isEqualTo(50);
	}

	@Test
	void rejectsUnknownFund() {
		assertNotFound(() -> service.issue(UNKNOWN, alice, 10, "issue-1"), "Fund not found");
		assertNotFound(() -> service.transfer(UNKNOWN, alice, bob, 10, "transfer-1"), "Fund not found");
		assertNotFound(() -> service.ownership(UNKNOWN), "Fund not found");
		assertNotFound(() -> service.entries(UNKNOWN), "Fund not found");
	}

	@Test
	void rejectsIssuanceToUnknownInvestor() {
		assertNotFound(() -> service.issue(fundId, UNKNOWN, 10, "issue-1"), "Investor not found");

		assertThat(service.entries(fundId)).isEmpty();
	}

	@Test
	void rejectsTransferToUnknownBuyer() {
		LedgerEntry issuance = service.issue(fundId, alice, 40, "issue-1");

		assertNotFound(() -> service.transfer(fundId, alice, UNKNOWN, 10, "transfer-1"), "Investor not found");

		assertThat(service.entries(fundId)).containsExactly(issuance);
	}

	@Test
	void rejectsTransferFromUnknownSeller() {
		LedgerEntry issuance = service.issue(fundId, alice, 40, "issue-1");

		assertNotFound(() -> service.transfer(fundId, UNKNOWN, bob, 10, "transfer-1"), "Investor not found");

		assertThat(service.entries(fundId)).containsExactly(issuance);
	}

	@Test
	@Timeout(10)
	void ownershipAddsUpToTheTotalDuringSimultaneousWrites() throws Exception {
		// One round can miss a write landing mid-read, so repeat.
		for (int round = 1; round <= 20; round++) {
			UUID busyFundId = service.createFund("Busy Fund", 1000).fundId();
			Thread writer = Thread.ofPlatform().daemon().start(() -> {
				for (int i = 0; i < 1000; i++) {
					service.issue(busyFundId, alice, 1, "issue-" + i);
				}
			});

			while (writer.isAlive()) {
				Ownership ownership = service.ownership(busyFundId);
				long held = ownership.holders().stream().mapToLong(Holder::units).sum();
				assertThat(held + ownership.unissuedUnits()).as("round %d", round).isEqualTo(1000);
			}

			assertThat(service.ownership(busyFundId).unissuedUnits()).isZero();
		}
	}

	private static void assertNotFound(ThrowingCallable request, String message) {
		assertThatThrownBy(request).isInstanceOf(NotFoundException.class).hasMessage(message);
	}
}
