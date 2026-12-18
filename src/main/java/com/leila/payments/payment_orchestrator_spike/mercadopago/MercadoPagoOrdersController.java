package com.leila.payments.payment_orchestrator_spike.mercadopago;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("mercado-pago-orders")
final class MercadoPagoOrdersController {

	private static final Set<String> CARD_TYPES = Set.of("credit_card", "debit_card");
	private final MercadoPagoClient client;

	MercadoPagoOrdersController(MercadoPagoClient client) {
		this.client = client;
	}

	@PostMapping("/api/mercado-pago/orders")
	ResponseEntity<OrderAttemptResult> createOrder(
			@RequestHeader("X-Idempotency-Key") UUID idempotencyKey,
			@RequestBody CardOrderInput input) {
		validate(input);
		OrderClientResult result = client.createOrder(idempotencyKey, input);
		return ResponseEntity.status(result.httpStatus()).body(result.body());
	}

	private static void validate(CardOrderInput input) {
		if (input == null) {
			throw new InvalidOrderRequestException("invalid_request");
		}
		BigDecimal amount = input.amount();
		if (amount == null || amount.signum() <= 0 || amount.scale() > 2) {
			throw new InvalidOrderRequestException("invalid_amount");
		}
		if (!safeIdentifier(input.paymentMethodId()) || input.paymentTypeId() == null
				|| !CARD_TYPES.contains(input.paymentTypeId())) {
			throw new InvalidOrderRequestException("invalid_payment_method");
		}
		if (input.token() == null || input.token().isBlank()) {
			throw new InvalidOrderRequestException("invalid_card_token");
		}
		if (input.installments() < 1 || input.installments() > 36) {
			throw new InvalidOrderRequestException("invalid_installments");
		}
		if (input.payer() == null || input.payer().email() == null || input.payer().email().isBlank()) {
			throw new InvalidOrderRequestException("invalid_payer");
		}
		IdentificationInput identification = input.payer().identification();
		if (identification == null || !safeIdentifier(identification.type())
				|| identification.number() == null || identification.number().isBlank()) {
			throw new InvalidOrderRequestException("invalid_identification");
		}
	}

	private static boolean safeIdentifier(String value) {
		return value != null && value.matches("[A-Za-z0-9_-]{1,50}");
	}
}

record CardOrderInput(BigDecimal amount, String paymentMethodId, String paymentTypeId, String token,
		int installments, PayerInput payer) {
	@Override public String toString() { return "CardOrderInput[<redactado>]"; }
}

record PayerInput(String email, IdentificationInput identification) {
	@Override public String toString() { return "PayerInput[<redactado>]"; }
}

record IdentificationInput(String type, String number) {
	@Override public String toString() { return "IdentificationInput[<redactado>]"; }
}

final class InvalidOrderRequestException extends RuntimeException {
	private final String code;

	InvalidOrderRequestException(String code) {
		super("La solicitud contiene datos inválidos.");
		this.code = code;
	}

	String code() {
		return code;
	}
}

record ApiError(List<String> errorCodes) { }
