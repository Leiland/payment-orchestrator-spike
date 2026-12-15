package com.leila.payments.payment_orchestrator_spike.mercadopago;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(10)
class MercadoPagoTransportTests {

	private HttpServer server;

	@BeforeEach
	void startLocalServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.start();
	}

	@AfterEach
	void stopLocalServer() {
		server.stop(0);
	}

	@Test
	void timesOutWhenServerDoesNotRespond() {
		CountDownLatch release = new CountDownLatch(1);
		server.createContext("/v1/payment_methods", exchange -> {
			try (exchange) {
				release.await();
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		});

		try {
			assertThatThrownBy(client(Duration.ofMillis(500))::getPaymentMethods)
					.isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("Se agotó el tiempo de espera")
					.hasNoCause();
		}
		finally {
			release.countDown();
		}
	}

	@Test
	void doesNotFollowRedirect() {
		AtomicInteger redirectedRequests = new AtomicInteger();
		server.createContext("/v1/payment_methods", exchange -> {
			try (exchange) {
				exchange.getResponseHeaders().set("Location", "/redirected");
				exchange.sendResponseHeaders(302, -1);
			}
		});
		server.createContext("/redirected", exchange -> {
			try (exchange) {
				redirectedRequests.incrementAndGet();
				exchange.sendResponseHeaders(200, -1);
			}
		});

		assertThatThrownBy(client(Duration.ofSeconds(3))::getPaymentMethods)
				.hasMessageContaining("HTTP 302");
		assertThat(redirectedRequests.get()).isZero();
	}

	private MercadoPagoClient client(Duration readTimeout) {
		RestClient restClient = RestClient.builder()
				.baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
				.requestFactory(MercadoPagoConnectivityConfiguration.requestFactory(Duration.ofSeconds(2), readTimeout))
				.build();
		return new MercadoPagoClient(restClient, new MercadoPagoProperties("fake-test-token"));
	}
}
