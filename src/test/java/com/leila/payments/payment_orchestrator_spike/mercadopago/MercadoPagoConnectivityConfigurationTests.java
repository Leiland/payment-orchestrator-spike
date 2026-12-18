package com.leila.payments.payment_orchestrator_spike.mercadopago;

import tools.jackson.databind.ObjectMapper;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MercadoPagoConnectivityConfigurationTests {

	@Test
	void inactiveProfileNeedsNoToken() {
		context(Map.of(), false).run(application -> {
			assertThat(application).hasNotFailed();
			assertThat(application).doesNotHaveBean(MercadoPagoClient.class);
			assertThat(application).doesNotHaveBean("mercadoPagoConnectivityCheck");
		});
	}

	@Test
	void activeProfileRequiresToken() {
		context(Map.of(), true).run(application -> {
			assertThat(application).hasFailed();
			assertThat(application.getStartupFailure())
				.hasRootCauseMessage("The MERCADO_PAGO_ACCESS_TOKEN environment variable with a test Access Token is required.");
		});
	}

	@Test
	void activeProfileCreatesClientAndRunnerWithTestToken() {
		// ApplicationContextRunner refreshes the context without executing ApplicationRunner.
		context(Map.of("MERCADO_PAGO_ACCESS_TOKEN", "fake-test-token"), true).run(application -> {
			assertThat(application).hasSingleBean(MercadoPagoClient.class);
			assertThat(application).hasBean("mercadoPagoConnectivityCheck");
			assertThat(application.getBean(MercadoPagoProperties.class).toString())
					.contains("<redactado>").doesNotContain("fake-test-token");
		});
	}

	@Test
	void rejectsBlankTokenAndInvalidHeaderCharacters() {
		assertThatThrownBy(() -> new MercadoPagoProperties(" "))
				.hasMessageContaining("MERCADO_PAGO_ACCESS_TOKEN environment variable");
		assertThatThrownBy(() -> new MercadoPagoProperties("fake-test-token\r\n"))
				.hasMessageContaining("invalid Bearer format")
				.hasMessageNotContaining("fake-test-token");
	}

	private ApplicationContextRunner context(Map<String, Object> variables, boolean active) {
		return new ApplicationContextRunner()
				.withUserConfiguration(MercadoPagoConnectivityConfiguration.class)
				.withBean(RestClient.Builder.class, RestClient::builder)
				.withBean(ObjectMapper.class, ObjectMapper::new)
				.withInitializer(application -> {
					StandardEnvironment environment = new StandardEnvironment() {
						@Override
						public Map<String, Object> getSystemEnvironment() {
							return variables;
						}
					};
					if (active) {
						environment.setActiveProfiles("mercado-pago-connectivity-check");
					}
					application.setEnvironment(environment);
				});
	}
}
