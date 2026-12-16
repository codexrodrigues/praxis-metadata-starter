# DTO de Filtros — Exemplos de Todas as 27 Operações

Este exemplo demonstra um único DTO contendo campos anotados com `@Filterable` cobrindo todas as **27 operações** de `Filterable.FilterOperation`, além de busca ampla (*Omnibox*) e filtros inline com annotations tipadas (`@UiFormat`, `@UiRange`, `@UiDateRange`, `@UiInlineOverlay`).

- Guia completo: [Filtros e Paginação](../guides/FILTROS-E-PAGINACAO.md)
- Ordenação padrão e *fail-closed*: [Ordenação Padrão e `ResourceSortRegistry`](../guides/ORDEM-PADRAO.md)
- Annotations tipadas `x-ui`: [Guia de Annotations Tipadas](../guides/TYPED-XUI-ANNOTATIONS-GUIDE.md)
- Javadoc: [`org.praxisplatform.uischema.filter.annotation`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/filter/annotation/package-summary.html)

```java
package com.example.demo.filtros;

import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.DateRangeBuiltInShortcut;
import org.praxisplatform.uischema.annotation.DateRangeOverlayApplyMode;
import org.praxisplatform.uischema.annotation.RangeOperatorMode;
import org.praxisplatform.uischema.annotation.UiDateRange;
import org.praxisplatform.uischema.annotation.UiFormat;
import org.praxisplatform.uischema.annotation.UiInlineOverlay;
import org.praxisplatform.uischema.annotation.UiOverlayAction;
import org.praxisplatform.uischema.annotation.UiRange;
import org.praxisplatform.uischema.annotation.UiRangePreset;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public class ExemploFilterDTO implements GenericFilterDTO {

  // 0) Busca ampla unificada (Omnibox: OR entre atributos diretos, relacionamentos e coleções)
  @UISchema(label = "Busca ampla", placeholder = "Nome, código, departamento ou tag", icon = "search")
  @Filterable(
      operation = Filterable.FilterOperation.LIKE,
      primarySearch = true,
      relations = {"nome", "codigo", "departamento.nome", "tags.label"})
  private String buscaAmpla;

  // 1) Correlação direta em atributos simples (String)
  @Filterable(operation = Filterable.FilterOperation.EQUAL)
  private String nomeIgual;

  @Filterable(operation = Filterable.FilterOperation.NOT_EQUAL)
  private String nomeDiferente;

  @Filterable(operation = Filterable.FilterOperation.LIKE)
  private String nomeContem;

  @Filterable(operation = Filterable.FilterOperation.NOT_LIKE)
  private String nomeNaoContem;

  @Filterable(operation = Filterable.FilterOperation.STARTS_WITH)
  private String nomeComecaCom;

  @Filterable(operation = Filterable.FilterOperation.ENDS_WITH)
  private String nomeTerminaCom;

  // 2) Numéricos / Comparáveis e filtro inline monetário com annotations tipadas
  @Filterable(operation = Filterable.FilterOperation.GREATER_THAN)
  private BigDecimal valorMaiorQue;

  @Filterable(operation = Filterable.FilterOperation.GREATER_OR_EQUAL)
  private BigDecimal valorMaiorIgual;

  @Filterable(operation = Filterable.FilterOperation.LESS_THAN)
  private BigDecimal valorMenorQue;

  @Filterable(operation = Filterable.FilterOperation.LESS_OR_EQUAL)
  private BigDecimal valorMenorIgual;

  @UISchema(label = "Faixa de valor", controlType = FieldControlType.INLINE_CURRENCY_RANGE, icon = "payments")
  @UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)
  @UiRange(
      panelTitle = "Faixa de valor",
      operatorModes = {RangeOperatorMode.BETWEEN, RangeOperatorMode.GTE, RangeOperatorMode.LTE},
      defaultOperatorMode = RangeOperatorMode.BETWEEN,
      presets = {@UiRangePreset(id = "ate-1k", label = "Até R$ 1.000", max = "1000", mode = RangeOperatorMode.LTE)})
  @UiInlineOverlay(applyMode = DateRangeOverlayApplyMode.EXPLICIT)
  @Filterable(operation = Filterable.FilterOperation.BETWEEN, relation = "valor", inline = true)
  private List<BigDecimal> valorEntreInclusivo; // [min, max]

  @Filterable(operation = Filterable.FilterOperation.BETWEEN_EXCLUSIVE)
  private List<BigDecimal> valorEntreExclusivo; // (min, max)

  @Filterable(operation = Filterable.FilterOperation.NOT_BETWEEN)
  private List<BigDecimal> valorNaoEntre; // NOT BETWEEN [min, max]

  @Filterable(operation = Filterable.FilterOperation.OUTSIDE_RANGE)
  private List<BigDecimal> valorForaDoIntervalo; // < min OR > max

  // 3) Datas / Temporais (comparações SARGable no tipo nativo da coluna JPA)
  @Filterable(operation = Filterable.FilterOperation.ON_DATE)
  private LocalDate criadoEm; // janela de 1 dia no tipo nativo da coluna

  @Filterable(operation = Filterable.FilterOperation.IN_LAST_DAYS)
  private Integer criadosNosUltimosDias; // N dias até agora

  @Filterable(operation = Filterable.FilterOperation.IN_NEXT_DAYS)
  private Integer vencemNosProximosDias; // de agora até N dias

  @UISchema(label = "Período de criação", controlType = FieldControlType.INLINE_DATE_RANGE)
  @UiDateRange(builtInShortcuts = {DateRangeBuiltInShortcut.THIS_MONTH, DateRangeBuiltInShortcut.LAST_MONTH})
  @UiInlineOverlay(applyMode = DateRangeOverlayApplyMode.ON_DONE)
  @Filterable(operation = Filterable.FilterOperation.BETWEEN, relation = "criadoEm", inline = true)
  private List<LocalDate> criadoEmPeriodo;

  // Vigência inclusiva (relation <= data <= endRelation; endRelation null = vigência aberta)
  @UISchema(label = "Vigente em", controlType = FieldControlType.DATE_PICKER)
  @Filterable(operation = Filterable.FilterOperation.EFFECTIVE_ON_DATE, relation = "dataInicio", endRelation = "dataFim")
  private LocalDate vigenteEm;

  // 4) Coleções, IN/NOT_IN, Lookup inline e Size
  @UISchema(label = "Departamento", controlType = FieldControlType.INLINE_ENTITY_LOOKUP)
  @UiInlineOverlay(
      applyMode = DateRangeOverlayApplyMode.CONFIRM,
      clearAction = @UiOverlayAction(label = "Limpar", icon = "clear_all"))
  @Filterable(operation = Filterable.FilterOperation.IN, relation = "departamento.id", inline = true)
  private List<Long> departamentoIds;

  @Filterable(operation = Filterable.FilterOperation.IN)
  private List<UUID> idsEmLista;

  @Filterable(operation = Filterable.FilterOperation.NOT_IN)
  private List<UUID> idsForaDaLista;

  // Tamanho de coleção (ex.: entidade possui atributo Set<Tag> tags)
  @Filterable(operation = Filterable.FilterOperation.SIZE_EQ, relation = "tags")
  private Integer tagsTamanhoIgual;

  @Filterable(operation = Filterable.FilterOperation.SIZE_GT, relation = "tags")
  private Integer tagsTamanhoMaiorQue;

  @Filterable(operation = Filterable.FilterOperation.SIZE_LT, relation = "tags")
  private Integer tagsTamanhoMenorQue;

  // 5) Booleanos e Null Checks
  @Filterable(operation = Filterable.FilterOperation.IS_TRUE)
  private Boolean ativoEhVerdadeiro;

  @Filterable(operation = Filterable.FilterOperation.IS_FALSE)
  private Boolean ativoEhFalso;

  // Para IS_NULL/IS_NOT_NULL, modele Boolean que ativa o predicado quando TRUE
  @Filterable(operation = Filterable.FilterOperation.IS_NULL)
  private Boolean descricaoIsNull;

  @Filterable(operation = Filterable.FilterOperation.IS_NOT_NULL)
  private Boolean descricaoIsNotNull;

  // 6) Relações legíveis (LEFT JOIN reutilizado automaticamente)
  @Filterable(operation = Filterable.FilterOperation.LIKE, relation = "tipo.nome")
  private String tipoNomeContem;

  // getters/setters ...
}
```

## Notas importantes

- **Comparações temporais *SARGable*:** o builder inspeciona `path.getJavaType()` e converte o parâmetro do filtro para o tipo nativo da coluna JPA (`LocalDate`, `LocalDateTime`, `OffsetDateTime` ou `Instant`), preservando índices B-Tree sem aplicar `CAST` na coluna.
- **`BETWEEN*` / `OUTSIDE_RANGE`:** envie listas canônicas (`[min, max]`, `[min, null]` ou `[null, max]`). Payloads escalares em campos de faixa são rejeitados com HTTP `400` (`FILTER_PAYLOAD_INVALID`).
- **`EFFECTIVE_ON_DATE`:** exige `relation` e `endRelation` explicitamente preenchidos; registros com `endRelation == null` são tratados como vigência em aberto.
- **Busca ampla (`relations`):** caminhos plurais (`@OneToMany`/`@ManyToMany`, como `tags.label`) são compilados como subqueries correlacionadas `EXISTS (SELECT 1 ...)` sem produto cartesiano nem `SELECT DISTINCT`.
- **`SIZE_*`:** opera sobre atributos de coleção apontados por `relation`.
- **`IS_NULL` / `IS_NOT_NULL`:** são ativadas quando o valor enviado no DTO é `Boolean.TRUE`.
