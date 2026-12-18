package com.leila.payments.payment_orchestrator_spike.mercadopago;

import org.springframework.core.io.ClassPathResource;
import org.springframework.boot.env.YamlPropertySourceLoader;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MercadoPagoProfilePropertiesTests {

	@Test
	void keepsYamlConfigurationAndProfileSettings() throws Exception {
		assertThat(property("application.yml", "spring.application.name")).isEqualTo("payment-orchestrator-spike");
		assertThat(property("application.yml", "logging.pattern.console"))
				.isEqualTo("%d{HH:mm:ss.SSS} %-5level %logger{0} - %msg%n");
		assertThat(property("application-mercado-pago-connectivity-check.yml", "spring.main.web-application-type"))
				.isEqualTo("none");
		assertThat(property("application-mercado-pago-connectivity-check.yml", "server.address")).isNull();
		assertThat(property("application-mercado-pago-orders.yml", "server.address")).isEqualTo("127.0.0.1");
		assertThat(property("application-mercado-pago-orders.yml", "spring.main.web-application-type")).isNull();
	}

	private String property(String resource, String key) throws Exception {
		ClassPathResource yaml = new ClassPathResource(resource);
		return new YamlPropertySourceLoader().load(resource, yaml).stream()
				.map(source -> source.getProperty(key))
				.filter(java.util.Objects::nonNull)
				.map(Object::toString)
				.findFirst().orElse(null);
	}
}
