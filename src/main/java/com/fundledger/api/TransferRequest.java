package com.fundledger.api;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record TransferRequest(
		@NotNull UUID fromInvestorId, @NotNull UUID toInvestorId, @NotNull @Positive Long units) {
}
