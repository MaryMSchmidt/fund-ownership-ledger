package com.fundledger.api;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.fundledger.service.Ownership;
import com.fundledger.service.OwnershipService;

import jakarta.validation.Valid;

@RestController
@RequestMapping(path = "/funds", produces = MediaType.APPLICATION_JSON_VALUE)
public class FundController {

	private static final String IDEMPOTENCY_KEY = "Idempotency-Key";

	private final OwnershipService service;

	public FundController(OwnershipService service) {
		this.service = service;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public Ownership createFund(@Valid @RequestBody CreateFundRequest request) {
		return service.createFund(request.name(), request.totalUnits());
	}

	@GetMapping("/{fundId}/ownership")
	public Ownership ownership(@PathVariable UUID fundId) {
		return service.ownership(fundId);
	}

	@PostMapping("/{fundId}/issuances")
	@ResponseStatus(HttpStatus.CREATED)
	public EntryResponse issue(
			@PathVariable UUID fundId,
			@RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
			@Valid @RequestBody IssuanceRequest request) {
		return EntryResponse.of(
				service.issue(fundId, request.investorId(), request.units(), idempotencyKey));
	}

	@PostMapping("/{fundId}/transfers")
	@ResponseStatus(HttpStatus.CREATED)
	public EntryResponse transfer(
			@PathVariable UUID fundId,
			@RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
			@Valid @RequestBody TransferRequest request) {
		return EntryResponse.of(service.transfer(
				fundId, request.fromInvestorId(), request.toInvestorId(), request.units(), idempotencyKey));
	}

	@GetMapping("/{fundId}/entries")
	public List<EntryResponse> entries(@PathVariable UUID fundId) {
		return service.entries(fundId).stream().map(EntryResponse::of).toList();
	}
}
