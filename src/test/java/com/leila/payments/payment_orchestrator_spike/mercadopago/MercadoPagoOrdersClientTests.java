package com.leila.payments.payment_orchestrator_spike.mercadopago;

import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

@ExtendWith(OutputCaptureExtension.class)
class MercadoPagoOrdersClientTests {

	private static final UUID KEY = UUID.fromString("0d5020ed-1af6-469c-ae06-c3bec19954bb");
	private static final String TOKEN = "sensitive-card-token";
	private static final String EMAIL = "sensitive@example.com";
	private static final String IDENTIFICATION = "12345678";

	private MockRestServiceServer server;
	private MercadoPagoClient client;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl(MercadoPagoConfiguration.BASE_URL);
		server = MockRestServiceServer.bindTo(builder).build();
		client = new MercadoPagoClient(builder.build(), new MercadoPagoProperties("fake-test-token"), new ObjectMapper());
	}

	@AfterEach
	void verifyRequests() {
		server.verify();
	}

	@Test
	void sendsDeterministicRequestAndCanRepeatItExactly() {
		String expectedBody = expectedBody();
		expectOrder(expectedBody).andRespond(withStatus(HttpStatus.CREATED)
				.contentType(MediaType.APPLICATION_JSON).body(approvedResponse()));
		expectOrder(expectedBody).andRespond(withStatus(HttpStatus.CREATED)
				.contentType(MediaType.APPLICATION_JSON).body(approvedResponse()));

		OrderClientResult first = client.createOrder(KEY, input());
		OrderClientResult repeated = client.createOrder(KEY, input());

		assertThat(first.httpStatus()).isEqualTo(HttpStatus.CREATED);
		assertThat(first.body()).isEqualTo(repeated.body());
		assertThat(first.body().externalReference()).isEqualTo("spike_" + KEY);
		assertThat(first.body().orderCreation()).isEqualTo(CreationOutcome.CREATED);
		assertThat(first.body().paymentApproval()).isEqualTo(PaymentApproval.APPROVED);
	}

	@Test
	void preservesSafeFieldsFromFailedTransactionOnHttp402() {
		expectOrder(expectedBody()).andRespond(withStatus(HttpStatus.PAYMENT_REQUIRED)
				.contentType(MediaType.APPLICATION_JSON)
				.body("""
						{"id":"ORD_TEST","status":"processed","status_detail":"failed",
						 "errors":[{"code":"failed","message":"%s"}],
						 "transactions":{"payments":[{"id":"PAY_TEST","status":"failed",
						 "status_detail":"cc_rejected_other_reason","payment_method":{"token":"%s"}}]}}
						""".formatted(EMAIL, TOKEN)));

		OrderClientResult result = client.createOrder(KEY, input());

		assertThat(result.httpStatus()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
		assertThat(result.body().orderCreation()).isEqualTo(CreationOutcome.CREATED);
		assertThat(result.body().paymentApproval()).isEqualTo(PaymentApproval.FAILED);
		assertThat(result.body().order().id()).isEqualTo("ORD_TEST");
		assertThat(result.body().payment().id()).isEqualTo("PAY_TEST");
		assertThat(result.body().errorCodes()).containsExactly("failed");
		assertThat(result.body().toString()).doesNotContain(TOKEN, EMAIL, IDENTIFICATION);
	}

	@Test
	void reportsLostResponseAsUnknownRatherThanRejected(CapturedOutput output) {
		expectOrder(expectedBody()).andRespond(withException(new SocketTimeoutException(TOKEN)));

		OrderClientResult result = client.createOrder(KEY, input());

		assertThat(result.httpStatus()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
		assertThat(result.body().orderCreation()).isEqualTo(CreationOutcome.UNKNOWN);
		assertThat(result.body().paymentApproval()).isEqualTo(PaymentApproval.UNKNOWN);
		assertThat(result.body().errorCodes()).containsExactly("timeout");
		assertThat(result.body().toString()).doesNotContain(TOKEN);
		assertThat(output.getAll()).contains("WARN", "[MP][START]", "[MP][ERROR]", "errorCode=timeout", "elapsedMs=")
				.doesNotContain(TOKEN, "SocketTimeoutException", "httpStatus=504");
	}

	@Test
	void logsCommunicationFailureWithoutTheException(CapturedOutput output) {
		expectOrder(expectedBody()).andRespond(withException(new ConnectException(EMAIL + " " + TOKEN)));

		client.createOrder(KEY, input());

		assertThat(output.getAll()).contains("ERROR", "[MP][START]", "[MP][ERROR]",
				"errorCode=response_unavailable", "endpoint=/v1/orders")
				.doesNotContain(EMAIL, TOKEN, "ConnectException", "httpStatus=502", "fake-test-token");
	}

	@Test
	void logsOnlySelectedResponseFields(CapturedOutput output) {
		expectOrder(expectedBody()).andRespond(withStatus(HttpStatus.PAYMENT_REQUIRED)
				.contentType(MediaType.APPLICATION_JSON)
				.body("""
						{"id":"ORD_TEST","status":"processed","status_detail":"%s","code":"fake-test-token",
						 "errors":[{"code":"failed","message":"%s"},{"code":"%s"},{"code":"%s"}],
						 "transactions":{"payments":[{"id":"PAY_TEST","status":"failed",
						 "payment_method":{"token":"%s"}}]}}
						""".formatted(IDENTIFICATION, EMAIL, TOKEN, IDENTIFICATION, TOKEN)));

		client.createOrder(KEY, input());

		assertThat(output.getAll()).contains("INFO", "WARN", "[MP][START]", "[MP][RESPONSE]",
				"method=POST", "endpoint=/v1/orders",
						"externalReference=spike_" + KEY, "amount=100.00", "httpStatus=402", "elapsedMs=",
						"orderId=ORD_TEST", "orderStatus=processed", "paymentId=PAY_TEST",
						"paymentStatus=failed", "errorCodes=[failed]")
				.doesNotContain("fake-test-token", TOKEN, EMAIL, IDENTIFICATION, "Authorization", "payment_method");
	}

	@Test
	void treatsIdempotencyConflictWithoutIdentifiersAsUnknown() {
		expectOrder(expectedBody()).andRespond(withStatus(HttpStatus.CONFLICT)
				.contentType(MediaType.APPLICATION_JSON)
				.body("{\"code\":\"idempotency_key_already_used\"}"));

		OrderClientResult result = client.createOrder(KEY, input());

		assertThat(result.body().orderCreation()).isEqualTo(CreationOutcome.UNKNOWN);
		assertThat(result.body().paymentApproval()).isEqualTo(PaymentApproval.UNKNOWN);
		assertThat(result.body().errorCodes()).containsExactly("idempotency_key_already_used");
	}

	@Test
	void redactsInputDtos() {
		assertThat(input().toString()).doesNotContain(TOKEN, EMAIL, IDENTIFICATION).contains("<redactado>");
		assertThat(input().payer().toString()).doesNotContain(EMAIL, IDENTIFICATION).contains("<redactado>");
		assertThat(input().payer().identification().toString()).doesNotContain(IDENTIFICATION).contains("<redactado>");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"201 | {} | UNKNOWN",
			"201 | {\"id\":42,\"transactions\":{\"payments\":{}}} | UNKNOWN",
			"402 | {} | UNKNOWN",
			"402 | {\"code\":\"unexpected_error\"} | UNKNOWN",
			"500 | {\"code\":\"failed\"} | UNKNOWN",
			"400 | {\"errors\":[{\"code\":\"required_properties\"}]} | NOT_CREATED",
			"400 | {\"code\":\"unrecognized_error\"} | UNKNOWN",
			"423 | {\"code\":\"resource_locked\"} | UNKNOWN",
			"429 | {\"code\":\"too_many_requests\"} | UNKNOWN",
			"500 | {\"code\":\"internal_error\"} | UNKNOWN"
	})
	void classifiesCreationWithoutAnOrderId(int status, String body, CreationOutcome expected) {
		expectOrder(expectedBody()).andRespond(withStatus(HttpStatus.valueOf(status))
				.contentType(MediaType.APPLICATION_JSON).body(body));

		OrderClientResult result = client.createOrder(KEY, input());
		assertThat(result.httpStatus().value()).isEqualTo(status);
		assertThat(result.body().orderCreation()).isEqualTo(expected);
		assertThat(result.body().order().id()).isNull();
		assertThat(result.body().paymentApproval()).isEqualTo(PaymentApproval.UNKNOWN);
	}

	@ParameterizedTest
	@ValueSource(strings = {"{\"errors\":[{\"code\":\"failed\"}]}", "{\"code\":\"failed\"}"})
	void recognizesFailedProcessingWithoutIdentifiers(String body) {
		expectOrder(expectedBody()).andRespond(withStatus(HttpStatus.PAYMENT_REQUIRED)
				.contentType(MediaType.APPLICATION_JSON).body(body));

		OrderClientResult result = client.createOrder(KEY, input());
		assertThat(result.httpStatus()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
		assertThat(result.body().orderCreation()).isEqualTo(CreationOutcome.CREATED);
		assertThat(result.body().paymentApproval()).isEqualTo(PaymentApproval.FAILED);
		assertThat(result.body().order().id()).isNull();
		assertThat(result.body().payment().id()).isNull();
		assertThat(result.body().externalReference()).isEqualTo("spike_" + KEY);
		assertThat(result.body().errorCodes()).containsExactly("failed");
	}

	@ParameterizedTest
	@ValueSource(strings = {"[{\"id\":\"ORD_TEST\"}]", "\"ORD_TEST\"", "42"})
	void treatsNonObjectResponsesAsUnknown(String body) {
		expectOrder(expectedBody()).andRespond(withStatus(HttpStatus.CREATED)
				.contentType(MediaType.APPLICATION_JSON).body(body));

		OrderClientResult result = client.createOrder(KEY, input());
		assertThat(result.httpStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
		assertThat(result.body().orderCreation()).isEqualTo(CreationOutcome.UNKNOWN);
		assertThat(result.body().errorCodes()).containsExactly("invalid_provider_response");
	}

	private ResponseActions expectOrder(String body) {
		return server.expect(requestTo(MercadoPagoConfiguration.BASE_URL + "/v1/orders"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer fake-test-token"))
				.andExpect(header("X-Idempotency-Key", KEY.toString()))
				.andExpect(header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
				.andExpect(content().string(body));
	}

	private CardOrderInput input() {
		return new CardOrderInput(new BigDecimal("100.00"), "master", "credit_card", TOKEN, 1,
				new PayerInput(EMAIL, new IdentificationInput("DNI", IDENTIFICATION)));
	}

	private String expectedBody() {
		return """
				{"type":"online","processing_mode":"automatic","external_reference":"spike_%s",\
				"total_amount":"100.00","transactions":{"payments":[{"amount":"100.00",\
				"payment_method":{"id":"master","type":"credit_card","token":"%s","installments":1}}]},\
				"payer":{"email":"%s","identification":{"type":"DNI","number":"%s"}}}
				""".formatted(KEY, TOKEN, EMAIL, IDENTIFICATION).replace("\r", "").replace("\n", "");
	}

	private String approvedResponse() {
		return """
				{"id":"ORD_TEST","status":"processed","status_detail":"accredited",
				 "transactions":{"payments":[{"id":"PAY_TEST","status":"processed","status_detail":"accredited"}]}}
				""";
	}
}
