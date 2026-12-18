package com.leila.payments.payment_orchestrator_spike.mercadopago;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MercadoPagoProfilePropertiesTests {

	@Test
	void keepsConnectivityHeadlessAndOrdersBoundToLoopback() throws IOException {
		assertThat(properties("application-mercado-pago-connectivity-check.properties"))
				.containsEntry("spring.main.web-application-type", "none")
				.doesNotContainKey("server.address");
		assertThat(properties("application-mercado-pago-orders.properties"))
				.containsEntry("server.address", "127.0.0.1")
				.doesNotContainKey("spring.main.web-application-type");
	}

	private Properties properties(String resource) throws IOException {
		Properties properties = new Properties();
		try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
			assertThat(input).as(resource).isNotNull();
			properties.load(input);
		}
		return properties;
	}
}
