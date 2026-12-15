package com.leila.payments.payment_orchestrator_spike.mercadopago;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
record PaymentMethod(String id, String name, @JsonProperty("payment_type_id") String paymentTypeId, String status) {
}
