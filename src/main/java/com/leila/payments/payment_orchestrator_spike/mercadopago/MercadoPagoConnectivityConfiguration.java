package com.leila.payments.payment_orchestrator_spike.mercadopago;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;

@Configuration(proxyBeanMethods = false)
@Profile("mercado-pago-connectivity-check")
@Import(MercadoPagoConfiguration.class)
class MercadoPagoConnectivityConfiguration {

	static final String BASE_URL = MercadoPagoConfiguration.BASE_URL;
	private static final Logger log = LoggerFactory.getLogger(MercadoPagoConnectivityConfiguration.class);

	@Bean
	ApplicationRunner mercadoPagoConnectivityCheck(MercadoPagoClient client) {
		return args -> {
			long startedAt = System.nanoTime();
			int count = client.getPaymentMethods().size();
			long elapsedMs = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
			log.info("Mercado Pago accepted the query (HTTP 200). Payment methods: {}. Elapsed time: {} ms.", count, elapsedMs);
		};
	}

	static JdkClientHttpRequestFactory requestFactory(Duration connectTimeout, Duration readTimeout) {
		return MercadoPagoConfiguration.requestFactory(connectTimeout, readTimeout);
	}
}
