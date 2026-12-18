# Payment Orchestrator — Technical Spike

## Context

A technical spike to evaluate the feasibility of a payment orchestrator with provider fallback, initially Mercado Pago and Payway.

The project also has a learning goal: strengthen Java, Spring Boot, and AI-assisted development skills.

## Technology stack

- Java 25.
- Spring Boot 4.2.0.
- Maven Wrapper.
- Spring RestClient for HTTP integrations.
- Testing with Spring Boot-managed tools.
- Visual Studio Code and Git.

## Development principles

- Prefer simple, readable, maintainable code.
- Avoid overengineering and premature abstractions.
- Use modern, stable Java and Spring features.
- Use YAML (`application*.yml`) for Spring Boot configuration.
- Justify adding dependencies.
- Consult current official documentation.
- Do not modify code outside the task scope.
- Do not add MVP infrastructure or architecture to the spike without approval.
- Write code, code comments, logs, and technical documentation in English.
- Keep user-facing interface messages in Spanish.
- Keep conversations and explanations with the user in Spanish.

## Security

- Never store credentials in code or in the repository.
- Use environment variables for secrets.
- Never log tokens, credentials, or sensitive data.
- Use test environments and test credentials exclusively.
- Do not make real charges.
- Configure timeouts for external integrations.

## Testing

- Add automated tests for implemented functionality.
- Cover successful scenarios, errors, and edge cases.
- Automated tests must be independent of external services and credentials.
- Use the Maven Wrapper to compile and run tests.
- Report actual test results.

## Ways of working

- Present a plan before significant implementation changes.
- Wait for approval when asked only to plan.
- Explain relevant technical decisions and alternatives.
- Work in small, verifiable increments.
- Explain Java, Spring, and design pattern concepts when relevant.
- Document spike results and limitations.
- Use English for code and technical documentation. Communicate with the user in Spanish.
