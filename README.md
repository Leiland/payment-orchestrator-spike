# Payment Orchestrator — Technical Spike

## Mercado Pago — Validación de conectividad

- Fecha: 15/12/2026.
- Endpoint: `GET /v1/payment_methods`.
- Autenticación: Bearer Token de prueba.
- Resultado: HTTP 200 OK.
- Medios de pago recuperados: 16.
- Tiempo de consulta y procesamiento: 1168 ms.
- Pruebas automatizadas previas: 15 aprobadas.
- No se realizaron cobros.

**Conclusión:** conectividad, autenticación y deserialización de la respuesta validadas satisfactoriamente. Queda pendiente comprobar el procesamiento de pagos de prueba.

## Mercado Pago — Tokenización de tarjetas de prueba

Desde la raíz del proyecto, serví la página con Java 25. El servidor escucha sólo en la interfaz local y tiene los registros de solicitudes desactivados.

```powershell
jwebserver -b 127.0.0.1 -p 8000 -d (Resolve-Path 'src/main/resources/static').Path -o none
```

1. Abrí `http://127.0.0.1:8000/card-token.html`. Se requiere conexión a Internet para cargar el SDK y tokenizar.
2. En **Integraciones**, seleccioná tu aplicación y el entorno **Prueba**. Copiá la **Public Key** desde **Credenciales** e ingresala en la página. El Access Token queda fuera de este flujo.
3. Completá el Brick con una de las [tarjetas oficiales de prueba](https://www.mercadopago.com.ar/developers/es/docs/checkout-api-orders/integration-test/cards), los datos ficticios del titular publicados allí y un correo ficticio con formato válido, como `pagador@example.com`. El monto de ARS 100 configura el formulario.
4. Pulsá **Crear pago de prueba** únicamente cuando se autorice la prueba manual. El backend recibirá el CardToken y los datos mínimos del Brick.
5. No abras cuerpos de requests ni exportes un HAR: contienen datos que deben tratarse como sensibles.

Detené el servidor con `Ctrl+C`.

## Mercado Pago — Checkout API con Orders

El proyecto conecta `card-token.html` con `POST /api/mercado-pago/orders`. El backend transforma los datos del Card Payment Brick en una solicitud a `POST /v1/orders` con procesamiento automático.

### Ejecución local futura

Este flujo sólo debe iniciarse con credenciales y tarjetas oficiales de prueba:

```powershell
$env:MERCADO_PAGO_ACCESS_TOKEN = '<ACCESS_TOKEN_DE_PRUEBA>'
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=mercado-pago-orders'
```

El perfil `mercado-pago-orders` restringe el servidor a `127.0.0.1`. La página queda disponible en `http://127.0.0.1:8080/card-token.html`. El perfil `mercado-pago-connectivity-check` continúa separado, no inicia un servidor web y mantiene la comprobación anterior.

El navegador genera un UUID v4 y conserva en memoria el body serializado. El backend usa ese UUID como `X-Idempotency-Key` y deriva `external_reference` como `spike_<UUID>`. Después de cualquier respuesta o pérdida de conexión, el botón **Repetir exactamente esta solicitud** vuelve a enviar el mismo body y la misma clave. Recargar la página descarta ambos junto con el CardToken.

### Interpretación del resultado

- `orderCreation=CREATED` confirma la creación de la order, pero no implica que el pago esté aprobado.
- `paymentApproval=APPROVED` sólo se informa para una transacción con `status=processed` y `status_detail=accredited`.
- `paymentApproval=NOT_CONFIRMED` conserva los estados recibidos sin presentarlos como aprobación.
- `orderCreation=UNKNOWN` o `paymentApproval=UNKNOWN` indica que no fue posible determinar el resultado. No debe interpretarse como rechazo; se debe repetir manualmente la misma solicitud y no generar otra clave.
- Un HTTP 402 puede incluir una order creada y una transacción fallida. El backend conserva IDs, estados, detalles y códigos de error seguros, sin devolver tokens, datos personales ni el cuerpo original.

No existen reintentos automáticos, almacenamiento, webhooks, fallback ni llamadas de consulta posteriores.

### Pruebas automatizadas

Fecha: 16/12/2026.

- Resultado: 24 pruebas aprobadas, 0 fallos, 0 errores y 0 omitidas.
- Las integraciones HTTP utilizaron `MockRestServiceServer` o servidores locales; no se contactó a Mercado Pago y no se realizó ningún pago.
- `mvnw.cmd test` no pudo iniciar Maven por un error PowerShell preexistente del launcher (`Target[0]` nulo). No se modificó Maven Wrapper.
- Para verificar el código se ejecutó Maven 3.10.2 desde la distribución ya descargada y administrada por ese mismo Wrapper, usando el repositorio local existente.

Documentación oficial: [Card Payment Brick con Orders](https://www.mercadopago.com.ar/developers/es/docs/checkout-api-orders/payment-integration/websites/cards) y [creación de orders](https://www.mercadopago.com.ar/developers/es/reference/online-payments/checkout-api/create-order/post).
