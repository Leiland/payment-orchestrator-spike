package com.leila.payments.payment_orchestrator_spike.mercadopago;

import tools.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@Profile("mercado-pago-connectivity-check | mercado-pago-orders")
class MercadoPagoConfiguration {

	static final String BASE_URL = "https://api.mercadopago.com";

	@Bean
	MercadoPagoProperties mercadoPagoProperties(ConfigurableEnvironment environment) {
		return new MercadoPagoProperties((String) environment.getSystemEnvironment().get("MERCADO_PAGO_ACCESS_TOKEN"));
	}

	@Bean
	MercadoPagoClient mercadoPagoClient(RestClient.Builder builder, MercadoPagoProperties properties,
			ObjectMapper objectMapper) {
		return new MercadoPagoClient(builder
				.baseUrl(BASE_URL)
				.requestFactory(requestFactory(Duration.ofSeconds(3), Duration.ofSeconds(5)))
				.build(), properties, objectMapper);
	}

	static JdkClientHttpRequestFactory requestFactory(Duration connectTimeout, Duration readTimeout) {
		HttpClient httpClient = HttpClient.newBuilder()
				.connectTimeout(connectTimeout)
				.followRedirects(HttpClient.Redirect.NEVER)
				.build();
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
		factory.setReadTimeout(readTimeout);
		return factory;
	}
}
