package com.leila.payments.payment_orchestrator_spike.mercadopago;

record MercadoPagoProperties(String accessToken) {

	MercadoPagoProperties {
		if (accessToken == null || accessToken.isBlank()) {
			throw new IllegalArgumentException("Falta la variable MERCADO_PAGO_ACCESS_TOKEN con el Access Token de prueba.");
		}
		if (!accessToken.matches("[A-Za-z0-9._~+/-]+=*")) {
			throw new IllegalArgumentException("MERCADO_PAGO_ACCESS_TOKEN tiene un formato Bearer inválido.");
		}
	}

	@Override
	public String toString() {
		return "MercadoPagoProperties[accessToken=<redactado>]";
	}
}
