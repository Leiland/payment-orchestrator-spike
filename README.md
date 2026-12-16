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
4. Pulsá **Generar token de prueba**. El resultado esperado es **CardToken generado correctamente**. Esa confirmación indica que el SDK entregó un token no vacío. La página descarta su valor al terminar el callback.
5. En DevTools, comprobá que no haya solicitudes a `/process_order`, `/v1/orders` ni `/v1/payments`. Revisá únicamente método, ruta y estado. No abras los cuerpos ni exportes un HAR. En el panel de Mercado Pago, el intento no debe producir un pago nuevo.
6. Recargá la página y repetí con un campo obligatorio sin completar. El Brick debe indicar el problema y no mostrar la confirmación de tokenización.

Detené el servidor con `Ctrl+C`. La prueba termina al recibir el token. El consumo de ese token por Orders queda para otro incremento. [Flujo oficial de Card Payment Brick con Orders](https://www.mercadopago.com.ar/developers/es/docs/checkout-api-orders/payment-integration/websites/cards)
