package com.fundledger.domain;

import java.util.Map;
import java.util.UUID;

public record LedgerSnapshot(long unissuedUnits, Map<UUID, Long> holdings) {
}
