# Erros e Envelope de Respostas

Como lidar com respostas padronizadas e tratamento de erros.

- Javadoc: [`RestApiResponse`](../apidocs/org/praxisplatform/uischema/rest/response/RestApiResponse.html)
- Javadoc: [`CustomProblemDetail`](../apidocs/org/praxisplatform/uischema/rest/response/CustomProblemDetail.html)
- Javadoc: [`GlobalExceptionHandler`](../apidocs/org/praxisplatform/uischema/rest/exceptionhandler/GlobalExceptionHandler.html)
- Javadoc: [`ErrorCategory`](../apidocs/org/praxisplatform/uischema/rest/exceptionhandler/ErrorCategory.html)

<a id="estrutura-de-sucesso"></a>
<details>
<summary><strong>Estrutura de sucesso</strong></summary>

Use o helper `RestApiResponse.success(data, links)` nos controllers base.

```json
{
  "status": "success",
  "message": "Requisição realizada com sucesso",
  "data": { /* payload */ },
  "_links": {
    "self": { "href": "https://api.exemplo.com/api/recurso/1" }
  },
  "timestamp": "2024-01-01T10:00:00"
}
```

O contrato publico canonico usa `_links` em formato de objeto por `rel`, nao `links`
em array nem envelope HAL completo com `_embedded`. Cada `rel` aponta para um
objeto de link unico (`{ "href": "..." }`) ou para uma lista desses objetos
quando houver multiplas ocorrencias para o mesmo `rel`.

</details>

<a id="estrutura-de-falha"></a>
<details>
<summary><strong>Estrutura de falha</strong></summary>

Erros são padronizados com `CustomProblemDetail` e categorias (`ErrorCategory`).

Cada membro aparece uma única vez no objeto JSON. `code`, `target`, `message`, `category` e os
membros RFC (`type`, `title`, `status`, `detail`, `instance`) têm fonte tipada única. Leia
`errors[].code` e `errors[].target`; não há espelhamento em `errors[].properties`.
`target` nulo ou em branco representa ausência e é omitido na serialização Spring.

Extensões legítimas, como `traceId` e `outcome`, aparecem nesse mesmo nível. Na API Java,
use `setProperty` ou `setProperties` para escrevê-las; nomes tipados/RFC e `properties` são
reservados e rejeitados. `setProperties` valida todo o mapa antes de substituí-lo e aceita
valores nulos. `getProperties()` devolve um snapshot superficial imutável, vazio quando não
há extensões; os campos tipados são lidos por seus getters. O JSON de leitura é um objeto,
com extensões desconhecidas preservadas; o wrapper `properties` (inclusive nulo ou vazio) é
rejeitado, e uma string isolada não representa um problema.


```json
{
  "status": "failure",
  "message": "Erro de validação",
  "errors": [
    {
      "message": "Campo obrigatório",
      "status": 400,
      "title": "nome",
      "type": "https://example.com/probs/validation-error",
      "instance": "/api/human-resources/funcionarios",
      "category": "VALIDATION",
      "code": "INVALID_PARAMETER",
      "target": "nome"
    }
  ],
  "timestamp": "2024-01-01T10:00:00"
}
```

</details>

<a id="tratamento-global-de-excecoes"></a>
<details>
<summary><strong>Tratamento global de exceções</strong></summary>

`GlobalExceptionHandler` converte exceções comuns (validação, not found, regra de negócio, etc.) em respostas padronizadas.

- `MethodArgumentNotValidException` → 400 com lista de `CustomProblemDetail`
- `MissingRequestHeaderException` → 400 (header obrigatório ausente)
- `MissingServletRequestParameterException` → 400 (parâmetro obrigatório ausente)
- `ResponseStatusException` → preserva status original (ex.: 400/403/404/409/410/429/503), sem rebaixar para 500
- Lifecycle governado de publicação OpenAPI: `GovernedOpenApiPublicationUnavailableException` → 503 com categoria `SYSTEM` e
  código `GOVERNED_OPENAPI_PUBLICATION_UNAVAILABLE`. A leitura governada sem fotografia utilizável
  não recaptura a origem nem repete mutações; a recuperação exige publicação/reconciliação explícita.
  O handler usa mensagem pública fixa e não expõe a causa privada. Demais `IllegalStateException`
  não recebem esse mapeamento. Ver [lifecycle governado](../spec/BULK-OPERATION-LIFECYCLE.md).
- `InvalidFilterPayloadException` → 400 (payload de filtro inválido)
- `BulkProtocolPayloadException` → 400 com categoria `VALIDATION`, código `BULK_PROTOCOL_PAYLOAD_INVALID` e mensagem pública fixa (`"Invalid JSON payload or payload incompatible with the bulk protocol contract."`), sem expor causa Jackson ou conteúdo do payload de entrada
- `HttpMessageNotReadableException` com `IllegalArgumentException` na instanciação de contratos em `org.praxisplatform.intelligence.contracts.*` → 400 preservando a mensagem canônica do invariante violado
- `IntelligenceExecutionException` → status e título semântico mapeados por `IntelligenceErrorCode`:
  - `DRIFT_CIRCUIT_OPEN` → `409 Conflict` (`Anchor drift circuit open`)
  - `PAYLOAD_TOO_LARGE` → `413 Payload Too Large` (`https://example.com/probs/validation-error`)
  - `INSUFFICIENT_SAMPLE_SIZE` / `K_ANONYMITY_SUPPRESSED` / `NON_CONVERGENT_OPTIMIZER` → `422 Unprocessable Entity`
  - `INTELLIGENCE_ENGINE_UNAVAILABLE` / `CONTRACT_VERSION_MISMATCH` → `503` / `502` conforme contrato do código
  - `JOB_TIMEOUT` → `504 Gateway Timeout`
- `BusinessException` → 400 com categoria `BUSINESS_LOGIC`
- `ResourceOperationFailureException` → status, categoria, codigo e target derivados de uma
  decisao governada `ResourceOperationFailure`; o handler registra apenas a decisao publica e nunca
  imprime a causa privada no log central
- `EntityNotFoundException` → 404
- `IllegalArgumentException` fora de validação explícita de schema → 500 (evita mascarar erro interno como erro do cliente)
- `Exception` → 500

</details>

<a id="boas-praticas"></a>
<details>
<summary><strong>Boas práticas</strong></summary>

- Preencha mensagens claras nos `ProblemDetail` para facilitar a UX
- Categorize adequadamente para telemetria/observabilidade
- Use `ResourceOperationFailure` para falhas funcionais conhecidas de create/update/delete. O host
  traduz a excecao privada para um `kind` canonico; nao combine status e categoria livremente.
- Use em `target` somente o path estavel do DTO publico que o consumidor pode corrigir. Nunca publique
  label de UI, coluna, constraint, SQL, trigger, provider ou locator privado.
- `code` e `target` rejeitam caracteres de controle e possuem limites de tamanho. Esses limites sao
  defesa de transporte/observabilidade, nao autorizacao para publicar identificadores privados.
- Falhas tecnicas ou desconhecidas nao devem ser convertidas em falhas funcionais: elas permanecem no
  `500` sanitizado e correlacionado.
- Padronize os links `type` para catálogos internos de erros

</details>

<a id="referencias"></a>
<details>
<summary><strong>Referências</strong></summary>

- [`RestApiResponse`](../apidocs/org/praxisplatform/uischema/rest/response/RestApiResponse.html)
- [`GlobalExceptionHandler`](../apidocs/org/praxisplatform/uischema/rest/exceptionhandler/GlobalExceptionHandler.html)
- [`CustomProblemDetail`](../apidocs/org/praxisplatform/uischema/rest/response/CustomProblemDetail.html)

</details>
