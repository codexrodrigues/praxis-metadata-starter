# Cheat Sheet — `POST /{resource}/filter`, Cursor e Sort

Amostras de payload JSON para chamadas `POST /{resource}/filter`, `POST /{resource}/filter/cursor` e `POST /{resource}/locate` usando o DTO de exemplo em [DTO-FILTROS-EXEMPLOS.md](DTO-FILTROS-EXEMPLOS.md). Combine os campos conforme a necessidade — apenas os campos não nulos presentes no payload geram cláusulas `WHERE`.

- Guia completo: [Filtros e Paginação](../guides/FILTROS-E-PAGINACAO.md)
- Ordenação padrão e `ResourceSortRegistry`: [Ordenação Padrão e `ResourceSortRegistry`](../guides/ORDEM-PADRAO.md)

## Busca Ampla (*Omnibox* via `relations`)

```http
POST /api/recursos/filter?page=0&size=20
Content-Type: application/json

{
  "buscaAmpla": "ana departamento"
}
```

## Strings (`LIKE`, `NOT_LIKE`, `STARTS_WITH`, `ENDS_WITH`)

```http
POST /api/recursos/filter?page=0&size=20
Content-Type: application/json

{
  "nomeContem": "ana",
  "nomeNaoContem": "teste",
  "nomeComecaCom": "jo",
  "nomeTerminaCom": "silva"
}
```

## Igualdade e Diferença (`EQUAL`, `NOT_EQUAL`)

```json
{
  "nomeIgual": "Carlos",
  "nomeDiferente": "Anônimo"
}
```

## Numéricos e Faixas Canônicas (`>`, `>=`, `<`, `<=`, `BETWEEN`, `BETWEEN_EXCLUSIVE`, `NOT_BETWEEN`, `OUTSIDE_RANGE`)

```json
{
  "valorMaiorQue": 100.0,
  "valorMaiorIgual": 200.0,
  "valorMenorQue": 1000.0,
  "valorMenorIgual": 999.99,
  "valorEntreInclusivo": [100.0, 500.0],
  "valorEntreExclusivo": [100.0, 500.0],
  "valorNaoEntre": [300.0, 400.0],
  "valorForaDoIntervalo": [0.0, 50.0]
}
```

> **Limites abertos e validação:** também são aceitos `[100.0, null]` (a partir de `100.0`) e `[null, 500.0]` (até `500.0`). Payloads escalares em campos de faixa são rejeitados com HTTP `400` (`FILTER_PAYLOAD_INVALID`).

## Datas e Vigência (`ON_DATE`, `IN_LAST_DAYS`, `IN_NEXT_DAYS`, `EFFECTIVE_ON_DATE`)

```json
{
  "criadoEm": "2026-05-10",
  "criadosNosUltimosDias": 7,
  "vencemNosProximosDias": 3,
  "vigenteEm": "2026-05-10"
}
```

## Listas (`IN`, `NOT_IN`) e Tamanho de Coleção (`SIZE_EQ`, `SIZE_GT`, `SIZE_LT`)

```json
{
  "idsEmLista": [
    "b3d61a8d-3e78-4db0-bf95-4b627b3f6f0a",
    "2f3b611d-9bb2-4fb5-9df2-3f060ad0a2a1"
  ],
  "idsForaDaLista": [
    "f70e28f3-624b-4d59-90e7-7f1e0e77da9e"
  ],
  "tagsTamanhoIgual": 3,
  "tagsTamanhoMaiorQue": 5,
  "tagsTamanhoMenorQue": 2
}
```

## Booleanos e Null Checks (`IS_TRUE`, `IS_FALSE`, `IS_NULL`, `IS_NOT_NULL`)

```json
{
  "ativoEhVerdadeiro": true,
  "ativoEhFalso": true,
  "descricaoIsNull": true,
  "descricaoIsNotNull": true
}
```

## Paginação, Ordenação (`ResourceSortRegistry` *Fail-Closed*) e Cursor

Na plataforma atual, o parâmetro `sort=` é validado de forma **fail-closed** pelo **`ResourceSortRegistry`** usando o **nome público da propriedade do `ResponseDTO`** (publicada com `x-ui.sortable = true` em `/schemas/filtered`). O servidor traduz essa propriedade para a entidade JPA via:
- `@UISchema(sortPath = "...")` (inclusive relacionamentos via `LEFT JOIN`),
- `DtoEntityPathResolver` (`@DomainLineage` / `@ResourceReference`),
- aliases explícitos do service (`getSortPropertyAliases()`), ou
- `relation` única correspondente no `FilterDTO`.

Propriedades não registradas como ordenáveis (ou direções diferentes de `asc`/`desc`) são rejeitadas.

### Caso 1 — Múltiplos filtros + ordenação por propriedade pública do `ResponseDTO`

```http
POST /api/recursos/filter?page=0&size=50&sort=tipoNome,asc&sort=valor,desc
Content-Type: application/json

{
  "nomeContem": "ana",
  "valorEntreInclusivo": [200.0, 1000.0],
  "criadosNosUltimosDias": 30,
  "tagsTamanhoMaiorQue": 2,
  "ativoEhVerdadeiro": true,
  "descricaoIsNotNull": true,
  "tipoNomeContem": "admin"
}
```

### Caso 2 — Paginação por Cursor (*Keyset Pagination*) e Localização (`/locate`)

Para listas extensas sem `OFFSET` nem `COUNT(*)` global (`after` ou `before`, `size` e `sort` são query params; o corpo JSON recebe o próprio `FilterDTO`):

```http
POST /api/recursos/filter/cursor?size=25&after=eyJpZCI6MTIwNX0&sort=valor,desc
Content-Type: application/json

{
  "ativoEhVerdadeiro": true
}
```

Para localizar a posição (`LocateResponse(index, page)`) de um registro específico dentro da consulta ordenada (`id`, `size` e `sort` são query params; o corpo JSON recebe o `FilterDTO`):

```http
POST /api/recursos/locate?id=1205&size=25&sort=valor,desc
Content-Type: application/json

{
  "ativoEhVerdadeiro": true
}
```
