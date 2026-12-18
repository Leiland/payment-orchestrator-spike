package com.leila.payments.payment_orchestrator_spike.mercadopago;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

final class MercadoPagoClient {

	private static final ParameterizedTypeReference<List<PaymentMethod>> PAYMENT_METHODS =
			new ParameterizedTypeReference<>() {};

	private final RestClient restClient;
	private final MercadoPagoProperties properties;
	private final ObjectMapper objectMapper;

	MercadoPagoClient(RestClient restClient, MercadoPagoProperties properties) {
		this(restClient, properties, new ObjectMapper());
	}

	MercadoPagoClient(RestClient restClient, MercadoPagoProperties properties, ObjectMapper objectMapper) {
		this.restClient = restClient;
		this.properties = properties;
		this.objectMapper = objectMapper;
	}

	List<PaymentMethod> getPaymentMethods() {
		List<PaymentMethod> methods;
		try {
			methods = restClient.get()
					.uri("/v1/payment_methods")
					.headers(headers -> headers.setBearerAuth(properties.accessToken()))
					.accept(MediaType.APPLICATION_JSON)
					.retrieve()
					.onStatus(status -> status.value() != 200, (request, response) -> {
						int status = response.getStatusCode().value();
						String detail = status == 401 ? "credencial rechazada" : "respuesta inesperada";
						throw new IllegalStateException("Mercado Pago devolvió HTTP " + status + " (" + detail + ").");
					})
					.body(PAYMENT_METHODS);
		}
		catch (RestClientException ex) {
			throw new IllegalStateException(safeFailureMessage(ex));
		}
		if (methods == null) {
			throw new IllegalStateException("Mercado Pago devolvió una respuesta sin lista de medios de pago.");
		}
		return methods;
	}

	OrderClientResult createOrder(UUID idempotencyKey, CardOrderInput input) {
		String externalReference = "spike_" + idempotencyKey;
		String amount = input.amount().setScale(2).toPlainString();
		MercadoPagoOrderRequest request = MercadoPagoOrderRequest.from(input, externalReference, amount);

		try {
			return restClient.post()
					.uri("/v1/orders")
					.headers(headers -> {
						headers.setBearerAuth(properties.accessToken());
						headers.set("X-Idempotency-Key", idempotencyKey.toString());
					})
					.contentType(MediaType.APPLICATION_JSON)
					.accept(MediaType.APPLICATION_JSON)
					.body(request)
					.exchange((httpRequest, response) -> parseOrderResponse(
							response.getStatusCode(), response.getBody(), idempotencyKey, externalReference));
		}
		catch (ResourceAccessException ex) {
			boolean timeout = isTimeout(ex);
			return new OrderClientResult(timeout ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.BAD_GATEWAY,
					OrderAttemptResult.unknown(idempotencyKey, externalReference,
							List.of(timeout ? "timeout" : "response_unavailable")));
		}
		catch (RestClientException ex) {
			return new OrderClientResult(HttpStatus.BAD_GATEWAY,
					OrderAttemptResult.unknown(idempotencyKey, externalReference,
							List.of("invalid_provider_response")));
		}
	}

	private OrderClientResult parseOrderResponse(HttpStatusCode status, java.io.InputStream body,
			UUID idempotencyKey, String externalReference) {
		JsonNode root;
		try {
			root = objectMapper.readTree(body);
		}
		catch (JacksonException ex) {
			return unknownProviderResponse(idempotencyKey, externalReference, "invalid_provider_response");
		}
		if (root == null || root.isNull()) {
			return unknownProviderResponse(idempotencyKey, externalReference, "empty_provider_response");
		}

		String orderId = safeText(root.path("id"));
		String orderStatus = safeText(root.path("status"));
		String orderStatusDetail = safeText(root.path("status_detail"));
		JsonNode paymentNode = root.path("transactions").path("payments").path(0);
		String paymentId = safeText(paymentNode.path("id"));
		String paymentStatus = safeText(paymentNode.path("status"));
		String paymentStatusDetail = safeText(paymentNode.path("status_detail"));

		CreationOutcome creation = orderId != null ? CreationOutcome.CREATED
				: status.value() == 409 || status.value() == 423 || status.is5xxServerError()
						? CreationOutcome.UNKNOWN : CreationOutcome.NOT_CREATED;
		PaymentApproval approval = "processed".equals(paymentStatus) && "accredited".equals(paymentStatusDetail)
				? PaymentApproval.APPROVED
				: paymentStatus != null || paymentStatusDetail != null
						? PaymentApproval.NOT_CONFIRMED : PaymentApproval.UNKNOWN;
		OrderAttemptResult result = new OrderAttemptResult(idempotencyKey, externalReference, creation, approval,
				new OrderSummary(orderId, orderStatus, orderStatusDetail),
				new PaymentSummary(paymentId, paymentStatus, paymentStatusDetail), safeErrorCodes(root));
		return new OrderClientResult(status, result);
	}

	private static OrderClientResult unknownProviderResponse(UUID key, String reference, String code) {
		return new OrderClientResult(HttpStatus.BAD_GATEWAY,
				OrderAttemptResult.unknown(key, reference, List.of(code)));
	}

	private static List<String> safeErrorCodes(JsonNode root) {
		List<String> codes = new ArrayList<>();
		addSafeCode(codes, safeText(root.path("code")));
		JsonNode errors = root.path("errors");
		if (errors.isArray()) {
			errors.forEach(error -> addSafeCode(codes, safeText(error.path("code"))));
		}
		return List.copyOf(codes);
	}

	private static void addSafeCode(List<String> codes, String code) {
		if (code != null && !codes.contains(code)) {
			codes.add(code);
		}
	}

	private static String safeText(JsonNode node) {
		if (!node.isTextual()) {
			return null;
		}
		String value = node.textValue();
		return value.length() <= 100 && value.matches("[A-Za-z0-9_.-]+") ? value : null;
	}

	private static boolean isTimeout(Throwable throwable) {
		for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
			if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
				return true;
			}
		}
		return false;
	}

	private static String safeFailureMessage(RestClientException ex) {
		if (isTimeout(ex)) {
			return "Se agotó el tiempo de espera al consultar Mercado Pago.";
		}
		return ex instanceof ResourceAccessException
				? "No se pudo establecer o completar la conexión con Mercado Pago."
				: "No se pudo leer la respuesta de Mercado Pago como una lista de medios de pago.";
	}

	private record MercadoPagoOrderRequest(String type, String processing_mode, String external_reference,
			String total_amount, Transactions transactions, Payer payer) {

		static MercadoPagoOrderRequest from(CardOrderInput input, String reference, String amount) {
			PaymentMethodData method = new PaymentMethodData(input.paymentMethodId(), input.paymentTypeId(),
					input.token(), input.installments());
			return new MercadoPagoOrderRequest("online", "automatic", reference, amount,
					new Transactions(List.of(new Payment(amount, method))),
					new Payer(input.payer().email(), new Identification(input.payer().identification().type(),
							input.payer().identification().number())));
		}

		@Override public String toString() { return "MercadoPagoOrderRequest[<redactado>]"; }
	}

	private record Transactions(List<Payment> payments) { }
	private record Payment(String amount, PaymentMethodData payment_method) { }
	private record PaymentMethodData(String id, String type, String token, int installments) {
		@Override public String toString() { return "PaymentMethodData[<redactado>]"; }
	}
	private record Payer(String email, Identification identification) {
		@Override public String toString() { return "Payer[<redactado>]"; }
	}
	private record Identification(String type, String number) {
		@Override public String toString() { return "Identification[<redactado>]"; }
	}
}

record OrderClientResult(HttpStatusCode httpStatus, OrderAttemptResult body) { }

enum CreationOutcome { CREATED, NOT_CREATED, UNKNOWN }

enum PaymentApproval { APPROVED, NOT_CONFIRMED, UNKNOWN }

record OrderSummary(String id, String status, String statusDetail) { }

record PaymentSummary(String id, String status, String statusDetail) { }

record OrderAttemptResult(UUID idempotencyKey, String externalReference, CreationOutcome orderCreation,
		PaymentApproval paymentApproval, OrderSummary order, PaymentSummary payment, List<String> errorCodes) {

	static OrderAttemptResult unknown(UUID key, String reference, List<String> errorCodes) {
		return new OrderAttemptResult(key, reference, CreationOutcome.UNKNOWN, PaymentApproval.UNKNOWN,
				new OrderSummary(null, null, null), new PaymentSummary(null, null, null), errorCodes);
	}
}
