package com.leila.payments.payment_orchestrator_spike.mercadopago;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.List;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

final class MercadoPagoClient {

	private static final ParameterizedTypeReference<List<PaymentMethod>> PAYMENT_METHODS =
			new ParameterizedTypeReference<>() {};

	private final RestClient restClient;
	private final MercadoPagoProperties properties;

	MercadoPagoClient(RestClient restClient, MercadoPagoProperties properties) {
		this.restClient = restClient;
		this.properties = properties;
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
			// La excepción original puede incluir encabezados o fragmentos del cuerpo.
			throw new IllegalStateException(safeFailureMessage(ex));
		}
		if (methods == null) {
			throw new IllegalStateException("Mercado Pago devolvió una respuesta sin lista de medios de pago.");
		}
		return methods;
	}

	private static String safeFailureMessage(RestClientException ex) {
		for (Throwable cause = ex.getCause(); cause != null; cause = cause.getCause()) {
			if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
				return "Se agotó el tiempo de espera al consultar Mercado Pago.";
			}
		}
		return ex instanceof ResourceAccessException
				? "No se pudo establecer o completar la conexión con Mercado Pago."
				: "No se pudo leer la respuesta de Mercado Pago como una lista de medios de pago.";
	}
}
