# Ordenação Padrão (`@DefaultSortColumn`) e Ordenação *Fail-Closed* (`ResourceSortRegistry`)

Este guia explica como o `praxis-metadata-starter` define a ordenação padrão determinística nas listagens e como valida e traduz ordenações recebidas via `?sort=...` de forma ***fail-closed*** por meio do `ResourceSortRegistry`.

- Javadoc: [`@DefaultSortColumn`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/service/base/annotation/DefaultSortColumn.html)
- Javadoc: [`BaseResourceQueryService`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/service/base/BaseResourceQueryService.html)
- Guia relacionado: [Filtros e Paginação](FILTROS-E-PAGINACAO.md)

---

## 1. Ordenação Padrão com `@DefaultSortColumn`

Anote atributos, getters ou componentes de `record` na entidade JPA com `@DefaultSortColumn` para definir a ordem aplicada automaticamente quando o cliente não envia `sort`:

```java
@Entity
public class Funcionario {
    @Id
    private Long id;

    @DefaultSortColumn(priority = 1, ascending = true)
    private String departamento;

    @DefaultSortColumn(priority = 2, ascending = true)
    private String nomeCompleto;
}
```

- `GET /api/human-resources/funcionarios/all` → `ORDER BY departamento ASC, nomeCompleto ASC`
- `POST /api/human-resources/funcionarios/filter` → aplica a mesma ordem padrão quando `sort` é omitido.
- `POST /api/human-resources/funcionarios/filter/cursor` → usa a ordenação padrão (acrescida da identidade como desempate determinístico) para keyset pagination estável.

---

## 2. Ordenação *Fail-Closed* em Runtime com `ResourceSortRegistry`

Quando o cliente envia `?sort=propriedade,asc|desc`, o `ResourceSortRegistry` atua como **fonte única da verdade** compartilhada entre:
- execução de queries (`/filter`, `/filter/cursor`, `/locate`, `/export`), e
- publicação estrutural de `x-ui.sortable` em `/schemas/filtered`.

### Prioridade de Resolução por Propriedade `P` do `ResponseDTO`

1. **`@UISchema(sortable = false)` explícito:** vence incondicionalmente (a propriedade não é ordenável).
2. **Identidade canônica (`"id"` ou `idFieldName`):** mapeia para `identityPaths` (incluindo componentes expandidos de `CompositeResourceId`).
3. **Aliases explícitos declarados no service (`getSortPropertyAliases()`):** mapeamentos explícitos definidos no serviço do recurso.
4. **`@UISchema(sortPath = "...")` na propriedade do `ResponseDTO`:** caminho JPA interno (ex.: `"departamento.nome"`), mantido **exclusivamente no servidor** e nunca publicado no OpenAPI nem em `x-ui`.
5. **`DtoEntityPathResolver`:** atributo escalar direto da entidade, `@DomainLineage` (`DIRECT` ou `ALIAS`) ou FK singular resolvível via `@ResourceReference`, validado por `JpaCriteriaPathSupport.analyzeSortableEntityPath`.
6. **Campo correspondente no `FilterDTO`:** campo homônimo com um único `@Filterable(relation = "...")` validado como caminho ordenável na entidade.
7. **Qualquer outra propriedade:** falha fechado como não ordenável (campos derivados em memória, coleções plurais sem caminho singular ou atributos desconhecidos são bloqueados).

### Suporte a `LEFT JOIN` Sort

Quando um caminho resolvido atravessa associações `@ManyToOne` / `@OneToOne` opcionais ou explícitas (`SortTarget.requiresLeftJoin`), o executor aplica **`LEFT JOIN`** em vez de *implicit inner join*, preservando registros com associação nula na listagem ordenada sem suprimi-los silenciosamente.

---

## 3. Recomendações Práticas

- Use prioridades únicas em `@DefaultSortColumn` para ordem determinística (especialmente com `/filter/cursor`).
- Em campos projetados de associações no `ResponseDTO` (ex.: `departamentoNome`), declare `@UISchema(sortPath = "departamento.nome")` ou `@DomainLineage` para habilitar ordenação clicável segura na tabela.
- Mantenha índices nos caminhos mais ordenados (`FilterableIndexAdvisor`) e marque campos puramente computados com `@UISchema(sortable = false)`.

---

## Referências

- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Cheat Sheet de Filtros, Cursor e Sort](../examples/FILTER-CHEATSHEET.md)
- [Conceito: Regras, Especificações JPA e Determinações](../concepts/rules-engines-and-specifications.md)
