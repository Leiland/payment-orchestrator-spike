package com.leila.payments.payment_orchestrator_spike.mercadopago;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MercadoPagoOrdersControllerTests {

	private static final UUID KEY = UUID.fromString("0d5020ed-1af6-469c-ae06-c3bec19954bb");
	private static final String TOKEN = "sensitive-card-token";

	private MercadoPagoClient client;
	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		client = mock(MercadoPagoClient.class);
		mvc = MockMvcBuilders.standaloneSetup(new MercadoPagoOrdersController(client))
				.setControllerAdvice(new MercadoPagoOrdersExceptionHandler())
				.build();
	}

	@Test
	void returnsSanitizedSuccessfulResult() throws Exception {
		OrderAttemptResult body = new OrderAttemptResult(KEY, "spike_" + KEY, CreationOutcome.CREATED,
				PaymentApproval.APPROVED, new OrderSummary("ORD_TEST", "processed", "accredited"),
				new PaymentSummary("PAY_TEST", "processed", "accredited"), List.of());
		when(client.createOrder(any(), any())).thenReturn(new OrderClientResult(HttpStatus.CREATED, body));

		mvc.perform(validRequest())
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.orderCreation").value("CREATED"))
				.andExpect(jsonPath("$.paymentApproval").value("APPROVED"))
				.andExpect(jsonPath("$.order.id").value("ORD_TEST"))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(TOKEN))));
	}

	@Test
	void rejectsInvalidAmountWithoutEchoingSensitiveValues() throws Exception {
		mvc.perform(post("/api/mercado-pago/orders")
					.header("X-Idempotency-Key", KEY)
					.contentType(MediaType.APPLICATION_JSON)
					.content(validJson().replace("100.00", "-1.001")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorCodes[0]").value("invalid_amount"))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(TOKEN))));
		verifyNoInteractions(client);
	}

	@Test
	void rejectsMissingPaymentType() throws Exception {
		mvc.perform(post("/api/mercado-pago/orders")
					.header("X-Idempotency-Key", KEY)
					.contentType(MediaType.APPLICATION_JSON)
					.content(validJson().replace("\"paymentTypeId\":\"credit_card\",", "")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorCodes[0]").value("invalid_payment_method"));
		verifyNoInteractions(client);
	}

	@Test
	void rejectsInvalidUuidAndMalformedJsonWithConstantMessages() throws Exception {
		mvc.perform(post("/api/mercado-pago/orders")
					.header("X-Idempotency-Key", TOKEN)
					.contentType(MediaType.APPLICATION_JSON)
					.content(validJson()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorCodes[0]").value("invalid_idempotency_key"))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(TOKEN))));

		mvc.perform(post("/api/mercado-pago/orders")
					.header("X-Idempotency-Key", KEY)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"token\":\"" + TOKEN))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorCodes[0]").value("invalid_json"))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(TOKEN))));
		verifyNoInteractions(client);
	}

	private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder validRequest() {
		return post("/api/mercado-pago/orders")
				.header("X-Idempotency-Key", KEY)
				.contentType(MediaType.APPLICATION_JSON)
				.content(validJson());
	}

	private String validJson() {
		return """
				{"amount":100.00,"paymentMethodId":"master","paymentTypeId":"credit_card",
				 "token":"%s","installments":1,"payer":{"email":"sensitive@example.com",
				 "identification":{"type":"DNI","number":"12345678"}}}
				""".formatted(TOKEN);
	}
}
