# Payment Orchestrator — Technical Spike

## Mercado Pago connectivity check

- Date: 2026-12-15.
- Endpoint: `GET /v1/payment_methods`.
- Authentication: test Bearer token.
- Result: HTTP 200 OK.
- Payment methods retrieved: 16.
- Request and processing time: 1168 ms.
- Previous automated tests: 15 passed.
- No charges were made.

**Conclusion:** connectivity, authentication, and response deserialization were validated successfully. Processing test payments remains to be verified.

## Mercado Pago test card tokenization

From the project root, the page was served with Java 25. The server listens only on the loopback interface and request logging is disabled.

```powershell
jwebserver -b 127.0.0.1 -p 8000 -d (Resolve-Path 'src/main/resources/static').Path -o none
```

1. Open `http://127.0.0.1:8000/card-token.html`. Internet access is required to load the SDK and tokenize the card.
2. Under **Integrations**, select your application and the **Test** environment. Copy the **Public Key** from **Credentials** and enter it on the page. The Access Token is not used in this flow.
3. Complete the Brick using an [official test card](https://www.mercadopago.com.ar/developers/es/docs/checkout-api-orders/integration-test/cards), the fictional cardholder details listed there, and a fictional valid-format email such as `pagador@example.com`. The ARS 100 amount configures the form.
4. Select **Create test payment** only when a manual test is authorized. The backend will receive the CardToken and the minimum data from the Brick.
5. Do not open request bodies or export a HAR file; they contain data that must be treated as sensitive.

Stop the server with `Ctrl+C`.

## Mercado Pago Checkout API with Orders

The project connects `card-token.html` to `POST /api/mercado-pago/orders`. The backend maps Card Payment Brick data to a `POST /v1/orders` request in automatic processing mode.

### Local run

Start this flow only with test credentials and official test cards:

```powershell
$env:MERCADO_PAGO_ACCESS_TOKEN = '<TEST_ACCESS_TOKEN>'
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=mercado-pago-orders'
```

The `mercado-pago-orders` profile binds the server to `127.0.0.1`. The page is available at `http://127.0.0.1:8080/card-token.html`. The separate `mercado-pago-connectivity-check` profile starts no web server and preserves the earlier connectivity check.

Spring Boot configuration is maintained in `application.yml` and profile-specific `application-*.yml` files.

The browser creates a UUID v4 and keeps the serialized body in memory. The backend uses that UUID as `X-Idempotency-Key` and derives `external_reference` as `spike_<UUID>`. After any response or connection loss, **Repeat this exact request** sends the same body and key again. Reloading the page clears both along with the CardToken.

### Interpreting results

- `orderCreation=CREATED` confirms that the order was created; it does not mean the payment was approved.
- `paymentApproval=APPROVED` is reported only when the transaction has `status=processed` and `status_detail=accredited`.
- `paymentApproval=NOT_CONFIRMED` preserves the returned states without presenting them as an approval.
- `orderCreation=UNKNOWN` or `paymentApproval=UNKNOWN` means the result could not be determined. It must not be treated as a rejection; manually repeat the same request with the same key.
- HTTP 402 may include a created order and a failed transaction. The backend preserves available IDs, statuses, details, and safe error codes without returning tokens, personal data, or the original response body.

There are no automatic retries, storage, webhooks, fallback providers, or follow-up queries.

### Manual Mercado Pago test results

The following results were observed with test cards and credentials:

| Scenario | HTTP result | Order creation | Payment approval | Findings |
| --- | --- | --- | --- | --- |
| APRO | 201 | `CREATED` | `APPROVED` | The order and payment were reported as approved. |
| Idempotent repeat | Same order response | `CREATED` | `APPROVED` | The repeated request returned the same order and payment identifiers. Independent reconciliation is still pending. |
| OTHE | 402 | `CREATED` | `FAILED` | Error code `failed`; no order or payment IDs were available in the interpreted response. |
| CONT | 201 | `CREATED` | `NOT_CONFIRMED` | Both order and payment were in `processing`; approval was not confirmed. |

Technical integration logs use sanitized fields and distinguish operation start, provider response, and errors. Spring Boot configuration is in YAML files, including the compact console logging pattern.

These results do not establish safe fallback conditions. In particular, an HTTP 402 with a failed payment may still mean an order was created, and a `processing` or unknown result does not establish that the payment will not complete. The idempotent repeat returning the same identifiers is useful evidence, but it is not independent reconciliation. A future fallback must first define how to verify the original operation's final state and prevent duplicate charges; this spike does not implement that verification or automatic fallback.

### Automated tests

Last recorded run: 2026-12-18.

- 42 tests passed, 0 failures, 0 errors, and 0 skipped.
- HTTP integrations used `MockRestServiceServer` or local servers; Mercado Pago was not contacted and no payment was made.
- `mvnw.cmd test` could not start Maven because of an existing PowerShell launcher error (`Target[0]` is null). The Maven Wrapper was not changed.
- Verification was run with Maven 3.10.2 from the distribution already downloaded by the Wrapper, using the existing local repository.

Official documentation: [Card Payment Brick with Orders](https://www.mercadopago.com.ar/developers/es/docs/checkout-api-orders/payment-integration/websites/cards) and [Create an order](https://www.mercadopago.com.ar/developers/es/reference/online-payments/checkout-api/create-order/post).
