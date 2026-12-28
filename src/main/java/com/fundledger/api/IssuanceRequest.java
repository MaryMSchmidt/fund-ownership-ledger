package com.fundledger.api;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record IssuanceRequest(@NotNull UUID investorId, @NotNull @Positive Long units) {
}
