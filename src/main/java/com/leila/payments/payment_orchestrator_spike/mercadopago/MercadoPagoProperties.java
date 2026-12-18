package com.leila.payments.payment_orchestrator_spike.mercadopago;

record MercadoPagoProperties(String accessToken) {

	MercadoPagoProperties {
		if (accessToken == null || accessToken.isBlank()) {
			throw new IllegalArgumentException("The MERCADO_PAGO_ACCESS_TOKEN environment variable with a test Access Token is required.");
		}
		if (!accessToken.matches("[A-Za-z0-9._~+/-]+=*")) {
			throw new IllegalArgumentException("MERCADO_PAGO_ACCESS_TOKEN has an invalid Bearer format.");
		}
	}

	@Override
	public String toString() {
		return "MercadoPagoProperties[accessToken=<redactado>]";
	}
}
