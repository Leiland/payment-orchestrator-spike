package com.leila.payments.payment_orchestrator_spike.mercadopago;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

final class MercadoPagoClient {

	private static final Logger log = LoggerFactory.getLogger(MercadoPagoClient.class);
	private static final String PAYMENT_METHODS_PATH = "/v1/payment_methods";
	private static final String ORDERS_PATH = "/v1/orders";
	private static final Set<String> LOGGABLE_STATUSES = Set.of("created", "processed", "processing",
			"approved", "pending", "in_process", "action_required", "authorized", "failed", "rejected",
			"cancelled", "canceled", "expired", "refunded", "charged_back");
	private static final Set<String> LOGGABLE_ERROR_CODES = Set.of("failed", "status_detail",
			"json_syntax_error", "required_properties", "unsupported_properties", "property_type", "property_value",
			"invalid_order_type", "invalid_total_amount", "order_builder_without_transactions",
			"invalid_idempotency_key_length", "empty_required_header", "invalid_credentials", "forbidden",
			"idempotency_key_already_used", "resource_locked", "too_many_requests", "usage_quota_exceeded",
			"idempotency_validation_failed", "internal_error", "internal_server_error",
			"invalid_provider_response", "empty_provider_response");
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
		long startedAt = System.nanoTime();
		log.info("[MP][START] method=GET endpoint={}", PAYMENT_METHODS_PATH);
		List<PaymentMethod> methods;
		try {
			methods = restClient.get()
					.uri(PAYMENT_METHODS_PATH)
					.headers(headers -> headers.setBearerAuth(properties.accessToken()))
					.accept(MediaType.APPLICATION_JSON)
					.retrieve()
					.onStatus(status -> status.value() != 200, (request, response) -> {
						int status = response.getStatusCode().value();
						atHttpLevel(status).log("[MP][RESPONSE] method=GET endpoint={} httpStatus={} elapsedMs={}",
								PAYMENT_METHODS_PATH, status, elapsedMs(startedAt));
						String detail = status == 401 ? "credential rejected" : "unexpected response";
						throw new IllegalStateException("Mercado Pago returned HTTP " + status + " (" + detail + ").");
					})
					.body(PAYMENT_METHODS);
		}
		catch (RestClientException ex) {
			logFailure("GET", PAYMENT_METHODS_PATH, null, startedAt, ex);
			throw new IllegalStateException(safeFailureMessage(ex));
		}
		if (methods == null) {
			log.error("[MP][ERROR] method=GET endpoint={} httpStatus=200 elapsedMs={} errorCode={}",
					PAYMENT_METHODS_PATH, elapsedMs(startedAt), "empty_provider_response");
			throw new IllegalStateException("Mercado Pago returned a response without a payment methods list.");
		}
		log.info("[MP][RESPONSE] method=GET endpoint={} httpStatus=200 elapsedMs={}",
				PAYMENT_METHODS_PATH, elapsedMs(startedAt));
		return methods;
	}

	OrderClientResult createOrder(UUID idempotencyKey, CardOrderInput input) {
		long startedAt = System.nanoTime();
		String externalReference = "spike_" + idempotencyKey;
		String amount = input.amount().setScale(2).toPlainString();
		log.info("[MP][START] method=POST endpoint={} externalReference={} amount={}",
				ORDERS_PATH, externalReference, amount);
		MercadoPagoOrderRequest request = MercadoPagoOrderRequest.from(input, externalReference, amount);

		try {
			return restClient.post()
					.uri(ORDERS_PATH)
					.headers(headers -> {
						headers.setBearerAuth(properties.accessToken());
						headers.set("X-Idempotency-Key", idempotencyKey.toString());
					})
					.contentType(MediaType.APPLICATION_JSON)
					.accept(MediaType.APPLICATION_JSON)
					.body(request)
					.exchange((httpRequest, response) -> {
						HttpStatusCode status = response.getStatusCode();
						OrderClientResult result = parseOrderResponse(
								status, response.getBody(), idempotencyKey, externalReference);
						logOrderResponse(status.value(), startedAt, result, input);
						return result;
					});
		}
		catch (ResourceAccessException ex) {
			boolean timeout = isTimeout(ex);
			logFailure("POST", ORDERS_PATH, externalReference, startedAt, ex);
			return new OrderClientResult(timeout ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.BAD_GATEWAY,
					OrderAttemptResult.unknown(idempotencyKey, externalReference,
							List.of(timeout ? "timeout" : "response_unavailable")));
		}
		catch (RestClientException ex) {
			logFailure("POST", ORDERS_PATH, externalReference, startedAt, ex);
			return new OrderClientResult(HttpStatus.BAD_GATEWAY,
					OrderAttemptResult.unknown(idempotencyKey, externalReference,
							List.of("invalid_provider_response")));
		}
	}

	private void logOrderResponse(int status, long startedAt, OrderClientResult result, CardOrderInput input) {
		OrderAttemptResult attempt = result.body();
		// Provider fields can contain arbitrary text. Log only known codes and recognizable order/payment IDs.
		List<String> codes = attempt.errorCodes().stream().filter(LOGGABLE_ERROR_CODES::contains).toList();
		List<String> sensitive = Arrays.asList(properties.accessToken(), input.token(), input.payer().email(),
				input.payer().identification().number());
		int severityStatus = result.httpStatus().is5xxServerError() ? result.httpStatus().value() : status;
		atHttpLevel(severityStatus).log("[MP][RESPONSE] method=POST endpoint={} externalReference={} "
						+ "httpStatus={} elapsedMs={} orderCreation={} paymentApproval={} orderId={} orderStatus={} "
						+ "paymentId={} paymentStatus={} errorCodes={}",
				ORDERS_PATH, attempt.externalReference(), status, elapsedMs(startedAt), attempt.orderCreation(),
				attempt.paymentApproval(), loggableId(attempt.order().id(), "ORD", sensitive),
				loggableStatus(attempt.order().status(), sensitive),
				loggableId(attempt.payment().id(), "PAY", sensitive),
				loggableStatus(attempt.payment().status(), sensitive),
				codes.stream().filter(code -> excludesSensitiveText(code, sensitive)).toList());
	}

	private static String loggableId(String value, String prefix, List<String> sensitive) {
		return value != null && value.matches(prefix + "[A-Z0-9_]{1,64}")
				&& excludesSensitiveText(value, sensitive) ? value : null;
	}

	private static String loggableStatus(String value, List<String> sensitive) {
		return value != null && LOGGABLE_STATUSES.contains(value)
				&& excludesSensitiveText(value, sensitive) ? value : null;
	}

	private static boolean excludesSensitiveText(String value, List<String> sensitive) {
		return sensitive.stream().noneMatch(secret -> secret != null && !secret.isBlank() && value.contains(secret));
	}

	private static LoggingEventBuilder atHttpLevel(int status) {
		if (status >= 500) {
			return log.atError();
		}
		return status >= 300 ? log.atWarn() : log.atInfo();
	}

	private static void logFailure(String method, String endpoint, String reference, long startedAt,
			RestClientException failure) {
		boolean timeout = isTimeout(failure);
		String code = timeout ? "timeout"
				: failure instanceof ResourceAccessException ? "response_unavailable" : "invalid_provider_response";
		(timeout ? log.atWarn() : log.atError()).log(
				"[MP][ERROR] method={} endpoint={} externalReference={} elapsedMs={} errorCode={}",
				method, endpoint, reference, elapsedMs(startedAt), code);
	}

	private static long elapsedMs(long startedAt) {
		return Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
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
		if (root == null || root.isNull() || root.isMissingNode()) {
			return unknownProviderResponse(idempotencyKey, externalReference, "empty_provider_response");
		}
		if (!root.isObject()) {
			return unknownProviderResponse(idempotencyKey, externalReference, "invalid_provider_response");
		}

		String orderId = safeText(root.path("id"));
		String orderStatus = safeText(root.path("status"));
		String orderStatusDetail = safeText(root.path("status_detail"));
		JsonNode paymentNode = root.path("transactions").path("payments").path(0);
		String paymentId = safeText(paymentNode.path("id"));
		String paymentStatus = safeText(paymentNode.path("status"));
		String paymentStatusDetail = safeText(paymentNode.path("status_detail"));

		List<String> errorCodes = safeErrorCodes(root);
		boolean processingFailed = status.value() == 402 && errorCodes.contains("failed");
		CreationOutcome creation = CreationOutcome.UNKNOWN;
		if (processingFailed || (orderId != null && (status.is2xxSuccessful() || status.value() == 402))) {
			creation = CreationOutcome.CREATED;
		}
		else if (!root.hasNonNull("id") && status.value() == 400 && !errorCodes.isEmpty()
				&& errorCodes.stream().allMatch(code -> switch (code) {
					case "json_syntax_error", "required_properties", "unsupported_properties",
							"property_type", "property_value", "invalid_order_type", "invalid_total_amount",
							"order_builder_without_transactions" -> true;
					default -> false;
				})) {
			// This rejection applies to the current request only. An earlier request may have succeeded.
			creation = CreationOutcome.NOT_CREATED;
		}
		PaymentApproval approval = processingFailed ? PaymentApproval.FAILED
				: "processed".equals(paymentStatus) && "accredited".equals(paymentStatusDetail)
				? PaymentApproval.APPROVED
				: paymentStatus != null || paymentStatusDetail != null
						? PaymentApproval.NOT_CONFIRMED : PaymentApproval.UNKNOWN;
		OrderAttemptResult result = new OrderAttemptResult(idempotencyKey, externalReference, creation, approval,
				new OrderSummary(orderId, orderStatus, orderStatusDetail),
				new PaymentSummary(paymentId, paymentStatus, paymentStatusDetail), errorCodes);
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
			return "Timed out while querying Mercado Pago.";
		}
		return ex instanceof ResourceAccessException
				? "Could not establish or complete the connection to Mercado Pago."
				: "Could not read Mercado Pago's response as a payment methods list.";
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

enum PaymentApproval { APPROVED, FAILED, NOT_CONFIRMED, UNKNOWN }

record OrderSummary(String id, String status, String statusDetail) { }

record PaymentSummary(String id, String status, String statusDetail) { }

record OrderAttemptResult(UUID idempotencyKey, String externalReference, CreationOutcome orderCreation,
		PaymentApproval paymentApproval, OrderSummary order, PaymentSummary payment, List<String> errorCodes) {

	static OrderAttemptResult unknown(UUID key, String reference, List<String> errorCodes) {
		return new OrderAttemptResult(key, reference, CreationOutcome.UNKNOWN, PaymentApproval.UNKNOWN,
				new OrderSummary(null, null, null), new PaymentSummary(null, null, null), errorCodes);
	}
}
