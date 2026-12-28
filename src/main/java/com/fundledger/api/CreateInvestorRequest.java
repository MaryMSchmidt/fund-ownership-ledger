package com.fundledger.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateInvestorRequest(@NotBlank @Size(max = 200) String name) {
}
