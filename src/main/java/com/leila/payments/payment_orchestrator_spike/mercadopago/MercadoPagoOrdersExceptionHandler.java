package com.leila.payments.payment_orchestrator_spike.mercadopago;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
@Profile("mercado-pago-orders")
final class MercadoPagoOrdersExceptionHandler {

	@ExceptionHandler(InvalidOrderRequestException.class)
	ResponseEntity<ApiError> invalidOrder(InvalidOrderRequestException exception) {
		return badRequest(exception.code());
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ApiError> unreadableBody() {
		return badRequest("invalid_json");
	}

	@ExceptionHandler({MissingRequestHeaderException.class, MethodArgumentTypeMismatchException.class})
	ResponseEntity<ApiError> invalidIdempotencyKey() {
		return badRequest("invalid_idempotency_key");
	}

	private static ResponseEntity<ApiError> badRequest(String code) {
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError(List.of(code)));
	}
}
