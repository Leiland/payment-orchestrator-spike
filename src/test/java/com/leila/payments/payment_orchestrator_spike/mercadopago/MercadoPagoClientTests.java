package com.leila.payments.payment_orchestrator_spike.mercadopago;

import java.net.ConnectException;
import java.net.URI;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.restclient.test.autoconfigure.RestClientTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@RestClientTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MercadoPagoClientTests {

	private static final String TOKEN = "fake-test-token";

	@Autowired
	private MockRestServiceServer server;

	@Autowired
	private RestClient.Builder builder;

	private MercadoPagoClient client;

	@BeforeAll
	void setUp() {
		client = new MercadoPagoClient(builder.baseUrl(MercadoPagoConnectivityConfiguration.BASE_URL).build(),
				new MercadoPagoProperties(TOKEN));
	}

	@AfterEach
	void verifyRequests() {
		server.verify();
		server.reset();
	}

	@Test
	void sendsAuthenticatedGetAndMapsPaymentType() {
		expectRequest().andRespond(withSuccess("""
				[{"id":"visa","name":"Visa","payment_type_id":"credit_card","status":"active","extra":42}]
				""", MediaType.APPLICATION_JSON));

		assertThat(client.getPaymentMethods())
				.containsExactly(new PaymentMethod("visa", "Visa", "credit_card", "active"));
	}

	@Test
	void acceptsEmptyArray() {
		expectRequest().andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

		assertThat(client.getPaymentMethods()).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(ints = {302, 401, 500})
	void rejectsUnexpectedStatusesWithoutExposingResponse(int status) {
		expectRequest().andRespond(withStatus(HttpStatusCode.valueOf(status))
				.location(URI.create("https://example.invalid"))
				.body(TOKEN));

		assertThatThrownBy(client::getPaymentMethods)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("HTTP " + status)
				.hasMessageNotContaining(TOKEN)
				.hasNoCause();
	}

	@Test
	void reportsConnectionFailureWithoutExposingOriginalError() {
		expectRequest().andRespond(withException(new ConnectException(TOKEN)));

		assertThatThrownBy(client::getPaymentMethods)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("connection to Mercado Pago")
				.hasMessageNotContaining(TOKEN)
				.hasNoCause();
	}

	@Test
	void rejectsInvalidJsonWithoutExposingItsContents() {
		expectRequest().andRespond(withSuccess("[" + TOKEN, MediaType.APPLICATION_JSON));

		assertThatThrownBy(client::getPaymentMethods)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("Could not read Mercado Pago's response")
				.hasMessageNotContaining(TOKEN)
				.hasNoCause();
	}

	@Test
	void rejectsMissingBody() {
		expectRequest().andRespond(withSuccess());

		assertThatThrownBy(client::getPaymentMethods)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("without a payment methods list");
	}

	private ResponseActions expectRequest() {
		return server.expect(requestTo("https://api.mercadopago.com/v1/payment_methods"))
				.andExpect(method(HttpMethod.GET))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
				.andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE));
	}
}
