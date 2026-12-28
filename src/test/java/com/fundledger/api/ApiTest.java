package com.fundledger.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fundledger.service.OwnershipService;
import com.jayway.jsonpath.JsonPath;

@SpringBootTest
@AutoConfigureMockMvc
class ApiTest {

	private static final UUID UNKNOWN = UUID.randomUUID();

	@Autowired
	private MockMvc mvc;

	private String fundId;
	private String alice;
	private String bob;

	@BeforeEach
	void createFundAndInvestors() throws Exception {
		fundId = read(create("/funds", "{\"name\": \"Growth Fund\", \"totalUnits\": 100}"), "$.fundId");
		alice = read(create("/investors", "{\"name\": \"Alice\"}"), "$.id");
		bob = read(create("/investors", "{\"name\": \"Bob\"}"), "$.id");
	}

	@Test
	void recordsMovesAndShowsOwnershipAndHistory() throws Exception {
		issue(alice, "40", "issue-1").andExpect(status().isCreated())
				.andExpect(jsonPath("$.from").value("UNISSUED"));
		transfer(alice, bob, "25", "transfer-1").andExpect(status().isCreated())
				.andExpect(jsonPath("$.from").value(alice));

		mvc.perform(get("/funds/{id}/ownership", fundId))
				.andExpect(status().isOk())
				.andExpect(content().json("""
						{"fundId": "%s", "fundName": "Growth Fund", "totalUnits": 100, "unissuedUnits": 60,
						 "holders": [{"investorId": "%s", "name": "Bob", "units": 25},
						             {"investorId": "%s", "name": "Alice", "units": 15}]}
						""".formatted(fundId, bob, alice)));
		mvc.perform(get("/funds/{id}/entries", fundId))
				.andExpect(status().isOk())
				.andExpect(content().json("""
						[{"sequence": 1, "type": "ISSUANCE", "from": "UNISSUED", "to": "%s", "units": 40},
						 {"sequence": 2, "type": "TRANSFER", "from": "%s", "to": "%s", "units": 25}]
						""".formatted(alice, alice, bob)))
				.andExpect(jsonPath("$[0].recordedAt").exists());
	}

	@Test
	void responsesNeverIncludeTheIdempotencyKey() throws Exception {
		issue(alice, "40", "secret-key").andExpect(content().string(not(containsString("secret-key"))));
		transfer(alice, bob, "10", "secret-key-2").andExpect(content().string(not(containsString("secret-key"))));

		mvc.perform(get("/funds/{id}/entries", fundId))
				.andExpect(content().string(not(containsString("secret-key"))))
				.andExpect(content().string(not(containsString("idempotencyKey"))));
	}

	@Test
	void replayedKeyReturnsTheOriginalEntryWith201() throws Exception {
		String original = issue(alice, "40", "issue-1").andReturn().getResponse().getContentAsString();

		issue(alice, "40", "issue-1").andExpect(status().isCreated()).andExpect(content().json(original));

		assertEntryCount(1);
	}

	@Test
	void returns404ForUnknownFund() throws Exception {
		expectProblem(mvc.perform(get("/funds/{id}/ownership", UNKNOWN)), 404);
	}

	@Test
	void returns404ForUnknownInvestor() throws Exception {
		expectProblem(issue(UNKNOWN.toString(), "10", "issue-1"), 404);
	}

	@Test
	void returns409WhenThereAreNotEnoughUnits() throws Exception {
		expectProblem(issue(alice, "101", "issue-1"), 409);
	}

	@Test
	void returns409WhenKeyIsReusedWithDifferentDetails() throws Exception {
		issue(alice, "40", "issue-1");

		expectProblem(issue(alice, "41", "issue-1"), 409);
	}

	@Test
	void returns400WhenTheLedgerRejectsTheInput() throws Exception {
		issue(alice, "40", "issue-1");

		expectProblem(transfer(alice, alice, "10", "transfer-1"), 400);
	}

	@ParameterizedTest
	@ValueSource(strings = {"1.5", "\"10\"", "null", "0", "-1", "9223372036854775808"})
	void rejectsUnitsThatAreNotPositiveWholeJsonNumbers(String units) throws Exception {
		expectProblem(issue(alice, units, "issue-1"), 400);
		expectProblem(transfer(alice, bob, units, "transfer-1"), 400);
		expectProblem(create("/funds", "{\"name\": \"Fund\", \"totalUnits\": %s}".formatted(units)), 400);

		assertEntryCount(0);
	}

	@Test
	void rejectsMissingUnits() throws Exception {
		expectProblem(move("issuances", "{\"investorId\": \"%s\"}".formatted(alice), "issue-1"), 400);
		expectProblem(move("transfers",
				"{\"fromInvestorId\": \"%s\", \"toInvestorId\": \"%s\"}".formatted(alice, bob), "transfer-1"), 400);
		expectProblem(create("/funds", "{\"name\": \"Fund\"}"), 400);
	}

	@Test
	void rejectsMissingInvestorIds() throws Exception {
		expectProblem(move("issuances", "{\"units\": 10}", "issue-1"), 400);
		expectProblem(move("transfers", "{\"toInvestorId\": \"%s\", \"units\": 10}".formatted(bob), "transfer-1"), 400);
		expectProblem(move("transfers", "{\"fromInvestorId\": \"%s\", \"units\": 10}".formatted(alice), "transfer-1"), 400);
	}

	@Test
	void rejectsMissingBlankOrTooLongNames() throws Exception {
		String tooLong = "n".repeat(201);

		expectProblem(create("/investors", "{}"), 400);
		expectProblem(create("/investors", "{\"name\": \" \"}"), 400);
		expectProblem(create("/investors", "{\"name\": \"%s\"}".formatted(tooLong)), 400);
		expectProblem(create("/funds", "{\"totalUnits\": 100}"), 400);
		expectProblem(create("/funds", "{\"name\": \" \", \"totalUnits\": 100}"), 400);
		expectProblem(create("/funds", "{\"name\": \"%s\", \"totalUnits\": 100}".formatted(tooLong)), 400);
	}

	@Test
	void acceptsNamesOfExactly200Characters() throws Exception {
		String longest = "n".repeat(200);

		create("/investors", "{\"name\": \"%s\"}".formatted(longest)).andExpect(status().isCreated());
		create("/funds", "{\"name\": \"%s\", \"totalUnits\": 100}".formatted(longest)).andExpect(status().isCreated());
	}

	@Test
	void validationErrorNamesTheWrongField() throws Exception {
		ResultActions result = move("issuances", "{\"investorId\": \"%s\"}".formatted(alice), "issue-1");

		expectProblem(result, 400);
		result.andExpect(jsonPath("$.detail").value("units must not be null"));
	}

	@Test
	void validationErrorNamesEveryWrongFieldInOrder() throws Exception {
		ResultActions result = create("/funds", "{\"name\": \" \", \"totalUnits\": -5}");

		expectProblem(result, 400);
		result.andExpect(jsonPath("$.detail")
				.value("name must not be blank, totalUnits must be greater than 0"));
	}

	@Test
	void rejectsMissingIdempotencyKey() throws Exception {
		expectProblem(create("/funds/" + fundId + "/issuances",
				"{\"investorId\": \"%s\", \"units\": 10}".formatted(alice)), 400);
		expectProblem(create("/funds/" + fundId + "/transfers",
				"{\"fromInvestorId\": \"%s\", \"toInvestorId\": \"%s\", \"units\": 10}".formatted(alice, bob)), 400);
	}

	@Test
	void rejectsMalformedJson() throws Exception {
		expectProblem(create("/investors", "{\"name\": "), 400);
	}

	@Test
	void rejectsUnknownFieldAndRecordsNothing() throws Exception {
		expectProblem(move("issuances",
				"{\"investorId\": \"%s\", \"units\": 10, \"price\": 5}".formatted(alice), "issue-1"), 400);

		assertEntryCount(0);
	}

	@Test
	void rejectsRepeatedFieldAndRecordsNothing() throws Exception {
		expectProblem(move("issuances",
				"{\"investorId\": \"%s\", \"units\": 10, \"units\": 20}".formatted(alice), "issue-1"), 400);

		assertEntryCount(0);
	}

	@Test
	void rejectsUnsupportedAcceptHeaderAndRecordsNothing() throws Exception {
		issue(alice, "40", "issue-1");
		String before = entriesJson();

		expectProblem(mvc.perform(post("/funds/{id}/issuances", fundId)
				.header("Idempotency-Key", "issue-2")
				.accept(MediaType.APPLICATION_XML)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"investorId\": \"%s\", \"units\": 10}".formatted(alice))), 406);

		assertThat(entriesJson()).isEqualTo(before);
	}

	@Test
	void rejectsMalformedFundId() throws Exception {
		expectProblem(mvc.perform(get("/funds/not-a-uuid/ownership")), 400);
	}

	@Test
	void unexpectedErrorReturns500WithoutInternalDetails() throws Exception {
		OwnershipService broken = mock(OwnershipService.class);
		when(broken.createInvestor(any())).thenThrow(new IllegalStateException("internal detail"));
		MockMvc brokenApi = MockMvcBuilders.standaloneSetup(new InvestorController(broken))
				.setControllerAdvice(new ApiExceptionHandler())
				.build();

		ResultActions result = brokenApi.perform(post("/investors")
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"Alice\"}"));

		expectProblem(result, 500);
		result.andExpect(content().string(not(containsString("internal detail"))))
				.andExpect(content().string(not(containsString("IllegalStateException"))));
	}

	private ResultActions create(String path, String json) throws Exception {
		return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions issue(String investorId, String units, String key) throws Exception {
		return move("issuances", "{\"investorId\": \"%s\", \"units\": %s}".formatted(investorId, units), key);
	}

	private ResultActions transfer(String from, String to, String units, String key) throws Exception {
		return move("transfers", "{\"fromInvestorId\": \"%s\", \"toInvestorId\": \"%s\", \"units\": %s}"
				.formatted(from, to, units), key);
	}

	private ResultActions move(String type, String json, String key) throws Exception {
		return mvc.perform(post("/funds/{id}/{type}", fundId, type)
				.header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private String entriesJson() throws Exception {
		return mvc.perform(get("/funds/{id}/entries", fundId)).andReturn().getResponse().getContentAsString();
	}

	private void assertEntryCount(int expected) throws Exception {
		mvc.perform(get("/funds/{id}/entries", fundId)).andExpect(jsonPath("$.length()").value(expected));
	}

	private static void expectProblem(ResultActions result, int expectedStatus) throws Exception {
		result.andExpect(status().is(expectedStatus))
				.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(expectedStatus));
	}

	private static String read(ResultActions result, String path) throws Exception {
		result.andExpect(status().isCreated());
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}
}
