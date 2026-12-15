package com.leila.payments.payment_orchestrator_spike.mercadopago;

import java.net.http.HttpClient;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@Profile("mercado-pago-connectivity-check")
class MercadoPagoConnectivityConfiguration {

	static final String BASE_URL = "https://api.mercadopago.com";
	private static final Logger log = LoggerFactory.getLogger(MercadoPagoConnectivityConfiguration.class);

	@Bean
	MercadoPagoProperties mercadoPagoProperties(ConfigurableEnvironment environment) {
		// Leer del entorno sin expansión de placeholders ni errores de binding con el valor.
		return new MercadoPagoProperties((String) environment.getSystemEnvironment().get("MERCADO_PAGO_ACCESS_TOKEN"));
	}

	@Bean
	MercadoPagoClient mercadoPagoClient(RestClient.Builder builder, MercadoPagoProperties properties) {
		return new MercadoPagoClient(builder
				.baseUrl(BASE_URL)
				.requestFactory(requestFactory(Duration.ofSeconds(3), Duration.ofSeconds(5)))
				.build(), properties);
	}

	@Bean
	ApplicationRunner mercadoPagoConnectivityCheck(MercadoPagoClient client) {
		return args -> {
			long startedAt = System.nanoTime();
			int count = client.getPaymentMethods().size();
			long elapsedMs = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
			log.info("Mercado Pago aceptó la consulta (HTTP 200). Medios de pago: {}. Tiempo: {} ms.", count, elapsedMs);
		};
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
