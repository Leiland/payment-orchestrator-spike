# Payment Orchestrator — Technical Spike

## Contexto

Spike técnica para evaluar la viabilidad de un orquestador de pagos con fallback entre proveedores, inicialmente Mercado Pago y Payway.

El proyecto también tiene un objetivo de aprendizaje: reforzar conocimientos de Java, Spring Boot y desarrollo asistido por inteligencia artificial.

## Stack tecnológico

- Java 25.
- Spring Boot 4.2.0.
- Maven Wrapper.
- Spring RestClient para integraciones HTTP.
- Testing con las herramientas gestionadas por Spring Boot.
- Visual Studio Code y Git.

## Principios de desarrollo

- Priorizar código simple, legible y mantenible.
- Evitar sobreingeniería y abstracciones prematuras.
- Utilizar funcionalidades modernas y estables de Java y Spring.
- Justificar la incorporación de nuevas dependencias.
- Consultar documentación oficial actualizada.
- No modificar código ajeno al alcance de la tarea.
- No incorporar infraestructura ni arquitectura propias del MVP durante la Spike sin aprobación.

## Seguridad

- Nunca almacenar credenciales en el código ni en el repositorio.
- Utilizar variables de entorno para secretos.
- No registrar tokens, credenciales ni datos sensibles.
- Utilizar exclusivamente ambientes y credenciales de prueba.
- No realizar cobros reales.
- Configurar timeouts en las integraciones externas.

## Testing

- Incorporar pruebas automatizadas para las funcionalidades implementadas.
- Contemplar escenarios exitosos, errores y casos límite.
- Las pruebas automatizadas deben ser independientes de servicios externos y credenciales.
- Utilizar Maven Wrapper para compilar y ejecutar las pruebas.
- Informar los resultados reales de las pruebas ejecutadas.

## Forma de trabajo

- Presentar un plan antes de implementar cambios significativos.
- Esperar aprobación cuando se solicite únicamente planificación.
- Explicar las decisiones técnicas relevantes y sus alternativas.
- Trabajar en incrementos pequeños y verificables.
- Explicar los conceptos de Java, Spring y patrones de diseño utilizados cuando sean relevantes.
- Documentar los resultados y las limitaciones de la Spike.
- Mantener la comunicación en español.